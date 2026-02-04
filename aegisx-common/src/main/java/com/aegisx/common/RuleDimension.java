package com.aegisx.common;

/**
 * 限流维度枚举
 * 支持多维度限流：服务级、接口级、方法级、用户/IP/租户级
 */
public enum RuleDimension {
    /**
     * 服务级限流
     */
    SERVICE,
    
    /**
     * 接口级限流（HTTP路径、RPC方法）
     */
    INTERFACE,
    
    /**
     * 方法级限流（Java方法）
     */
    METHOD,
    
    /**
     * 用户级限流（用户ID）
     */
    USER,
    
    /**
     * IP级限流
     */
    IP,
    
    /**
     * 租户级限流（多租户场景）
     */
    TENANT,
    
    /**
     * 组合维度（如：用户+接口）
     */
    COMPOSITE
}
