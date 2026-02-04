package com.aegisx.core;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 漏桶限流器
 * 固定流出速率，平滑流量
 * 
 * 优点：流量输出非常平滑，适合需要稳定输出的场景
 * 缺点：无法应对突发流量（即使桶未满，流出速率也是固定的）
 */
public class LeakyBucketLimiter implements RateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(LeakyBucketLimiter.class);
    
    /**
     * 漏桶数据
     * Key: resource:dimension
     * Value: 漏桶状态
     */
    private final ConcurrentHashMap<String, LeakyBucket> buckets = new ConcurrentHashMap<>();
    
    private final RateLimitRule rule;
    
    public LeakyBucketLimiter(RateLimitRule rule) {
        if (rule.getAlgorithm() != LimitAlgorithm.LEAKY_BUCKET) {
            throw new IllegalArgumentException("Rule algorithm must be LEAKY_BUCKET");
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
        LeakyBucket bucket = buckets.computeIfAbsent(key, k -> new LeakyBucket());
        
        long currentTime = System.nanoTime();
        long capacity = rule.getLeakyBucketCapacity();
        double leakRate = rule.getLeakyBucketLeakRate(); // 每秒流出速率
        
        // 计算自上次更新以来的流出量
        long elapsedNanos = currentTime - bucket.lastUpdateTime;
        double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
        long leaked = (long) (elapsedSeconds * leakRate);
        
        // 更新桶中水量（考虑流出）
        long currentWater;
        synchronized (bucket) {
            long water = bucket.water.get();
            long newWater = Math.max(0, water - leaked);
            bucket.water.set(newWater);
            bucket.lastUpdateTime = currentTime;
            currentWater = bucket.water.get();
        }
        
        // 检查是否可以加入新请求
        if (currentWater + permits > capacity) {
            logger.debug("Leaky bucket full: resource={}, dimension={}, water={}, capacity={}", 
                    resource, dimension, currentWater, capacity);
            return false;
        }
        
        // 增加水量
        bucket.water.addAndGet(permits);
        return true;
    }
    
    @Override
    public void release(String resource, RuleDimension dimension, int permits) {
        // 漏桶限流不需要释放（自动流出）
    }
    
    @Override
    public long getAvailablePermits(String resource, RuleDimension dimension) {
        String key = buildKey(resource, dimension);
        LeakyBucket bucket = buckets.get(key);
        if (bucket == null) {
            return rule.getLeakyBucketCapacity();
        }
        
        long currentTime = System.nanoTime();
        double leakRate = rule.getLeakyBucketLeakRate();
        long elapsedNanos = currentTime - bucket.lastUpdateTime;
        double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
        long leaked = (long) (elapsedSeconds * leakRate);
        
        synchronized (bucket) {
            long water = bucket.water.get();
            long newWater = Math.max(0, water - leaked);
            bucket.water.set(newWater);
            bucket.lastUpdateTime = currentTime;
            water = bucket.water.get();
            
            long capacity = rule.getLeakyBucketCapacity();
            return Math.max(0, capacity - water);
        }
    }
    
    private String buildKey(String resource, RuleDimension dimension) {
        return resource + ":" + dimension.name();
    }
    
    /**
     * 漏桶数据结构
     */
    private static class LeakyBucket {
        final AtomicLong water; // 当前水量
        volatile long lastUpdateTime; // 上次更新时间（纳秒）
        
        LeakyBucket() {
            this.water = new AtomicLong(0);
            this.lastUpdateTime = System.nanoTime();
        }
    }
}
