package com.aegisx.common;

/**
 * 限流算法类型枚举
 */
public enum LimitAlgorithm {
    /**
     * 固定窗口限流
     */
    FIXED_WINDOW,
    
    /**
     * 滑动窗口限流
     */
    SLIDING_WINDOW,
    
    /**
     * 漏桶限流
     */
    LEAKY_BUCKET,
    
    /**
     * 令牌桶限流（推荐，支持突发流量）
     */
    TOKEN_BUCKET
}
