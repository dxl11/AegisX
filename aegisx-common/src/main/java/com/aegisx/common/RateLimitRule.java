package com.aegisx.common;

import java.util.Objects;
import java.util.Set;

/**
 * 限流规则模型
 * 支持QPS/TPS/并发数限流，多维度、多算法
 */
public class RateLimitRule {
    
    /**
     * 规则ID（全局唯一）
     */
    private String ruleId;
    
    /**
     * 规则名称
     */
    private String ruleName;
    
    /**
     * 资源标识（服务名、接口路径、方法名等）
     */
    private String resource;
    
    /**
     * 限流维度
     */
    private RuleDimension dimension;
    
    /**
     * 维度值（如：用户ID、IP地址、租户ID等，为空表示不区分）
     */
    private String dimensionValue;
    
    /**
     * 限流算法
     */
    private LimitAlgorithm algorithm;
    
    /**
     * QPS限制（每秒请求数）
     */
    private long qps;
    
    /**
     * TPS限制（每秒事务数）
     */
    private long tps;
    
    /**
     * 并发数限制
     */
    private int concurrency;
    
    /**
     * 时间窗口（秒，用于固定窗口和滑动窗口）
     */
    private int timeWindow;
    
    /**
     * 令牌桶容量（用于令牌桶算法）
     */
    private long tokenBucketCapacity;
    
    /**
     * 令牌桶填充速率（每秒填充的令牌数）
     */
    private double tokenBucketRefillRate;
    
    /**
     * 漏桶容量（用于漏桶算法）
     */
    private long leakyBucketCapacity;
    
    /**
     * 漏桶流出速率（每秒流出的请求数）
     */
    private double leakyBucketLeakRate;
    
    /**
     * 规则优先级
     */
    private RulePriority priority;
    
    /**
     * 是否启用
     */
    private boolean enabled;
    
    /**
     * 规则版本号（用于灰度发布和回滚）
     */
    private long version;
    
    /**
     * 是否分布式限流（true：集群限流，false：单机限流）
     */
    private boolean distributed;
    
    /**
     * 限流拒绝时的错误消息
     */
    private String errorMessage;
    
    /**
     * 规则匹配条件（支持通配符，如：/api/user/*）
     */
    private String matchPattern;
    
    /**
     * 是否精确匹配（true：精确匹配，false：通配符匹配）
     */
    private boolean exactMatch;
    
    /**
     * 规则创建时间
     */
    private long createTime;
    
    /**
     * 规则更新时间
     */
    private long updateTime;
    
    public RateLimitRule() {
        this.enabled = true;
        this.distributed = false;
        this.priority = RulePriority.MEDIUM;
        this.version = 1L;
        this.exactMatch = true;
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
        if (dimension == null) {
            throw new IllegalArgumentException("Dimension cannot be null");
        }
        if (algorithm == null) {
            throw new IllegalArgumentException("Algorithm cannot be null");
        }
        
        // 根据算法类型校验参数
        switch (algorithm) {
            case FIXED_WINDOW:
            case SLIDING_WINDOW:
                if (qps <= 0 && tps <= 0 && concurrency <= 0) {
                    throw new IllegalArgumentException("QPS, TPS or concurrency must be greater than 0");
                }
                if (timeWindow <= 0) {
                    throw new IllegalArgumentException("Time window must be greater than 0");
                }
                break;
            case TOKEN_BUCKET:
                if (tokenBucketCapacity <= 0) {
                    throw new IllegalArgumentException("Token bucket capacity must be greater than 0");
                }
                if (tokenBucketRefillRate <= 0) {
                    throw new IllegalArgumentException("Token bucket refill rate must be greater than 0");
                }
                break;
            case LEAKY_BUCKET:
                if (leakyBucketCapacity <= 0) {
                    throw new IllegalArgumentException("Leaky bucket capacity must be greater than 0");
                }
                if (leakyBucketLeakRate <= 0) {
                    throw new IllegalArgumentException("Leaky bucket leak rate must be greater than 0");
                }
                break;
        }
    }
    
    /**
     * 判断规则是否匹配资源
     */
    public boolean matches(String resourceToMatch, RuleDimension dimensionToMatch, String dimensionValueToMatch) {
        if (!enabled) {
            return false;
        }
        
        // 维度不匹配
        if (dimension != dimensionToMatch) {
            return false;
        }
        
        // 维度值匹配（如果规则指定了维度值）
        if (dimensionValue != null && !dimensionValue.isEmpty()) {
            if (!dimensionValue.equals(dimensionValueToMatch)) {
                return false;
            }
        }
        
        // 资源匹配
        if (exactMatch) {
            return resource.equals(resourceToMatch);
        } else {
            // 简单的通配符匹配（* 表示任意字符）
            return matchesPattern(resource, resourceToMatch);
        }
    }
    
    private boolean matchesPattern(String pattern, String text) {
        if (pattern == null || text == null) {
            return false;
        }
        if (pattern.equals("*") || pattern.equals(text)) {
            return true;
        }
        // 简单的通配符匹配实现
        String regex = pattern.replace("*", ".*");
        return text.matches(regex);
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
    
    public RuleDimension getDimension() {
        return dimension;
    }
    
    public void setDimension(RuleDimension dimension) {
        this.dimension = dimension;
    }
    
    public String getDimensionValue() {
        return dimensionValue;
    }
    
    public void setDimensionValue(String dimensionValue) {
        this.dimensionValue = dimensionValue;
    }
    
    public LimitAlgorithm getAlgorithm() {
        return algorithm;
    }
    
    public void setAlgorithm(LimitAlgorithm algorithm) {
        this.algorithm = algorithm;
    }
    
    public long getQps() {
        return qps;
    }
    
    public void setQps(long qps) {
        this.qps = qps;
    }
    
    public long getTps() {
        return tps;
    }
    
    public void setTps(long tps) {
        this.tps = tps;
    }
    
    public int getConcurrency() {
        return concurrency;
    }
    
    public void setConcurrency(int concurrency) {
        this.concurrency = concurrency;
    }
    
    public int getTimeWindow() {
        return timeWindow;
    }
    
    public void setTimeWindow(int timeWindow) {
        this.timeWindow = timeWindow;
    }
    
    public long getTokenBucketCapacity() {
        return tokenBucketCapacity;
    }
    
    public void setTokenBucketCapacity(long tokenBucketCapacity) {
        this.tokenBucketCapacity = tokenBucketCapacity;
    }
    
    public double getTokenBucketRefillRate() {
        return tokenBucketRefillRate;
    }
    
    public void setTokenBucketRefillRate(double tokenBucketRefillRate) {
        this.tokenBucketRefillRate = tokenBucketRefillRate;
    }
    
    public long getLeakyBucketCapacity() {
        return leakyBucketCapacity;
    }
    
    public void setLeakyBucketCapacity(long leakyBucketCapacity) {
        this.leakyBucketCapacity = leakyBucketCapacity;
    }
    
    public double getLeakyBucketLeakRate() {
        return leakyBucketLeakRate;
    }
    
    public void setLeakyBucketLeakRate(double leakyBucketLeakRate) {
        this.leakyBucketLeakRate = leakyBucketLeakRate;
    }
    
    public RulePriority getPriority() {
        return priority;
    }
    
    public void setPriority(RulePriority priority) {
        this.priority = priority;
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
    
    public boolean isDistributed() {
        return distributed;
    }
    
    public void setDistributed(boolean distributed) {
        this.distributed = distributed;
    }
    
    public String getErrorMessage() {
        return errorMessage;
    }
    
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
    
    public String getMatchPattern() {
        return matchPattern;
    }
    
    public void setMatchPattern(String matchPattern) {
        this.matchPattern = matchPattern;
    }
    
    public boolean isExactMatch() {
        return exactMatch;
    }
    
    public void setExactMatch(boolean exactMatch) {
        this.exactMatch = exactMatch;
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
        RateLimitRule that = (RateLimitRule) o;
        return Objects.equals(ruleId, that.ruleId);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(ruleId);
    }
    
    @Override
    public String toString() {
        return "RateLimitRule{" +
                "ruleId='" + ruleId + '\'' +
                ", resource='" + resource + '\'' +
                ", dimension=" + dimension +
                ", algorithm=" + algorithm +
                ", qps=" + qps +
                ", priority=" + priority +
                ", enabled=" + enabled +
                ", version=" + version +
                ", distributed=" + distributed +
                '}';
    }
}
