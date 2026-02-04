package com.aegisx.dataplane;

import com.aegisx.common.CircuitBreakerRule;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import com.aegisx.core.CircuitBreakerStateMachine;
import com.aegisx.storage.RedisAdapter;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 限流执行引擎
 * 整合本地限流、分布式限流、熔断器
 * 
 * 执行流程：
 * 1. 熔断检查（如果开启，直接拒绝）
 * 2. 本地限流检查（第一层）
 * 3. 分布式限流检查（第二层，如果规则是分布式的）
 * 4. 执行业务逻辑
 * 5. 记录结果（成功/失败、响应时间）
 */
public class RateLimitExecutor {
    
    private static final Logger logger = LoggerFactory.getLogger(RateLimitExecutor.class);
    
    private final LocalRateLimiter localRateLimiter;
    private final DistributedRateLimiter distributedRateLimiter;
    
    /**
     * 规则缓存（本地优先）
     * Key: resource
     * Value: 匹配的限流规则列表（按优先级排序）
     */
    private final Cache<String, List<RateLimitRule>> rateLimitRuleCache;
    
    /**
     * 熔断器缓存
     * Key: resource
     * Value: CircuitBreakerStateMachine实例
     */
    private final Cache<String, CircuitBreakerStateMachine> circuitBreakerCache;
    
    /**
     * 规则提供者（从控制面或存储层获取规则）
     */
    private final RuleProvider ruleProvider;
    
    public RateLimitExecutor(LocalRateLimiter localRateLimiter, 
                            DistributedRateLimiter distributedRateLimiter,
                            RuleProvider ruleProvider) {
        this.localRateLimiter = localRateLimiter;
        this.distributedRateLimiter = distributedRateLimiter;
        this.ruleProvider = ruleProvider;
        
        this.rateLimitRuleCache = Caffeine.newBuilder()
                .maximumSize(10000)
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .build();
        
        this.circuitBreakerCache = Caffeine.newBuilder()
                .maximumSize(1000)
                .expireAfterAccess(1, TimeUnit.HOURS)
                .build();
    }
    
    /**
     * 执行限流检查
     * 
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param dimensionValue 维度值（如用户ID、IP等）
     * @return RateLimitResult 限流结果
     */
    public RateLimitResult execute(String resource, RuleDimension dimension, String dimensionValue) {
        long startTime = System.nanoTime();
        
        // 1. 熔断检查
        CircuitBreakerStateMachine circuitBreaker = getCircuitBreaker(resource);
        if (circuitBreaker != null && !circuitBreaker.allowRequest()) {
            long responseTime = System.nanoTime() - startTime;
            circuitBreaker.recordFailure(responseTime);
            return RateLimitResult.rejected("Circuit breaker is OPEN");
        }
        
        // 2. 获取限流规则（本地缓存优先）
        List<RateLimitRule> rules = getRateLimitRules(resource);
        if (rules.isEmpty()) {
            // 无规则，直接通过
            return RateLimitResult.allowed();
        }
        
        // 3. 匹配规则（按优先级）
        RateLimitRule matchedRule = null;
        for (RateLimitRule rule : rules) {
            if (rule.matches(resource, dimension, dimensionValue)) {
                matchedRule = rule;
                break; // 找到第一个匹配的规则（优先级最高）
            }
        }
        
        if (matchedRule == null) {
            // 无匹配规则，直接通过
            return RateLimitResult.allowed();
        }
        
        // 4. 本地限流检查
        if (!localRateLimiter.tryAcquire(matchedRule, resource, dimension, 1)) {
            long responseTime = System.nanoTime() - startTime;
            if (circuitBreaker != null) {
                circuitBreaker.recordFailure(responseTime);
            }
            return RateLimitResult.rejected("Local rate limit exceeded");
        }
        
        // 5. 分布式限流检查（如果规则是分布式的）
        if (matchedRule.isDistributed()) {
            if (!distributedRateLimiter.tryAcquire(matchedRule, resource, dimension, 1)) {
                long responseTime = System.nanoTime() - startTime;
                if (circuitBreaker != null) {
                    circuitBreaker.recordFailure(responseTime);
                }
                return RateLimitResult.rejected("Distributed rate limit exceeded");
            }
        }
        
        // 6. 限流通过
        return RateLimitResult.allowed();
    }
    
    /**
     * 记录请求成功
     */
    public void recordSuccess(String resource, long responseTimeNanos) {
        CircuitBreakerStateMachine circuitBreaker = getCircuitBreaker(resource);
        if (circuitBreaker != null) {
            circuitBreaker.recordSuccess(responseTimeNanos);
        }
    }
    
    /**
     * 记录请求失败
     */
    public void recordFailure(String resource, long responseTimeNanos) {
        CircuitBreakerStateMachine circuitBreaker = getCircuitBreaker(resource);
        if (circuitBreaker != null) {
            circuitBreaker.recordFailure(responseTimeNanos);
        }
    }
    
    /**
     * 获取限流规则（本地缓存优先）
     */
    private List<RateLimitRule> getRateLimitRules(String resource) {
        return rateLimitRuleCache.get(resource, k -> {
            List<RateLimitRule> rules = ruleProvider.getRateLimitRules(resource);
            // 按优先级排序
            rules.sort((a, b) -> Integer.compare(
                    b.getPriority().getValue(), 
                    a.getPriority().getValue()
            ));
            return rules;
        });
    }
    
    /**
     * 获取熔断器
     */
    private CircuitBreakerStateMachine getCircuitBreaker(String resource) {
        return circuitBreakerCache.get(resource, k -> {
            CircuitBreakerRule rule = ruleProvider.getCircuitBreakerRule(resource);
            if (rule == null) {
                return null;
            }
            return new CircuitBreakerStateMachine(rule);
        });
    }
    
    /**
     * 更新规则缓存（用于规则热更新）
     */
    public void updateRules(String resource) {
        rateLimitRuleCache.invalidate(resource);
        circuitBreakerCache.invalidate(resource);
    }
    
    /**
     * 规则提供者接口
     */
    public interface RuleProvider {
        List<RateLimitRule> getRateLimitRules(String resource);
        CircuitBreakerRule getCircuitBreakerRule(String resource);
    }
    
    /**
     * 限流结果
     */
    public static class RateLimitResult {
        private final boolean allowed;
        private final String reason;
        
        private RateLimitResult(boolean allowed, String reason) {
            this.allowed = allowed;
            this.reason = reason;
        }
        
        public static RateLimitResult allowed() {
            return new RateLimitResult(true, null);
        }
        
        public static RateLimitResult rejected(String reason) {
            return new RateLimitResult(false, reason);
        }
        
        public boolean isAllowed() {
            return allowed;
        }
        
        public String getReason() {
            return reason;
        }
    }
}
