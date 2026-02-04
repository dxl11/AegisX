package com.aegisx.storage;

import com.aegisx.common.CircuitBreakerRule;
import com.aegisx.common.RateLimitRule;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * MySQL规则仓库
 * 用于规则持久化和版本管理
 */
public class MySQLRuleRepository {
    
    private static final Logger logger = LoggerFactory.getLogger(MySQLRuleRepository.class);
    
    private HikariDataSource dataSource;
    
    public MySQLRuleRepository(String jdbcUrl, String username, String password) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(10);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(3000);
        config.setIdleTimeout(600000);
        config.setMaxLifetime(1800000);
        
        this.dataSource = new HikariDataSource(config);
        initTables();
    }
    
    /**
     * 初始化数据库表
     */
    private void initTables() {
        String createRateLimitRuleTable = 
                "CREATE TABLE IF NOT EXISTS rate_limit_rule (" +
                "rule_id VARCHAR(64) PRIMARY KEY," +
                "rule_name VARCHAR(128) NOT NULL," +
                "resource VARCHAR(256) NOT NULL," +
                "dimension VARCHAR(32) NOT NULL," +
                "dimension_value VARCHAR(128)," +
                "algorithm VARCHAR(32) NOT NULL," +
                "qps BIGINT DEFAULT 0," +
                "tps BIGINT DEFAULT 0," +
                "concurrency INT DEFAULT 0," +
                "time_window INT DEFAULT 0," +
                "token_bucket_capacity BIGINT DEFAULT 0," +
                "token_bucket_refill_rate DOUBLE DEFAULT 0," +
                "leaky_bucket_capacity BIGINT DEFAULT 0," +
                "leaky_bucket_leak_rate DOUBLE DEFAULT 0," +
                "priority VARCHAR(16) DEFAULT 'MEDIUM'," +
                "enabled BOOLEAN DEFAULT TRUE," +
                "version BIGINT DEFAULT 1," +
                "distributed BOOLEAN DEFAULT FALSE," +
                "error_message VARCHAR(512)," +
                "match_pattern VARCHAR(256)," +
                "exact_match BOOLEAN DEFAULT TRUE," +
                "create_time BIGINT NOT NULL," +
                "update_time BIGINT NOT NULL" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
        
        String createCircuitBreakerRuleTable = 
                "CREATE TABLE IF NOT EXISTS circuit_breaker_rule (" +
                "rule_id VARCHAR(64) PRIMARY KEY," +
                "rule_name VARCHAR(128) NOT NULL," +
                "resource VARCHAR(256) NOT NULL," +
                "failure_ratio_threshold DOUBLE DEFAULT 0.5," +
                "slow_call_ratio_threshold DOUBLE DEFAULT 0.5," +
                "slow_call_rt_threshold BIGINT DEFAULT 1000," +
                "minimum_requests INT DEFAULT 10," +
                "recovery_timeout BIGINT DEFAULT 60000," +
                "half_open_requests INT DEFAULT 5," +
                "half_open_success_threshold INT DEFAULT 3," +
                "sliding_window_size INT DEFAULT 100," +
                "fallback_strategy VARCHAR(32) DEFAULT 'FAST_FAIL'," +
                "fallback_method VARCHAR(128)," +
                "fallback_value TEXT," +
                "enabled BOOLEAN DEFAULT TRUE," +
                "version BIGINT DEFAULT 1," +
                "create_time BIGINT NOT NULL," +
                "update_time BIGINT NOT NULL" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
        
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(createRateLimitRuleTable);
            stmt.execute(createCircuitBreakerRuleTable);
            logger.info("Database tables initialized");
        } catch (SQLException e) {
            logger.error("Failed to initialize database tables", e);
            throw new RuntimeException("Database initialization failed", e);
        }
    }
    
    /**
     * 保存限流规则
     */
    public void saveRateLimitRule(RateLimitRule rule) {
        String sql = "INSERT INTO rate_limit_rule (" +
                "rule_id, rule_name, resource, dimension, dimension_value, algorithm, " +
                "qps, tps, concurrency, time_window, token_bucket_capacity, token_bucket_refill_rate, " +
                "leaky_bucket_capacity, leaky_bucket_leak_rate, priority, enabled, version, " +
                "distributed, error_message, match_pattern, exact_match, create_time, update_time" +
                ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE " +
                "rule_name=VALUES(rule_name), resource=VALUES(resource), dimension=VALUES(dimension), " +
                "dimension_value=VALUES(dimension_value), algorithm=VALUES(algorithm), " +
                "qps=VALUES(qps), tps=VALUES(tps), concurrency=VALUES(concurrency), " +
                "time_window=VALUES(time_window), token_bucket_capacity=VALUES(token_bucket_capacity), " +
                "token_bucket_refill_rate=VALUES(token_bucket_refill_rate), " +
                "leaky_bucket_capacity=VALUES(leaky_bucket_capacity), " +
                "leaky_bucket_leak_rate=VALUES(leaky_bucket_leak_rate), priority=VALUES(priority), " +
                "enabled=VALUES(enabled), version=version+1, distributed=VALUES(distributed), " +
                "error_message=VALUES(error_message), match_pattern=VALUES(match_pattern), " +
                "exact_match=VALUES(exact_match), update_time=VALUES(update_time)";
        
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            int idx = 1;
            pstmt.setString(idx++, rule.getRuleId());
            pstmt.setString(idx++, rule.getRuleName());
            pstmt.setString(idx++, rule.getResource());
            pstmt.setString(idx++, rule.getDimension().name());
            pstmt.setString(idx++, rule.getDimensionValue());
            pstmt.setString(idx++, rule.getAlgorithm().name());
            pstmt.setLong(idx++, rule.getQps());
            pstmt.setLong(idx++, rule.getTps());
            pstmt.setInt(idx++, rule.getConcurrency());
            pstmt.setInt(idx++, rule.getTimeWindow());
            pstmt.setLong(idx++, rule.getTokenBucketCapacity());
            pstmt.setDouble(idx++, rule.getTokenBucketRefillRate());
            pstmt.setLong(idx++, rule.getLeakyBucketCapacity());
            pstmt.setDouble(idx++, rule.getLeakyBucketLeakRate());
            pstmt.setString(idx++, rule.getPriority().name());
            pstmt.setBoolean(idx++, rule.isEnabled());
            pstmt.setLong(idx++, rule.getVersion());
            pstmt.setBoolean(idx++, rule.isDistributed());
            pstmt.setString(idx++, rule.getErrorMessage());
            pstmt.setString(idx++, rule.getMatchPattern());
            pstmt.setBoolean(idx++, rule.isExactMatch());
            long now = System.currentTimeMillis();
            pstmt.setLong(idx++, rule.getCreateTime() > 0 ? rule.getCreateTime() : now);
            pstmt.setLong(idx++, now);
            
            pstmt.executeUpdate();
            logger.info("Rate limit rule saved: ruleId={}", rule.getRuleId());
        } catch (SQLException e) {
            logger.error("Failed to save rate limit rule: ruleId={}", rule.getRuleId(), e);
            throw new RuntimeException("Failed to save rate limit rule", e);
        }
    }
    
    /**
     * 查询所有启用的限流规则
     */
    public List<RateLimitRule> findAllEnabledRateLimitRules() {
        String sql = "SELECT * FROM rate_limit_rule WHERE enabled = TRUE ORDER BY priority DESC, version DESC";
        List<RateLimitRule> rules = new ArrayList<>();
        
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            
            while (rs.next()) {
                RateLimitRule rule = mapRateLimitRule(rs);
                rules.add(rule);
            }
        } catch (SQLException e) {
            logger.error("Failed to query rate limit rules", e);
            throw new RuntimeException("Failed to query rate limit rules", e);
        }
        
        return rules;
    }
    
    /**
     * 根据资源查询限流规则
     */
    public List<RateLimitRule> findRateLimitRulesByResource(String resource) {
        String sql = "SELECT * FROM rate_limit_rule WHERE resource = ? AND enabled = TRUE ORDER BY priority DESC";
        List<RateLimitRule> rules = new ArrayList<>();
        
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, resource);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    RateLimitRule rule = mapRateLimitRule(rs);
                    rules.add(rule);
                }
            }
        } catch (SQLException e) {
            logger.error("Failed to query rate limit rules by resource: resource={}", resource, e);
            throw new RuntimeException("Failed to query rate limit rules", e);
        }
        
        return rules;
    }
    
    /**
     * 保存熔断规则
     */
    public void saveCircuitBreakerRule(CircuitBreakerRule rule) {
        String sql = "INSERT INTO circuit_breaker_rule (" +
                "rule_id, rule_name, resource, failure_ratio_threshold, slow_call_ratio_threshold, " +
                "slow_call_rt_threshold, minimum_requests, recovery_timeout, half_open_requests, " +
                "half_open_success_threshold, sliding_window_size, fallback_strategy, " +
                "fallback_method, fallback_value, enabled, version, create_time, update_time" +
                ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE " +
                "rule_name=VALUES(rule_name), resource=VALUES(resource), " +
                "failure_ratio_threshold=VALUES(failure_ratio_threshold), " +
                "slow_call_ratio_threshold=VALUES(slow_call_ratio_threshold), " +
                "slow_call_rt_threshold=VALUES(slow_call_rt_threshold), " +
                "minimum_requests=VALUES(minimum_requests), recovery_timeout=VALUES(recovery_timeout), " +
                "half_open_requests=VALUES(half_open_requests), " +
                "half_open_success_threshold=VALUES(half_open_success_threshold), " +
                "sliding_window_size=VALUES(sliding_window_size), " +
                "fallback_strategy=VALUES(fallback_strategy), fallback_method=VALUES(fallback_method), " +
                "fallback_value=VALUES(fallback_value), enabled=VALUES(enabled), version=version+1, " +
                "update_time=VALUES(update_time)";
        
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            int idx = 1;
            pstmt.setString(idx++, rule.getRuleId());
            pstmt.setString(idx++, rule.getRuleName());
            pstmt.setString(idx++, rule.getResource());
            pstmt.setDouble(idx++, rule.getFailureRatioThreshold());
            pstmt.setDouble(idx++, rule.getSlowCallRatioThreshold());
            pstmt.setLong(idx++, rule.getSlowCallRtThreshold());
            pstmt.setInt(idx++, rule.getMinimumRequests());
            pstmt.setLong(idx++, rule.getRecoveryTimeout());
            pstmt.setInt(idx++, rule.getHalfOpenRequests());
            pstmt.setInt(idx++, rule.getHalfOpenSuccessThreshold());
            pstmt.setInt(idx++, rule.getSlidingWindowSize());
            pstmt.setString(idx++, rule.getFallbackStrategy().name());
            pstmt.setString(idx++, rule.getFallbackMethod());
            pstmt.setString(idx++, rule.getFallbackValue());
            pstmt.setBoolean(idx++, rule.isEnabled());
            pstmt.setLong(idx++, rule.getVersion());
            long now = System.currentTimeMillis();
            pstmt.setLong(idx++, rule.getCreateTime() > 0 ? rule.getCreateTime() : now);
            pstmt.setLong(idx++, now);
            
            pstmt.executeUpdate();
            logger.info("Circuit breaker rule saved: ruleId={}", rule.getRuleId());
        } catch (SQLException e) {
            logger.error("Failed to save circuit breaker rule: ruleId={}", rule.getRuleId(), e);
            throw new RuntimeException("Failed to save circuit breaker rule", e);
        }
    }
    
    /**
     * 查询所有启用的熔断规则
     */
    public List<CircuitBreakerRule> findAllEnabledCircuitBreakerRules() {
        String sql = "SELECT * FROM circuit_breaker_rule WHERE enabled = TRUE ORDER BY version DESC";
        List<CircuitBreakerRule> rules = new ArrayList<>();
        
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            
            while (rs.next()) {
                CircuitBreakerRule rule = mapCircuitBreakerRule(rs);
                rules.add(rule);
            }
        } catch (SQLException e) {
            logger.error("Failed to query circuit breaker rules", e);
            throw new RuntimeException("Failed to query circuit breaker rules", e);
        }
        
        return rules;
    }
    
    private RateLimitRule mapRateLimitRule(ResultSet rs) throws SQLException {
        RateLimitRule rule = new RateLimitRule();
        rule.setRuleId(rs.getString("rule_id"));
        rule.setRuleName(rs.getString("rule_name"));
        rule.setResource(rs.getString("resource"));
        rule.setDimension(com.aegisx.common.RuleDimension.valueOf(rs.getString("dimension")));
        rule.setDimensionValue(rs.getString("dimension_value"));
        rule.setAlgorithm(com.aegisx.common.LimitAlgorithm.valueOf(rs.getString("algorithm")));
        rule.setQps(rs.getLong("qps"));
        rule.setTps(rs.getLong("tps"));
        rule.setConcurrency(rs.getInt("concurrency"));
        rule.setTimeWindow(rs.getInt("time_window"));
        rule.setTokenBucketCapacity(rs.getLong("token_bucket_capacity"));
        rule.setTokenBucketRefillRate(rs.getDouble("token_bucket_refill_rate"));
        rule.setLeakyBucketCapacity(rs.getLong("leaky_bucket_capacity"));
        rule.setLeakyBucketLeakRate(rs.getDouble("leaky_bucket_leak_rate"));
        rule.setPriority(com.aegisx.common.RulePriority.fromValue(
                com.aegisx.common.RulePriority.valueOf(rs.getString("priority")).getValue()));
        rule.setEnabled(rs.getBoolean("enabled"));
        rule.setVersion(rs.getLong("version"));
        rule.setDistributed(rs.getBoolean("distributed"));
        rule.setErrorMessage(rs.getString("error_message"));
        rule.setMatchPattern(rs.getString("match_pattern"));
        rule.setExactMatch(rs.getBoolean("exact_match"));
        rule.setCreateTime(rs.getLong("create_time"));
        rule.setUpdateTime(rs.getLong("update_time"));
        return rule;
    }
    
    private CircuitBreakerRule mapCircuitBreakerRule(ResultSet rs) throws SQLException {
        CircuitBreakerRule rule = new CircuitBreakerRule();
        rule.setRuleId(rs.getString("rule_id"));
        rule.setRuleName(rs.getString("rule_name"));
        rule.setResource(rs.getString("resource"));
        rule.setFailureRatioThreshold(rs.getDouble("failure_ratio_threshold"));
        rule.setSlowCallRatioThreshold(rs.getDouble("slow_call_ratio_threshold"));
        rule.setSlowCallRtThreshold(rs.getLong("slow_call_rt_threshold"));
        rule.setMinimumRequests(rs.getInt("minimum_requests"));
        rule.setRecoveryTimeout(rs.getLong("recovery_timeout"));
        rule.setHalfOpenRequests(rs.getInt("half_open_requests"));
        rule.setHalfOpenSuccessThreshold(rs.getInt("half_open_success_threshold"));
        rule.setSlidingWindowSize(rs.getInt("sliding_window_size"));
        rule.setFallbackStrategy(com.aegisx.common.FallbackStrategy.valueOf(rs.getString("fallback_strategy")));
        rule.setFallbackMethod(rs.getString("fallback_method"));
        rule.setFallbackValue(rs.getString("fallback_value"));
        rule.setEnabled(rs.getBoolean("enabled"));
        rule.setVersion(rs.getLong("version"));
        rule.setCreateTime(rs.getLong("create_time"));
        rule.setUpdateTime(rs.getLong("update_time"));
        return rule;
    }
    
    /**
     * 关闭数据源
     */
    public void shutdown() {
        if (dataSource != null) {
            dataSource.close();
        }
        logger.info("MySQL repository shutdown");
    }
}
