package com.aegisx.common;

import java.util.Objects;

/**
 * 熔断规则模型
 * 基于失败率、慢调用比例、响应时间（RT）进行熔断
 */
public class CircuitBreakerRule {
    
    /**
     * 规则ID（全局唯一）
     */
    private String ruleId;
    
    /**
     * 规则名称
     */
    private String ruleName;
    
    /**
     * 资源标识
     */
    private String resource;
    
    /**
     * 失败率阈值（0.0-1.0，如0.5表示50%）
     */
    private double failureRatioThreshold;
    
    /**
     * 慢调用比例阈值（0.0-1.0）
     */
    private double slowCallRatioThreshold;
    
    /**
     * 慢调用RT阈值（毫秒）
     */
    private long slowCallRtThreshold;
    
    /**
     * 最小请求数（达到此数量后才开始统计失败率）
     */
    private int minimumRequests;
    
    /**
     * 熔断开启后的恢复超时时间（毫秒）
     */
    private long recoveryTimeout;
    
    /**
     * 半开状态下的探测请求数
     */
    private int halfOpenRequests;
    
    /**
     * 半开状态下成功请求数阈值（达到此数量后关闭熔断）
     */
    private int halfOpenSuccessThreshold;
    
    /**
     * 统计窗口大小（请求数，用于滑动窗口统计）
     */
    private int slidingWindowSize;
    
    /**
     * 降级策略类型
     */
    private FallbackStrategy fallbackStrategy;
    
    /**
     * 降级方法名（用于fallback方法）
     */
    private String fallbackMethod;
    
    /**
     * 降级返回的默认值（JSON格式）
     */
    private String fallbackValue;
    
    /**
     * 是否启用
     */
    private boolean enabled;
    
    /**
     * 规则版本号
     */
    private long version;
    
    /**
     * 规则创建时间
     */
    private long createTime;
    
    /**
     * 规则更新时间
     */
    private long updateTime;
    
    public CircuitBreakerRule() {
        this.enabled = true;
        this.version = 1L;
        this.failureRatioThreshold = 0.5; // 默认50%
        this.slowCallRatioThreshold = 0.5;
        this.slowCallRtThreshold = 1000; // 默认1秒
        this.minimumRequests = 10;
        this.recoveryTimeout = 60000; // 默认60秒
        this.halfOpenRequests = 5;
        this.halfOpenSuccessThreshold = 3;
        this.slidingWindowSize = 100;
        this.fallbackStrategy = FallbackStrategy.FAST_FAIL;
        this.createTime = System.currentTimeMillis();
        this.updateTime = System.currentTimeMillis();
    }
    
    /**
     * 校验规则配置合法性
     */
    public void validate() {
        if (ruleId == null || ruleId.isEmpty()) {
            throw new IllegalArgumentException("Rule ID cannot be null or empty");
        }
        if (resource == null || resource.isEmpty()) {
            throw new IllegalArgumentException("Resource cannot be null or empty");
        }
        if (failureRatioThreshold < 0 || failureRatioThreshold > 1) {
            throw new IllegalArgumentException("Failure ratio threshold must be between 0 and 1");
        }
        if (slowCallRatioThreshold < 0 || slowCallRatioThreshold > 1) {
            throw new IllegalArgumentException("Slow call ratio threshold must be between 0 and 1");
        }
        if (slowCallRtThreshold <= 0) {
            throw new IllegalArgumentException("Slow call RT threshold must be greater than 0");
        }
        if (minimumRequests < 0) {
            throw new IllegalArgumentException("Minimum requests must be greater than or equal to 0");
        }
        if (recoveryTimeout <= 0) {
            throw new IllegalArgumentException("Recovery timeout must be greater than 0");
        }
        if (halfOpenRequests <= 0) {
            throw new IllegalArgumentException("Half-open requests must be greater than 0");
        }
        if (halfOpenSuccessThreshold <= 0 || halfOpenSuccessThreshold > halfOpenRequests) {
            throw new IllegalArgumentException("Half-open success threshold must be between 1 and half-open requests");
        }
        if (slidingWindowSize <= 0) {
            throw new IllegalArgumentException("Sliding window size must be greater than 0");
        }
    }
    
    // Getters and Setters
    
    public String getRuleId() {
        return ruleId;
    }
    
    public void setRuleId(String ruleId) {
        this.ruleId = ruleId;
    }
    
    public String getRuleName() {
        return ruleName;
    }
    
    public void setRuleName(String ruleName) {
        this.ruleName = ruleName;
    }
    
    public String getResource() {
        return resource;
    }
    
    public void setResource(String resource) {
        this.resource = resource;
    }
    
    public double getFailureRatioThreshold() {
        return failureRatioThreshold;
    }
    
    public void setFailureRatioThreshold(double failureRatioThreshold) {
        this.failureRatioThreshold = failureRatioThreshold;
    }
    
    public double getSlowCallRatioThreshold() {
        return slowCallRatioThreshold;
    }
    
    public void setSlowCallRatioThreshold(double slowCallRatioThreshold) {
        this.slowCallRatioThreshold = slowCallRatioThreshold;
    }
    
    public long getSlowCallRtThreshold() {
        return slowCallRtThreshold;
    }
    
    public void setSlowCallRtThreshold(long slowCallRtThreshold) {
        this.slowCallRtThreshold = slowCallRtThreshold;
    }
    
    public int getMinimumRequests() {
        return minimumRequests;
    }
    
    public void setMinimumRequests(int minimumRequests) {
        this.minimumRequests = minimumRequests;
    }
    
    public long getRecoveryTimeout() {
        return recoveryTimeout;
    }
    
    public void setRecoveryTimeout(long recoveryTimeout) {
        this.recoveryTimeout = recoveryTimeout;
    }
    
    public int getHalfOpenRequests() {
        return halfOpenRequests;
    }
    
    public void setHalfOpenRequests(int halfOpenRequests) {
        this.halfOpenRequests = halfOpenRequests;
    }
    
    public int getHalfOpenSuccessThreshold() {
        return halfOpenSuccessThreshold;
    }
    
    public void setHalfOpenSuccessThreshold(int halfOpenSuccessThreshold) {
        this.halfOpenSuccessThreshold = halfOpenSuccessThreshold;
    }
    
    public int getSlidingWindowSize() {
        return slidingWindowSize;
    }
    
    public void setSlidingWindowSize(int slidingWindowSize) {
        this.slidingWindowSize = slidingWindowSize;
    }
    
    public FallbackStrategy getFallbackStrategy() {
        return fallbackStrategy;
    }
    
    public void setFallbackStrategy(FallbackStrategy fallbackStrategy) {
        this.fallbackStrategy = fallbackStrategy;
    }
    
    public String getFallbackMethod() {
        return fallbackMethod;
    }
    
    public void setFallbackMethod(String fallbackMethod) {
        this.fallbackMethod = fallbackMethod;
    }
    
    public String getFallbackValue() {
        return fallbackValue;
    }
    
    public void setFallbackValue(String fallbackValue) {
        this.fallbackValue = fallbackValue;
    }
    
    public boolean isEnabled() {
        return enabled;
    }
    
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
    
    public long getVersion() {
        return version;
    }
    
    public void setVersion(long version) {
        this.version = version;
    }
    
    public long getCreateTime() {
        return createTime;
    }
    
    public void setCreateTime(long createTime) {
        this.createTime = createTime;
    }
    
    public long getUpdateTime() {
        return updateTime;
    }
    
    public void setUpdateTime(long updateTime) {
        this.updateTime = updateTime;
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CircuitBreakerRule that = (CircuitBreakerRule) o;
        return Objects.equals(ruleId, that.ruleId);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(ruleId);
    }
    
    @Override
    public String toString() {
        return "CircuitBreakerRule{" +
                "ruleId='" + ruleId + '\'' +
                ", resource='" + resource + '\'' +
                ", failureRatioThreshold=" + failureRatioThreshold +
                ", slowCallRtThreshold=" + slowCallRtThreshold +
                ", enabled=" + enabled +
                ", version=" + version +
                '}';
    }
}
