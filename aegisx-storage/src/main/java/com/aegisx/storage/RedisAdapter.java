package com.aegisx.storage;

import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import io.lettuce.core.support.ConnectionPoolSupport;
import org.apache.commons.pool2.impl.GenericObjectPool;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Redis适配器
 * 用于分布式限流计数和规则缓存
 * 
 * 特性：
 * - 使用Lettuce异步客户端
 * - 连接池管理
 * - Lua脚本保证原子性
 * - 超时控制（50ms）
 */
public class RedisAdapter {
    
    private static final Logger logger = LoggerFactory.getLogger(RedisAdapter.class);
    
    private static final String RATE_LIMIT_LUA_SCRIPT = 
            "local key = KEYS[1]\n" +
            "local limit = tonumber(ARGV[1])\n" +
            "local window = tonumber(ARGV[2])\n" +
            "local current = redis.call('INCR', key)\n" +
            "if current == 1 then\n" +
            "    redis.call('EXPIRE', key, window)\n" +
            "end\n" +
            "return current <= limit";
    
    private RedisClient redisClient;
    private GenericObjectPool<StatefulRedisConnection<String, String>> connectionPool;
    private final String redisUrl;
    private final int connectionTimeout;
    
    public RedisAdapter(String redisUrl, int connectionTimeout) {
        this.redisUrl = redisUrl;
        this.connectionTimeout = connectionTimeout;
    }
    
    /**
     * 初始化Redis连接池
     */
    public void init() {
        redisClient = RedisClient.create(redisUrl);
        
        GenericObjectPoolConfig<StatefulRedisConnection<String, String>> poolConfig = 
                new GenericObjectPoolConfig<>();
        poolConfig.setMaxTotal(Runtime.getRuntime().availableProcessors() * 2);
        poolConfig.setMaxIdle(10);
        poolConfig.setMinIdle(2);
        poolConfig.setTestOnBorrow(true);
        poolConfig.setTestOnReturn(true);
        
        connectionPool = ConnectionPoolSupport.createGenericObjectPool(
                () -> redisClient.connect(), poolConfig);
        
        logger.info("Redis connection pool initialized: url={}", redisUrl);
    }
    
    /**
     * 执行限流检查（Lua脚本保证原子性）
     * 
     * @param key Redis key
     * @param limit 限流阈值
     * @param window 时间窗口（秒）
     * @return true：未超限，false：超限
     */
    public boolean checkRateLimit(String key, long limit, int window) {
        StatefulRedisConnection<String, String> connection = null;
        try {
            connection = connectionPool.borrowObject();
            RedisCommands<String, String> commands = connection.sync();
            commands.setTimeout(java.time.Duration.ofMillis(connectionTimeout));
            
            Long result = commands.eval(
                    RATE_LIMIT_LUA_SCRIPT,
                    io.lettuce.core.ScriptOutputType.INTEGER,
                    new String[]{key},
                    String.valueOf(limit),
                    String.valueOf(window)
            );
            
            return result != null && result == 1;
        } catch (Exception e) {
            logger.error("Redis rate limit check failed: key={}, error={}", key, e.getMessage(), e);
            // Redis不可用时，返回true（宽松模式，避免影响主业务）
            return true;
        } finally {
            if (connection != null) {
                try {
                    connectionPool.returnObject(connection);
                } catch (Exception e) {
                    logger.error("Failed to return connection to pool", e);
                }
            }
        }
    }
    
    /**
     * 异步执行限流检查（不阻塞主链路）
     */
    public CompletableFuture<Boolean> checkRateLimitAsync(String key, long limit, int window) {
        return CompletableFuture.supplyAsync(() -> checkRateLimit(key, limit, window));
    }
    
    /**
     * 增加计数
     */
    public long increment(String key, int expireSeconds) {
        StatefulRedisConnection<String, String> connection = null;
        try {
            connection = connectionPool.borrowObject();
            RedisCommands<String, String> commands = connection.sync();
            commands.setTimeout(java.time.Duration.ofMillis(connectionTimeout));
            
            Long result = commands.incr(key);
            if (result != null && result == 1 && expireSeconds > 0) {
                commands.expire(key, expireSeconds);
            }
            return result != null ? result : 0;
        } catch (Exception e) {
            logger.error("Redis increment failed: key={}, error={}", key, e.getMessage(), e);
            return 0;
        } finally {
            if (connection != null) {
                try {
                    connectionPool.returnObject(connection);
                } catch (Exception e) {
                    logger.error("Failed to return connection to pool", e);
                }
            }
        }
    }
    
    /**
     * 获取计数
     */
    public long get(String key) {
        StatefulRedisConnection<String, String> connection = null;
        try {
            connection = connectionPool.borrowObject();
            RedisCommands<String, String> commands = connection.sync();
            commands.setTimeout(java.time.Duration.ofMillis(connectionTimeout));
            
            String value = commands.get(key);
            return value != null ? Long.parseLong(value) : 0;
        } catch (Exception e) {
            logger.error("Redis get failed: key={}, error={}", key, e.getMessage(), e);
            return 0;
        } finally {
            if (connection != null) {
                try {
                    connectionPool.returnObject(connection);
                } catch (Exception e) {
                    logger.error("Failed to return connection to pool", e);
                }
            }
        }
    }
    
    /**
     * 设置规则缓存
     */
    public void setRuleCache(String key, String value, int expireSeconds) {
        StatefulRedisConnection<String, String> connection = null;
        try {
            connection = connectionPool.borrowObject();
            RedisCommands<String, String> commands = connection.sync();
            commands.setTimeout(java.time.Duration.ofMillis(connectionTimeout));
            
            if (expireSeconds > 0) {
                commands.setex(key, expireSeconds, value);
            } else {
                commands.set(key, value);
            }
        } catch (Exception e) {
            logger.error("Redis set rule cache failed: key={}, error={}", key, e.getMessage(), e);
        } finally {
            if (connection != null) {
                try {
                    connectionPool.returnObject(connection);
                } catch (Exception e) {
                    logger.error("Failed to return connection to pool", e);
                }
            }
        }
    }
    
    /**
     * 获取规则缓存
     */
    public String getRuleCache(String key) {
        StatefulRedisConnection<String, String> connection = null;
        try {
            connection = connectionPool.borrowObject();
            RedisCommands<String, String> commands = connection.sync();
            commands.setTimeout(java.time.Duration.ofMillis(connectionTimeout));
            
            return commands.get(key);
        } catch (Exception e) {
            logger.error("Redis get rule cache failed: key={}, error={}", key, e.getMessage(), e);
            return null;
        } finally {
            if (connection != null) {
                try {
                    connectionPool.returnObject(connection);
                } catch (Exception e) {
                    logger.error("Failed to return connection to pool", e);
                }
            }
        }
    }
    
    /**
     * 关闭连接池
     */
    public void shutdown() {
        if (connectionPool != null) {
            connectionPool.close();
        }
        if (redisClient != null) {
            redisClient.shutdown();
        }
        logger.info("Redis adapter shutdown");
    }
}
