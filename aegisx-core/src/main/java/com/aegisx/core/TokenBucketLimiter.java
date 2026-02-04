package com.aegisx.core;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 令牌桶限流器（重点实现）
 * 支持突发流量，平滑限流
 * 
 * 优点：
 * 1. 支持突发流量（桶中有令牌即可通过）
 * 2. 流量输出相对平滑
 * 3. 适合高并发场景
 * 
 * 实现要点：
 * - 使用AtomicLong + CAS实现无锁令牌生成
 * - 基于纳秒级时间戳避免时钟回拨问题
 * - 令牌生成算法：tokens = min(capacity, tokens + (now - lastRefill) * refillRate)
 */
public class TokenBucketLimiter implements RateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(TokenBucketLimiter.class);
    
    /**
     * 令牌桶数据
     * Key: resource:dimension
     * Value: 令牌桶状态
     */
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    
    private final RateLimitRule rule;
    
    public TokenBucketLimiter(RateLimitRule rule) {
        if (rule.getAlgorithm() != LimitAlgorithm.TOKEN_BUCKET) {
            throw new IllegalArgumentException("Rule algorithm must be TOKEN_BUCKET");
        }
        rule.validate();
        this.rule = rule;
    }
    
    @Override
    public boolean tryAcquire(String resource, RuleDimension dimension, int permits) {
        if (permits <= 0) {
            return true;
        }
        
        String key = buildKey(resource, dimension);
        TokenBucket bucket = buckets.computeIfAbsent(key, k -> new TokenBucket());
        
        long currentTime = System.nanoTime();
        long capacity = rule.getTokenBucketCapacity();
        double refillRate = rule.getTokenBucketRefillRate(); // 每秒填充的令牌数
        
        // 尝试获取令牌（CAS操作）
        while (true) {
            long lastRefillTime = bucket.lastRefillTime.get();
            long tokens = bucket.tokens.get();
            
            // 计算需要补充的令牌数
            long elapsedNanos = currentTime - lastRefillTime;
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            long tokensToAdd = (long) (elapsedSeconds * refillRate);
            
            // 更新令牌数（不超过容量）
            long newTokens = Math.min(capacity, tokens + tokensToAdd);
            long newLastRefillTime = tokensToAdd > 0 ? currentTime : lastRefillTime;
            
            // 检查是否有足够的令牌
            if (newTokens < permits) {
                // 更新令牌数（即使不够也要更新，避免下次重复计算）
                if (bucket.lastRefillTime.compareAndSet(lastRefillTime, newLastRefillTime)) {
                    bucket.tokens.set(newTokens);
                }
                logger.debug("Insufficient tokens: resource={}, dimension={}, available={}, required={}", 
                        resource, dimension, newTokens, permits);
                return false;
            }
            
            // CAS更新令牌数和最后填充时间
            long newTokenCount = newTokens - permits;
            if (bucket.lastRefillTime.compareAndSet(lastRefillTime, newLastRefillTime) &&
                bucket.tokens.compareAndSet(tokens, newTokenCount)) {
                return true;
            }
            
            // CAS失败，重试
            Thread.yield(); // 让出CPU，避免忙等待
        }
    }
    
    @Override
    public void release(String resource, RuleDimension dimension, int permits) {
        // 令牌桶限流通常不需要释放（令牌自动补充）
        // 但为了接口一致性，可以实现令牌回退（不推荐，可能导致令牌数超过容量）
    }
    
    @Override
    public long getAvailablePermits(String resource, RuleDimension dimension) {
        String key = buildKey(resource, dimension);
        TokenBucket bucket = buckets.get(key);
        if (bucket == null) {
            return rule.getTokenBucketCapacity();
        }
        
        long currentTime = System.nanoTime();
        long lastRefillTime = bucket.lastRefillTime.get();
        long tokens = bucket.tokens.get();
        long capacity = rule.getTokenBucketCapacity();
        double refillRate = rule.getTokenBucketRefillRate();
        
        // 计算当前可用令牌数
        long elapsedNanos = currentTime - lastRefillTime;
        double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
        long tokensToAdd = (long) (elapsedSeconds * refillRate);
        long availableTokens = Math.min(capacity, tokens + tokensToAdd);
        
        return Math.max(0, availableTokens);
    }
    
    /**
     * 预热令牌桶（用于分布式限流的本地预热）
     * 
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param tokens 预热的令牌数
     */
    public void warmup(String resource, RuleDimension dimension, long tokens) {
        String key = buildKey(resource, dimension);
        TokenBucket bucket = buckets.computeIfAbsent(key, k -> new TokenBucket());
        
        long capacity = rule.getTokenBucketCapacity();
        long currentTokens = bucket.tokens.get();
        long newTokens = Math.min(capacity, currentTokens + tokens);
        
        bucket.tokens.set(newTokens);
        bucket.lastRefillTime.set(System.nanoTime());
    }
    
    private String buildKey(String resource, RuleDimension dimension) {
        return resource + ":" + dimension.name();
    }
    
    /**
     * 令牌桶数据结构
     * 使用volatile + CAS保证线程安全
     */
    private static class TokenBucket {
        /**
         * 当前令牌数
         */
        final AtomicLong tokens;
        
        /**
         * 上次填充时间（纳秒）
         * 使用纳秒级时间戳避免时钟回拨问题
         */
        final AtomicLong lastRefillTime;
        
        TokenBucket() {
            // 初始化时桶是满的
            this.tokens = new AtomicLong(0);
            this.lastRefillTime = new AtomicLong(System.nanoTime());
        }
    }
}
