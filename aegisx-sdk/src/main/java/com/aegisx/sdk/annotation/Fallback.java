package com.aegisx.sdk.annotation;

import java.lang.annotation.*;

/**
 * 降级注解
 * 用于指定降级方法
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Fallback {
    
    /**
     * 降级方法名
     */
    String fallbackMethod();
    
    /**
     * 降级返回的默认值（JSON格式）
     */
    String defaultValue() default "";
}
