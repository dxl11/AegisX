package com.aegisx.common;

/**
 * 规则优先级枚举
 * 优先级越高，越先匹配
 * 用于解决规则冲突：精确匹配 > 通配符匹配
 */
public enum RulePriority {
    /**
     * 最低优先级（默认规则）
     */
    LOWEST(0),
    
    /**
     * 低优先级
     */
    LOW(100),
    
    /**
     * 中等优先级
     */
    MEDIUM(200),
    
    /**
     * 高优先级（精确匹配）
     */
    HIGH(300),
    
    /**
     * 最高优先级（精确匹配，如特定用户+特定接口）
     */
    HIGHEST(400);
    
    private final int value;
    
    RulePriority(int value) {
        this.value = value;
    }
    
    public int getValue() {
        return value;
    }
    
    public static RulePriority fromValue(int value) {
        for (RulePriority priority : values()) {
            if (priority.value == value) {
                return priority;
            }
        }
        return LOWEST;
    }
}
