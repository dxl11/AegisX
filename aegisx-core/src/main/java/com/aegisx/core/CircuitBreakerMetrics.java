package com.aegisx.core;

import java.util.concurrent.atomic.LongAdder;

/**
 * 熔断器指标统计
 * 使用LongAdder提升高并发场景下的性能
 */
public class CircuitBreakerMetrics {
    
    /**
     * 总请求数
     */
    private final LongAdder totalRequests = new LongAdder();
    
    /**
     * 成功请求数
     */
    private final LongAdder successRequests = new LongAdder();
    
    /**
     * 失败请求数
     */
    private final LongAdder failureRequests = new LongAdder();
    
    /**
     * 慢调用数
     */
    private final LongAdder slowCallRequests = new LongAdder();
    
    /**
     * 总响应时间（纳秒）
     */
    private final LongAdder totalResponseTime = new LongAdder();
    
    /**
     * 记录请求结果
     * 
     * @param success 是否成功
     * @param responseTime 响应时间（纳秒）
     * @param isSlowCall 是否慢调用
     */
    public void recordRequest(boolean success, long responseTime, boolean isSlowCall) {
        totalRequests.increment();
        totalResponseTime.add(responseTime);
        
        if (success) {
            successRequests.increment();
        } else {
            failureRequests.increment();
        }
        
        if (isSlowCall) {
            slowCallRequests.increment();
        }
    }
    
    /**
     * 计算失败率
     */
    public double getFailureRatio() {
        long total = totalRequests.sum();
        if (total == 0) {
            return 0.0;
        }
        return (double) failureRequests.sum() / total;
    }
    
    /**
     * 计算慢调用比例
     */
    public double getSlowCallRatio() {
        long total = totalRequests.sum();
        if (total == 0) {
            return 0.0;
        }
        return (double) slowCallRequests.sum() / total;
    }
    
    /**
     * 计算平均响应时间（毫秒）
     */
    public double getAverageResponseTime() {
        long total = totalRequests.sum();
        if (total == 0) {
            return 0.0;
        }
        return totalResponseTime.sum() / 1_000_000.0 / total;
    }
    
    /**
     * 获取总请求数
     */
    public long getTotalRequests() {
        return totalRequests.sum();
    }
    
    /**
     * 获取成功请求数
     */
    public long getSuccessRequests() {
        return successRequests.sum();
    }
    
    /**
     * 获取失败请求数
     */
    public long getFailureRequests() {
        return failureRequests.sum();
    }
    
    /**
     * 获取慢调用数
     */
    public long getSlowCallRequests() {
        return slowCallRequests.sum();
    }
    
    /**
     * 重置指标（用于滑动窗口）
     */
    public void reset() {
        totalRequests.reset();
        successRequests.reset();
        failureRequests.reset();
        slowCallRequests.reset();
        totalResponseTime.reset();
    }
    
    /**
     * 获取当前指标快照（用于滑动窗口）
     */
    public MetricsSnapshot snapshot() {
        return new MetricsSnapshot(
                totalRequests.sum(),
                successRequests.sum(),
                failureRequests.sum(),
                slowCallRequests.sum(),
                totalResponseTime.sum()
        );
    }
    
    /**
     * 指标快照
     */
    public static class MetricsSnapshot {
        private final long totalRequests;
        private final long successRequests;
        private final long failureRequests;
        private final long slowCallRequests;
        private final long totalResponseTime;
        
        public MetricsSnapshot(long totalRequests, long successRequests, long failureRequests,
                              long slowCallRequests, long totalResponseTime) {
            this.totalRequests = totalRequests;
            this.successRequests = successRequests;
            this.failureRequests = failureRequests;
            this.slowCallRequests = slowCallRequests;
            this.totalResponseTime = totalResponseTime;
        }
        
        public double getFailureRatio() {
            if (totalRequests == 0) {
                return 0.0;
            }
            return (double) failureRequests / totalRequests;
        }
        
        public double getSlowCallRatio() {
            if (totalRequests == 0) {
                return 0.0;
            }
            return (double) slowCallRequests / totalRequests;
        }
        
        public double getAverageResponseTime() {
            if (totalRequests == 0) {
                return 0.0;
            }
            return totalResponseTime / 1_000_000.0 / totalRequests;
        }
        
        public long getTotalRequests() {
            return totalRequests;
        }
    }
}
