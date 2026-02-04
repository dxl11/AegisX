package com.aegisx.sdk.annotation;

import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RuleDimension;

import java.lang.annotation.*;

/**
 * 限流注解
 * 用于方法级别的限流控制
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {
    
    /**
     * 资源标识（默认使用方法名）
     */
    String resource() default "";
    
    /**
     * QPS限制（每秒请求数）
     */
    long qps() default 100;
    
    /**
     * 限流算法
     */
    LimitAlgorithm algorithm() default LimitAlgorithm.TOKEN_BUCKET;
    
    /**
     * 限流维度
     */
    RuleDimension dimension() default RuleDimension.METHOD;
    
    /**
     * 是否分布式限流
     */
    boolean distributed() default false;
    
    /**
     * 时间窗口（秒，用于固定窗口和滑动窗口）
     */
    int timeWindow() default 1;
    
    /**
     * 令牌桶容量（用于令牌桶算法）
     */
    long tokenBucketCapacity() default 100;
    
    /**
     * 令牌桶填充速率（每秒填充的令牌数）
     */
    double tokenBucketRefillRate() default 100.0;
    
    /**
     * 限流拒绝时的错误消息
     */
    String errorMessage() default "Rate limit exceeded";
}
