package com.aegisx.core;

import com.aegisx.common.RuleDimension;

/**
 * 限流器接口
 * 所有限流算法实现此接口
 */
public interface RateLimiter {
    
    /**
     * 尝试获取许可（非阻塞）
     * 
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param permits 需要的许可数（通常为1）
     * @return true：获取成功，false：被限流
     */
    boolean tryAcquire(String resource, RuleDimension dimension, int permits);
    
    /**
     * 释放许可（用于并发数限流）
     * 
     * @param resource 资源标识
     * @param dimension 限流维度
     * @param permits 释放的许可数
     */
    void release(String resource, RuleDimension dimension, int permits);
    
    /**
     * 获取当前可用许可数（可选实现）
     * 
     * @param resource 资源标识
     * @param dimension 限流维度
     * @return 可用许可数，-1表示不支持此操作
     */
    default long getAvailablePermits(String resource, RuleDimension dimension) {
        return -1;
    }
}
