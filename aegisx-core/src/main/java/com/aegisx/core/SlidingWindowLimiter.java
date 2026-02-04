package com.aegisx.core;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * 滑动窗口限流器
 * 基于时间轮的滑动窗口，平滑限流
 * 
 * 优点：相比固定窗口，流量更平滑，不会出现窗口边界突增
 * 缺点：内存占用较大（需要存储多个时间段的计数）
 */
public class SlidingWindowLimiter implements RateLimiter {
    
    private static final Logger logger = LoggerFactory.getLogger(SlidingWindowLimiter.class);
    
    /**
     * 滑动窗口分段数（将时间窗口分成多个小段）
     */
    private static final int SEGMENT_COUNT = 10;
    
    /**
     * 窗口数据
     * Key: resource:dimension
     * Value: 滑动窗口数据
     */
    private final ConcurrentHashMap<String, SlidingWindow> windows = new ConcurrentHashMap<>();
    
    private final RateLimitRule rule;
    
    public SlidingWindowLimiter(RateLimitRule rule) {
        if (rule.getAlgorithm() != LimitAlgorithm.SLIDING_WINDOW) {
            throw new IllegalArgumentException("Rule algorithm must be SLIDING_WINDOW");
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
        SlidingWindow window = windows.computeIfAbsent(key, k -> new SlidingWindow());
        
        long currentTime = System.currentTimeMillis();
        long windowSize = rule.getTimeWindow() * 1000L; // 转换为毫秒
        long segmentSize = windowSize / SEGMENT_COUNT;
        
        // 清理过期段
        window.cleanExpiredSegments(currentTime, windowSize);
        
        // 计算当前段索引
        long segmentIndex = (currentTime / segmentSize) % SEGMENT_COUNT;
        int idx = (int) segmentIndex;
        
        // 更新当前段计数
        window.segments[idx].add(permits);
        window.segmentTimes[idx] = currentTime;
        
        // 计算窗口内总计数
        long totalCount = 0;
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            long segmentTime = window.segmentTimes[i];
            if (segmentTime > 0 && currentTime - segmentTime < windowSize) {
                totalCount += window.segments[i].sum();
            }
        }
        
        long limit = getLimit();
        if (totalCount > limit) {
            // 回滚
            window.segments[idx].add(-permits);
            logger.debug("Rate limit exceeded: resource={}, dimension={}, total={}, limit={}", 
                    resource, dimension, totalCount, limit);
            return false;
        }
        
        return true;
    }
    
    @Override
    public void release(String resource, RuleDimension dimension, int permits) {
        // 滑动窗口限流不需要释放（基于时间窗口自动过期）
    }
    
    @Override
    public long getAvailablePermits(String resource, RuleDimension dimension) {
        String key = buildKey(resource, dimension);
        SlidingWindow window = windows.get(key);
        if (window == null) {
            return getLimit();
        }
        
        long currentTime = System.currentTimeMillis();
        long windowSize = rule.getTimeWindow() * 1000L;
        window.cleanExpiredSegments(currentTime, windowSize);
        
        long totalCount = 0;
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            long segmentTime = window.segmentTimes[i];
            if (segmentTime > 0 && currentTime - segmentTime < windowSize) {
                totalCount += window.segments[i].sum();
            }
        }
        
        long limit = getLimit();
        return Math.max(0, limit - totalCount);
    }
    
    private long getLimit() {
        if (rule.getQps() > 0) {
            return rule.getQps() * rule.getTimeWindow();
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
     * 滑动窗口数据结构
     */
    private static class SlidingWindow {
        final LongAdder[] segments;
        final long[] segmentTimes;
        
        SlidingWindow() {
            this.segments = new LongAdder[SEGMENT_COUNT];
            this.segmentTimes = new long[SEGMENT_COUNT];
            for (int i = 0; i < SEGMENT_COUNT; i++) {
                segments[i] = new LongAdder();
            }
        }
        
        void cleanExpiredSegments(long currentTime, long windowSize) {
            for (int i = 0; i < SEGMENT_COUNT; i++) {
                if (segmentTimes[i] > 0 && currentTime - segmentTimes[i] >= windowSize) {
                    segments[i].reset();
                    segmentTimes[i] = 0;
                }
            }
        }
    }
}
