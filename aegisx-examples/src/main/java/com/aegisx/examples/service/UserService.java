package com.aegisx.examples.service;

import com.aegisx.sdk.annotation.CircuitBreaker;
import com.aegisx.sdk.annotation.Fallback;
import com.aegisx.sdk.annotation.RateLimit;
import com.aegisx.sdk.exception.RateLimitException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 用户服务示例
 * 演示限流和熔断的使用
 */
@Service
public class UserService {
    
    private static final Logger logger = LoggerFactory.getLogger(UserService.class);
    
    /**
     * 获取用户信息（带限流）
     * QPS限制：10，使用令牌桶算法
     */
    @RateLimit(
            resource = "user.getUserInfo",
            qps = 10,
            algorithm = com.aegisx.common.LimitAlgorithm.TOKEN_BUCKET,
            errorMessage = "Too many requests, please try again later"
    )
    public Map<String, Object> getUserInfo(Long userId) {
        logger.info("Getting user info: userId={}", userId);
        
        // 模拟业务逻辑
        Map<String, Object> user = new HashMap<>();
        user.put("id", userId);
        user.put("name", "User " + userId);
        user.put("email", "user" + userId + "@example.com");
        
        return user;
    }
    
    /**
     * 创建用户（带限流和熔断）
     * QPS限制：5，熔断：失败率50%，慢调用1秒
     */
    @RateLimit(
            resource = "user.createUser",
            qps = 5,
            algorithm = com.aegisx.common.LimitAlgorithm.SLIDING_WINDOW
    )
    @CircuitBreaker(
            resource = "user.createUser",
            failureRatioThreshold = 0.5,
            slowCallRtThreshold = 1000,
            recoveryTimeout = 30000
    )
    @Fallback(fallbackMethod = "createUserFallback")
    public Map<String, Object> createUser(String name, String email) {
        logger.info("Creating user: name={}, email={}", name, email);
        
        // 模拟可能失败的业务逻辑
        if (ThreadLocalRandom.current().nextDouble() < 0.3) {
            throw new RuntimeException("Failed to create user");
        }
        
        // 模拟慢调用
        if (ThreadLocalRandom.current().nextDouble() < 0.2) {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        
        Map<String, Object> user = new HashMap<>();
        user.put("id", System.currentTimeMillis());
        user.put("name", name);
        user.put("email", email);
        user.put("status", "active");
        
        return user;
    }
    
    /**
     * 创建用户降级方法
     */
    public Map<String, Object> createUserFallback(String name, String email) {
        logger.warn("Fallback: createUser failed, returning default user");
        Map<String, Object> user = new HashMap<>();
        user.put("id", -1L);
        user.put("name", name);
        user.put("email", email);
        user.put("status", "pending");
        user.put("message", "User creation is temporarily unavailable");
        return user;
    }
    
    /**
     * 批量查询用户（高并发场景，分布式限流）
     */
    @RateLimit(
            resource = "user.batchQuery",
            qps = 100,
            algorithm = com.aegisx.common.LimitAlgorithm.TOKEN_BUCKET,
            distributed = true // 分布式限流
    )
    public Map<String, Object> batchQueryUsers(int page, int size) {
        logger.info("Batch querying users: page={}, size={}", page, size);
        
        Map<String, Object> result = new HashMap<>();
        result.put("page", page);
        result.put("size", size);
        result.put("total", 1000);
        result.put("data", new java.util.ArrayList<>());
        
        return result;
    }
}
