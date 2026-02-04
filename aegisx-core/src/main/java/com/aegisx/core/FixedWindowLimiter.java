package com.aegisx.core;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 固定窗口限流器
 * 基于时间窗口的计数器，每个窗口重置计数
 * 
 * 优点：实现简单，内存占用小
 * 缺点：窗口边界可能出现流量突增（如窗口切换瞬间）
 */
public class FixedWindowLimiter implements RateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(FixedWindowLimiter.class);
    
    /**
     * 窗口计数器
     * Key: resource:dimension:windowStartTime
     * Value: 当前窗口的请求计数
     */
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();
    
    private final RateLimitRule rule;
    
    public FixedWindowLimiter(RateLimitRule rule) {
        if (rule.getAlgorithm() != LimitAlgorithm.FIXED_WINDOW) {
            throw new IllegalArgumentException("Rule algorithm must be FIXED_WINDOW");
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
        long currentTime = System.currentTimeMillis();
        long windowStartTime = getWindowStartTime(currentTime);
        
        WindowCounter counter = counters.computeIfAbsent(key, k -> new WindowCounter(windowStartTime));
        
        // 检查窗口是否过期
        if (counter.windowStartTime != windowStartTime) {
            // CAS更新窗口
            synchronized (counter) {
                if (counter.windowStartTime != windowStartTime) {
                    counter.windowStartTime = windowStartTime;
                    counter.count.set(0);
                }
            }
        }
        
        // 获取当前计数
        long currentCount = counter.count.get();
        long limit = getLimit();
        
        // 检查是否超限
        if (currentCount + permits > limit) {
            logger.debug("Rate limit exceeded: resource={}, dimension={}, current={}, limit={}", 
                    resource, dimension, currentCount, limit);
            return false;
        }
        
        // CAS增加计数
        long newCount = counter.count.addAndGet(permits);
        if (newCount > limit) {
            // 回滚
            counter.count.addAndGet(-permits);
            return false;
        }
        
        return true;
    }
    
    @Override
    public void release(String resource, RuleDimension dimension, int permits) {
        // 固定窗口限流不需要释放（基于时间窗口自动重置）
    }
    
    @Override
    public long getAvailablePermits(String resource, RuleDimension dimension) {
        String key = buildKey(resource, dimension);
        WindowCounter counter = counters.get(key);
        if (counter == null) {
            return getLimit();
        }
        
        long currentTime = System.currentTimeMillis();
        long windowStartTime = getWindowStartTime(currentTime);
        
        if (counter.windowStartTime != windowStartTime) {
            return getLimit();
        }
        
        long currentCount = counter.count.get();
        long limit = getLimit();
        return Math.max(0, limit - currentCount);
    }
    
    private long getWindowStartTime(long currentTime) {
        long windowSize = rule.getTimeWindow() * 1000L; // 转换为毫秒
        return (currentTime / windowSize) * windowSize;
    }
    
    private long getLimit() {
        if (rule.getQps() > 0) {
            return rule.getQps() * rule.getTimeWindow(); // QPS * 窗口秒数
        }
        if (rule.getTps() > 0) {
            return rule.getTps() * rule.getTimeWindow();
        }
        return rule.getConcurrency();
    }
    
    private String buildKey(String resource, RuleDimension dimension) {
        return resource + ":" + dimension.name();
    }
    
    /**
     * 窗口计数器
     */
    private static class WindowCounter {
        volatile long windowStartTime;
        final AtomicLong count;
        
        WindowCounter(long windowStartTime) {
            this.windowStartTime = windowStartTime;
            this.count = new AtomicLong(0);
        }
    }
}
