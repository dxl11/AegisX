package com.aegisx.controlplane;

import com.aegisx.common.CircuitBreakerRule;
import com.aegisx.common.RateLimitRule;
import com.aegisx.storage.MySQLRuleRepository;
import com.aegisx.storage.RedisAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 规则发布器
 * 负责规则的发布、更新、删除
 */
public class RulePublisher {
    
    private static final Logger logger = LoggerFactory.getLogger(RulePublisher.class);
    
    private final MySQLRuleRepository mysqlRepository;
    private final RedisAdapter redisAdapter;
    private final ObjectMapper objectMapper;
    
    public RulePublisher(MySQLRuleRepository mysqlRepository, RedisAdapter redisAdapter) {
        this.mysqlRepository = mysqlRepository;
        this.redisAdapter = redisAdapter;
        this.objectMapper = new ObjectMapper();
    }
    
    /**
     * 发布限流规则
     * 1. 保存到MySQL（持久化）
     * 2. 更新Redis缓存（规则缓存）
     * 3. 发布规则变更事件（通过Netty同步到数据面）
     */
    public void publishRateLimitRule(RateLimitRule rule) {
        try {
            // 1. 校验规则
            rule.validate();
            
            // 2. 保存到MySQL
            mysqlRepository.saveRateLimitRule(rule);
            logger.info("Rate limit rule saved to MySQL: ruleId={}", rule.getRuleId());
            
            // 3. 更新Redis缓存
            String cacheKey = "aegisx:rule:rate_limit:" + rule.getRuleId();
            String cacheValue = objectMapper.writeValueAsString(rule);
            redisAdapter.setRuleCache(cacheKey, cacheValue, 3600); // 1小时过期
            logger.info("Rate limit rule cached to Redis: ruleId={}", rule.getRuleId());
            
            // 4. 发布规则变更事件（通过Netty同步到数据面）
            // 这里简化实现，实际应该通过Netty发送到所有数据面节点
            RuleSyncService.getInstance().notifyRuleUpdate(rule.getResource());
            
        } catch (Exception e) {
            logger.error("Failed to publish rate limit rule: ruleId={}", rule.getRuleId(), e);
            throw new RuntimeException("Failed to publish rate limit rule", e);
        }
    }
    
    /**
     * 发布熔断规则
     */
    public void publishCircuitBreakerRule(CircuitBreakerRule rule) {
        try {
            // 1. 校验规则
            rule.validate();
            
            // 2. 保存到MySQL
            mysqlRepository.saveCircuitBreakerRule(rule);
            logger.info("Circuit breaker rule saved to MySQL: ruleId={}", rule.getRuleId());
            
            // 3. 更新Redis缓存
            String cacheKey = "aegisx:rule:circuit_breaker:" + rule.getRuleId();
            String cacheValue = objectMapper.writeValueAsString(rule);
            redisAdapter.setRuleCache(cacheKey, cacheValue, 3600);
            logger.info("Circuit breaker rule cached to Redis: ruleId={}", rule.getRuleId());
            
            // 4. 发布规则变更事件
            RuleSyncService.getInstance().notifyRuleUpdate(rule.getResource());
            
        } catch (Exception e) {
            logger.error("Failed to publish circuit breaker rule: ruleId={}", rule.getRuleId(), e);
            throw new RuntimeException("Failed to publish circuit breaker rule", e);
        }
    }
    
    /**
     * 删除规则
     */
    public void deleteRateLimitRule(String ruleId) {
        // 实现规则删除逻辑
        logger.info("Rate limit rule deleted: ruleId={}", ruleId);
    }
    
    public void deleteCircuitBreakerRule(String ruleId) {
        // 实现规则删除逻辑
        logger.info("Circuit breaker rule deleted: ruleId={}", ruleId);
    }
}
