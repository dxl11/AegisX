package com.aegisx.sdk.config;

import com.aegisx.dataplane.DistributedRateLimiter;
import com.aegisx.dataplane.LocalRateLimiter;
import com.aegisx.dataplane.RateLimitExecutor;
import com.aegisx.sdk.aspect.RateLimitAspect;
import com.aegisx.storage.RedisAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AegisX自动配置类
 */
@Configuration
@EnableConfigurationProperties(AegisXProperties.class)
@ConditionalOnProperty(prefix = "aegisx", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AegisXAutoConfiguration {
    
    private static final Logger logger = LoggerFactory.getLogger(AegisXAutoConfiguration.class);
    
    @Bean
    public RedisAdapter redisAdapter(AegisXProperties properties) {
        String redisUrl = properties.getRedis().getUrl();
        int timeout = properties.getRedis().getTimeout();
        RedisAdapter adapter = new RedisAdapter(redisUrl, timeout);
        adapter.init();
        logger.info("RedisAdapter initialized: url={}", redisUrl);
        return adapter;
    }
    
    @Bean
    public LocalRateLimiter localRateLimiter() {
        return new LocalRateLimiter();
    }
    
    @Bean
    public DistributedRateLimiter distributedRateLimiter(RedisAdapter redisAdapter) {
        return new DistributedRateLimiter(redisAdapter);
    }
    
    @Bean
    public RateLimitExecutor rateLimitExecutor(LocalRateLimiter localRateLimiter,
                                                DistributedRateLimiter distributedRateLimiter) {
        // 简化实现：使用内存规则提供者
        RateLimitExecutor.RuleProvider ruleProvider = new RateLimitExecutor.RuleProvider() {
            @Override
            public java.util.List<com.aegisx.common.RateLimitRule> getRateLimitRules(String resource) {
                return java.util.Collections.emptyList();
            }
            
            @Override
            public com.aegisx.common.CircuitBreakerRule getCircuitBreakerRule(String resource) {
                return null;
            }
        };
        
        return new RateLimitExecutor(localRateLimiter, distributedRateLimiter, ruleProvider);
    }
    
    @Bean
    public RateLimitAspect rateLimitAspect() {
        return new RateLimitAspect();
    }
}
