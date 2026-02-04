package com.aegisx.common;

/**
 * 降级策略枚举
 */
public enum FallbackStrategy {
    /**
     * 快速失败（抛出异常）
     */
    FAST_FAIL,
    
    /**
     * 返回默认值
     */
    RETURN_DEFAULT,
    
    /**
     * 调用降级方法
     */
    FALLBACK_METHOD,
    
    /**
     * 返回Mock数据
     */
    MOCK_DATA
}
