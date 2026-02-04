package com.aegisx.dataplane;

import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import com.aegisx.storage.RedisAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 分布式限流器
 * 基于Redis的分布式限流（第二层限流）
 * 
 * 设计要点：
 * - 本地限流通过后再检查Redis（双层限流）
 * - Redis不可用时降级为仅本地限流（宽松模式）
 * - 超时控制：50ms，超时则放行
 */
public class DistributedRateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(DistributedRateLimiter.class);
    
    private static final long REDIS_TIMEOUT_MS = 50;
    
    private final RedisAdapter redisAdapter;
    
    public DistributedRateLimiter(RedisAdapter redisAdapter) {
        this.redisAdapter = redisAdapter;
    }
    
    /**
     * 尝试获取许可（分布式限流）
     * 
     * @param rule 限流规则
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param permits 需要的许可数
     * @return true：分布式限流通过，false：分布式限流拒绝
     */
    public boolean tryAcquire(RateLimitRule rule, String resource, RuleDimension dimension, int permits) {
        if (!rule.isEnabled() || !rule.isDistributed()) {
            return true; // 非分布式限流或未启用，直接通过
        }
        
        String key = buildRedisKey(resource, dimension);
        long limit = getLimit(rule);
        int window = rule.getTimeWindow();
        
        try {
            // 同步调用，带超时控制
            CompletableFuture<Boolean> future = redisAdapter.checkRateLimitAsync(key, limit, window);
            Boolean result = future.get(REDIS_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            
            if (result == null || !result) {
                logger.debug("Distributed rate limit exceeded: resource={}, dimension={}, limit={}", 
                        resource, dimension, limit);
                return false;
            }
            
            return true;
        } catch (java.util.concurrent.TimeoutException e) {
            // Redis超时，降级为宽松模式（放行）
            logger.warn("Redis timeout, allowing request: resource={}, dimension={}", resource, dimension);
            return true;
        } catch (Exception e) {
            // Redis异常，降级为宽松模式（放行）
            logger.error("Redis error, allowing request: resource={}, dimension={}, error={}", 
                    resource, dimension, e.getMessage());
            return true;
        }
    }
    
    /**
     * 构建Redis key
     * 格式：aegisx:limit:{resource}:{dimension}:{window}
     */
    private String buildRedisKey(String resource, RuleDimension dimension) {
        return "aegisx:limit:" + resource + ":" + dimension.name();
    }
    
    /**
     * 获取限流阈值
     */
    private long getLimit(RateLimitRule rule) {
        if (rule.getQps() > 0) {
            return rule.getQps() * rule.getTimeWindow();
        }
        if (rule.getTps() > 0) {
            return rule.getTps() * rule.getTimeWindow();
        }
        return rule.getConcurrency();
    }
}
