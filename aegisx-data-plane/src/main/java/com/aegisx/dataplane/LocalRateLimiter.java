package com.aegisx.dataplane;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import com.aegisx.core.*;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.TimeUnit;

/**
 * 本地限流器
 * 使用Caffeine本地缓存存储限流器实例
 * 
 * 设计要点：
 * - 本地优先策略：本地限流通过后再检查Redis（双层限流）
 * - 本地QPS = 分布式QPS / 节点数 * 0.9（预热）
 * - 本地通过率 ≈ 90%，减少Redis压力
 */
public class LocalRateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(LocalRateLimiter.class);
    
    /**
     * 限流器缓存
     * Key: resource:dimension:algorithm
     * Value: RateLimiter实例
     */
    private final Cache<String, RateLimiter> limiterCache;
    
    public LocalRateLimiter() {
        this.limiterCache = Caffeine.newBuilder()
                .maximumSize(10000)
                .expireAfterAccess(1, TimeUnit.HOURS)
                .build();
    }
    
    /**
     * 尝试获取许可（本地限流）
     * 
     * @param rule 限流规则
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param permits 需要的许可数
     * @return true：本地限流通过，false：本地限流拒绝
     */
    public boolean tryAcquire(RateLimitRule rule, String resource, RuleDimension dimension, int permits) {
        if (!rule.isEnabled()) {
            return true; // 规则未启用，直接通过
        }
        
        String key = buildKey(resource, dimension, rule.getAlgorithm());
        RateLimiter limiter = limiterCache.get(key, k -> createLimiter(rule));
        
        if (limiter == null) {
            return true; // 创建失败，宽松处理
        }
        
        // 如果是分布式限流，本地限流阈值需要调整（预热）
        if (rule.isDistributed()) {
            // 这里可以进一步优化：根据节点数动态调整本地阈值
            // 简化实现：直接使用原规则
        }
        
        return limiter.tryAcquire(resource, dimension, permits);
    }
    
    /**
     * 创建限流器实例
     */
    private RateLimiter createLimiter(RateLimitRule rule) {
        try {
            switch (rule.getAlgorithm()) {
                case FIXED_WINDOW:
                    return new FixedWindowLimiter(rule);
                case SLIDING_WINDOW:
                    return new SlidingWindowLimiter(rule);
                case LEAKY_BUCKET:
                    return new LeakyBucketLimiter(rule);
                case TOKEN_BUCKET:
                    return new TokenBucketLimiter(rule);
                default:
                    logger.warn("Unknown algorithm: {}, using token bucket", rule.getAlgorithm());
                    return new TokenBucketLimiter(rule);
            }
        } catch (Exception e) {
            logger.error("Failed to create limiter: ruleId={}, algorithm={}", 
                    rule.getRuleId(), rule.getAlgorithm(), e);
            return null;
        }
    }
    
    /**
     * 预热令牌桶（用于分布式限流的本地预热）
     */
    public void warmupTokenBucket(String resource, RuleDimension dimension, 
                                   LimitAlgorithm algorithm, long tokens) {
        String key = buildKey(resource, dimension, algorithm);
        RateLimiter limiter = limiterCache.getIfPresent(key);
        if (limiter instanceof TokenBucketLimiter) {
            ((TokenBucketLimiter) limiter).warmup(resource, dimension, tokens);
        }
    }
    
    private String buildKey(String resource, RuleDimension dimension, LimitAlgorithm algorithm) {
        return resource + ":" + dimension.name() + ":" + algorithm.name();
    }
    
    /**
     * 清除缓存（用于规则更新）
     */
    public void invalidate(String resource, RuleDimension dimension, LimitAlgorithm algorithm) {
        String key = buildKey(resource, dimension, algorithm);
        limiterCache.invalidate(key);
    }
    
    /**
     * 清除所有缓存
     */
    public void clear() {
        limiterCache.invalidateAll();
    }
}
