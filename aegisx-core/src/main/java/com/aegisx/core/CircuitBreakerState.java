package com.aegisx.core;

/**
 * 熔断器状态枚举
 */
public enum CircuitBreakerState {
    /**
     * 关闭状态：正常处理请求
     */
    CLOSED,
    
    /**
     * 开启状态：拒绝所有请求，直接返回失败
     */
    OPEN,
    
    /**
     * 半开状态：允许少量探测请求通过，用于检测服务是否恢复
     */
    HALF_OPEN
}
