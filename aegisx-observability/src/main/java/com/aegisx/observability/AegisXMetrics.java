package com.aegisx.observability;

import com.aegisx.common.RuleDimension;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * AegisX指标收集器
 * 用于Prometheus指标采集
 */
public class AegisXMetrics {
    
    private static final Logger logger = LoggerFactory.getLogger(AegisXMetrics.class);
    
    private final MeterRegistry meterRegistry;
    
    /**
     * 限流计数器
     * Key: resource:dimension
     */
    private final ConcurrentHashMap<String, Counter> rateLimitCounters = new ConcurrentHashMap<>();
    
    /**
     * 熔断状态Gauge
     * Key: resource
     */
    private final ConcurrentHashMap<String, Gauge> circuitBreakerGauges = new ConcurrentHashMap<>();
    
    /**
     * 响应时间Timer
     */
    private final ConcurrentHashMap<String, Timer> responseTimeTimers = new ConcurrentHashMap<>();
    
    public AegisXMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }
    
    /**
     * 记录限流结果
     */
    public void recordRateLimit(String resource, RuleDimension dimension, boolean allowed) {
        String key = resource + ":" + dimension.name();
        Counter counter = rateLimitCounters.computeIfAbsent(key, k -> 
                Counter.builder("aegisx_rate_limit_total")
                        .description("Total number of rate limit checks")
                        .tag("resource", resource)
                        .tag("dimension", dimension.name())
                        .tag("result", allowed ? "allowed" : "rejected")
                        .register(meterRegistry)
        );
        counter.increment();
    }
    
    /**
     * 记录熔断状态
     */
    public void recordCircuitBreakerState(String resource, int state) {
        // state: 0=CLOSED, 1=OPEN, 2=HALF_OPEN
        Gauge gauge = circuitBreakerGauges.computeIfAbsent(resource, k ->
                Gauge.builder("aegisx_circuit_breaker_state", () -> state)
                        .description("Circuit breaker state (0=CLOSED, 1=OPEN, 2=HALF_OPEN)")
                        .tag("resource", resource)
                        .register(meterRegistry)
        );
    }
    
    /**
     * 记录响应时间
     */
    public void recordResponseTime(String resource, long responseTimeNanos) {
        Timer timer = responseTimeTimers.computeIfAbsent(resource, k ->
                Timer.builder("aegisx_request_rt")
                        .description("Request response time")
                        .tag("resource", resource)
                        .register(meterRegistry)
        );
        timer.record(responseTimeNanos, TimeUnit.NANOSECONDS);
    }
    
    /**
     * 记录失败率
     */
    public void recordFailureRate(String resource, double failureRate) {
        Gauge.builder("aegisx_circuit_breaker_failure_rate", () -> failureRate)
                .description("Circuit breaker failure rate")
                .tag("resource", resource)
                .register(meterRegistry);
    }
    
    /**
     * 记录QPS
     */
    public void recordQps(String resource, RuleDimension dimension, double qps) {
        Gauge.builder("aegisx_rate_limit_qps", () -> qps)
                .description("Current QPS")
                .tag("resource", resource)
                .tag("dimension", dimension.name())
                .register(meterRegistry);
    }
}
