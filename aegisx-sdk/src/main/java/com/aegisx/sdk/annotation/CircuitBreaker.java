package com.aegisx.sdk.annotation;

import java.lang.annotation.*;

/**
 * 熔断注解
 * 用于方法级别的熔断控制
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CircuitBreaker {
    
    /**
     * 资源标识（默认使用方法名）
     */
    String resource() default "";
    
    /**
     * 失败率阈值（0.0-1.0，如0.5表示50%）
     */
    double failureRatioThreshold() default 0.5;
    
    /**
     * 慢调用RT阈值（毫秒）
     */
    long slowCallRtThreshold() default 1000;
    
    /**
     * 慢调用比例阈值（0.0-1.0）
     */
    double slowCallRatioThreshold() default 0.5;
    
    /**
     * 最小请求数（达到此数量后才开始统计失败率）
     */
    int minimumRequests() default 10;
    
    /**
     * 熔断开启后的恢复超时时间（毫秒）
     */
    long recoveryTimeout() default 60000;
    
    /**
     * 半开状态下的探测请求数
     */
    int halfOpenRequests() default 5;
    
    /**
     * 半开状态下成功请求数阈值
     */
    int halfOpenSuccessThreshold() default 3;
}
