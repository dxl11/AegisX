package com.aegisx.core;

import com.aegisx.common.CircuitBreakerRule;
import com.lmax.disruptor.EventHandler;
import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.dsl.Disruptor;
import com.lmax.disruptor.util.DaemonThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 熔断状态机
 * 
 * 状态转换：
 * CLOSED → OPEN：失败率/慢调用比例超过阈值，或RT超过阈值
 * OPEN → HALF_OPEN：经过recoveryTimeout后自动转换
 * HALF_OPEN → CLOSED：探测请求成功率达到阈值
 * HALF_OPEN → OPEN：探测请求失败
 * 
 * 实现要点：
 * - 使用AtomicReference保证状态原子性
 * - 滑动窗口统计失败率（最近N次请求）
 * - 使用LongAdder统计成功/失败/慢调用次数
 * - 状态变更事件发布到Disruptor（异步处理，不阻塞主链路）
 */
public class CircuitBreakerStateMachine {
    
    private static final Logger logger = LoggerFactory.getLogger(CircuitBreakerStateMachine.class);
    
    private final CircuitBreakerRule rule;
    
    /**
     * 当前状态（原子引用，保证线程安全）
     */
    private final AtomicReference<CircuitBreakerState> state;
    
    /**
     * 状态变更时间（毫秒）
     */
    private final AtomicLong stateChangeTime;
    
    /**
     * 指标统计
     */
    private final CircuitBreakerMetrics metrics;
    
    /**
     * 滑动窗口（用于统计最近N次请求）
     */
    private final SlidingWindow slidingWindow;
    
    /**
     * 半开状态下的请求计数
     */
    private final AtomicLong halfOpenRequestCount;
    
    /**
     * 半开状态下的成功计数
     */
    private final AtomicLong halfOpenSuccessCount;
    
    /**
     * Disruptor事件总线（用于异步处理状态变更事件）
     */
    private final Disruptor<StateChangeEvent> disruptor;
    private final RingBuffer<StateChangeEvent> ringBuffer;
    
    public CircuitBreakerStateMachine(CircuitBreakerRule rule) {
        rule.validate();
        this.rule = rule;
        this.state = new AtomicReference<>(CircuitBreakerState.CLOSED);
        this.stateChangeTime = new AtomicLong(System.currentTimeMillis());
        this.metrics = new CircuitBreakerMetrics();
        this.slidingWindow = new SlidingWindow(rule.getSlidingWindowSize());
        this.halfOpenRequestCount = new AtomicLong(0);
        this.halfOpenSuccessCount = new AtomicLong(0);
        
        // 初始化Disruptor
        this.disruptor = new Disruptor<>(
                StateChangeEvent::new,
                1024,
                DaemonThreadFactory.INSTANCE
        );
        this.disruptor.handleEventsWith(new StateChangeEventHandler());
        this.disruptor.start();
        this.ringBuffer = disruptor.getRingBuffer();
    }
    
    /**
     * 检查是否允许请求通过
     * 
     * @return true：允许通过，false：熔断开启，拒绝请求
     */
    public boolean allowRequest() {
        CircuitBreakerState currentState = state.get();
        
        switch (currentState) {
            case CLOSED:
                return true;
                
            case OPEN:
                // 检查是否应该进入半开状态
                long openTime = stateChangeTime.get();
                long currentTime = System.currentTimeMillis();
                if (currentTime - openTime >= rule.getRecoveryTimeout()) {
                    if (transitionToHalfOpen()) {
                        logger.info("Circuit breaker transitioning to HALF_OPEN: resource={}", rule.getResource());
                        return true; // 半开状态允许探测请求
                    }
                }
                return false;
                
            case HALF_OPEN:
                // 半开状态允许少量探测请求
                long requestCount = halfOpenRequestCount.incrementAndGet();
                if (requestCount > rule.getHalfOpenRequests()) {
                    halfOpenRequestCount.decrementAndGet();
                    return false;
                }
                return true;
                
            default:
                return false;
        }
    }
    
    /**
     * 记录请求成功
     * 
     * @param responseTime 响应时间（纳秒）
     */
    public void recordSuccess(long responseTime) {
        boolean isSlowCall = responseTime > rule.getSlowCallRtThreshold() * 1_000_000L;
        metrics.recordRequest(true, responseTime, isSlowCall);
        slidingWindow.addResult(true, responseTime, isSlowCall);
        
        CircuitBreakerState currentState = state.get();
        if (currentState == CircuitBreakerState.HALF_OPEN) {
            long successCount = halfOpenSuccessCount.incrementAndGet();
            if (successCount >= rule.getHalfOpenSuccessThreshold()) {
                transitionToClosed();
                logger.info("Circuit breaker closed after successful probes: resource={}", rule.getResource());
            }
        } else if (currentState == CircuitBreakerState.CLOSED) {
            // 检查是否需要开启熔断
            checkAndOpenIfNeeded();
        }
    }
    
    /**
     * 记录请求失败
     */
    public void recordFailure(long responseTime) {
        boolean isSlowCall = responseTime > rule.getSlowCallRtThreshold() * 1_000_000L;
        metrics.recordRequest(false, responseTime, isSlowCall);
        slidingWindow.addResult(false, responseTime, isSlowCall);
        
        CircuitBreakerState currentState = state.get();
        if (currentState == CircuitBreakerState.HALF_OPEN) {
            // 半开状态下失败，立即开启熔断
            transitionToOpen();
            logger.warn("Circuit breaker opened after probe failure: resource={}", rule.getResource());
        } else if (currentState == CircuitBreakerState.CLOSED) {
            // 检查是否需要开启熔断
            checkAndOpenIfNeeded();
        }
    }
    
    /**
     * 检查是否需要开启熔断
     */
    private void checkAndOpenIfNeeded() {
        if (!rule.isEnabled()) {
            return;
        }
        
        CircuitBreakerMetrics.MetricsSnapshot snapshot = slidingWindow.getSnapshot();
        if (snapshot.getTotalRequests() < rule.getMinimumRequests()) {
            return; // 请求数不足，不开启熔断
        }
        
        // 检查失败率阈值
        if (snapshot.getFailureRatio() >= rule.getFailureRatioThreshold()) {
            transitionToOpen();
            logger.warn("Circuit breaker opened due to high failure ratio: resource={}, ratio={}", 
                    rule.getResource(), snapshot.getFailureRatio());
            return;
        }
        
        // 检查慢调用比例阈值
        if (snapshot.getSlowCallRatio() >= rule.getSlowCallRatioThreshold()) {
            transitionToOpen();
            logger.warn("Circuit breaker opened due to high slow call ratio: resource={}, ratio={}", 
                    rule.getResource(), snapshot.getSlowCallRatio());
            return;
        }
    }
    
    /**
     * 转换到开启状态
     */
    private void transitionToOpen() {
        if (state.compareAndSet(CircuitBreakerState.CLOSED, CircuitBreakerState.OPEN) ||
            state.compareAndSet(CircuitBreakerState.HALF_OPEN, CircuitBreakerState.OPEN)) {
            stateChangeTime.set(System.currentTimeMillis());
            publishStateChangeEvent(CircuitBreakerState.OPEN);
        }
    }
    
    /**
     * 转换到半开状态
     */
    private boolean transitionToHalfOpen() {
        if (state.compareAndSet(CircuitBreakerState.OPEN, CircuitBreakerState.HALF_OPEN)) {
            stateChangeTime.set(System.currentTimeMillis());
            halfOpenRequestCount.set(0);
            halfOpenSuccessCount.set(0);
            publishStateChangeEvent(CircuitBreakerState.HALF_OPEN);
            return true;
        }
        return false;
    }
    
    /**
     * 转换到关闭状态
     */
    private void transitionToClosed() {
        if (state.compareAndSet(CircuitBreakerState.HALF_OPEN, CircuitBreakerState.CLOSED)) {
            stateChangeTime.set(System.currentTimeMillis());
            halfOpenRequestCount.set(0);
            halfOpenSuccessCount.set(0);
            slidingWindow.reset();
            publishStateChangeEvent(CircuitBreakerState.CLOSED);
        }
    }
    
    /**
     * 发布状态变更事件到Disruptor（异步处理，不阻塞主链路）
     */
    private void publishStateChangeEvent(CircuitBreakerState newState) {
        long sequence = ringBuffer.next();
        try {
            StateChangeEvent event = ringBuffer.get(sequence);
            event.resource = rule.getResource();
            event.oldState = state.get();
            event.newState = newState;
            event.timestamp = System.currentTimeMillis();
        } finally {
            ringBuffer.publish(sequence);
        }
    }
    
    /**
     * 获取当前状态
     */
    public CircuitBreakerState getState() {
        return state.get();
    }
    
    /**
     * 获取指标
     */
    public CircuitBreakerMetrics getMetrics() {
        return metrics;
    }
    
    /**
     * 关闭资源
     */
    public void shutdown() {
        disruptor.shutdown();
    }
    
    /**
     * 状态变更事件
     */
    private static class StateChangeEvent {
        String resource;
        CircuitBreakerState oldState;
        CircuitBreakerState newState;
        long timestamp;
    }
    
    /**
     * 状态变更事件处理器
     */
    private static class StateChangeEventHandler implements EventHandler<StateChangeEvent> {
        private static final Logger logger = LoggerFactory.getLogger(StateChangeEventHandler.class);
        
        @Override
        public void onEvent(StateChangeEvent event, long sequence, boolean endOfBatch) {
            logger.info("Circuit breaker state changed: resource={}, {} -> {}, timestamp={}", 
                    event.resource, event.oldState, event.newState, event.timestamp);
            // 这里可以扩展：发送到监控系统、告警等
        }
    }
    
    /**
     * 滑动窗口（用于统计最近N次请求）
     */
    private static class SlidingWindow {
        private final int windowSize;
        private final boolean[] results;
        private final long[] responseTimes;
        private final boolean[] slowCalls;
        private int index;
        private int count;
        
        SlidingWindow(int windowSize) {
            this.windowSize = windowSize;
            this.results = new boolean[windowSize];
            this.responseTimes = new long[windowSize];
            this.slowCalls = new boolean[windowSize];
            this.index = 0;
            this.count = 0;
        }
        
        synchronized void addResult(boolean success, long responseTime, boolean isSlowCall) {
            results[index] = success;
            responseTimes[index] = responseTime;
            slowCalls[index] = isSlowCall;
            index = (index + 1) % windowSize;
            if (count < windowSize) {
                count++;
            }
        }
        
        synchronized CircuitBreakerMetrics.MetricsSnapshot getSnapshot() {
            long totalRequests = count;
            long successRequests = 0;
            long failureRequests = 0;
            long slowCallRequests = 0;
            long totalResponseTime = 0;
            
            for (int i = 0; i < count; i++) {
                if (results[i]) {
                    successRequests++;
                } else {
                    failureRequests++;
                }
                if (slowCalls[i]) {
                    slowCallRequests++;
                }
                totalResponseTime += responseTimes[i];
            }
            
            return new CircuitBreakerMetrics.MetricsSnapshot(
                    totalRequests, successRequests, failureRequests, slowCallRequests, totalResponseTime
            );
        }
        
        synchronized void reset() {
            index = 0;
            count = 0;
        }
    }
}
