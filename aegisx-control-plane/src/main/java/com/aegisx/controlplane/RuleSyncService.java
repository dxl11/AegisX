package com.aegisx.controlplane;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 规则同步服务
 * 负责规则变更事件的同步（通过Netty推送到数据面）
 * 
 * 简化实现：使用观察者模式
 * 实际生产环境应该使用Netty进行高性能通信
 */
public class RuleSyncService {
    
    private static final Logger logger = LoggerFactory.getLogger(RuleSyncService.class);
    
    private static volatile RuleSyncService instance;
    
    /**
     * 规则更新监听器集合
     * Key: resource
     * Value: 监听器集合
     */
    private final ConcurrentHashMap<String, Set<RuleUpdateListener>> listeners = new ConcurrentHashMap<>();
    
    private RuleSyncService() {
    }
    
    public static RuleSyncService getInstance() {
        if (instance == null) {
            synchronized (RuleSyncService.class) {
                if (instance == null) {
                    instance = new RuleSyncService();
                }
            }
        }
        return instance;
    }
    
    /**
     * 通知规则更新
     */
    public void notifyRuleUpdate(String resource) {
        Set<RuleUpdateListener> resourceListeners = listeners.get(resource);
        if (resourceListeners != null && !resourceListeners.isEmpty()) {
            for (RuleUpdateListener listener : resourceListeners) {
                try {
                    listener.onRuleUpdate(resource);
                } catch (Exception e) {
                    logger.error("Failed to notify rule update: resource={}", resource, e);
                }
            }
        }
        
        // 也通知全局监听器（监听所有资源）
        Set<RuleUpdateListener> globalListeners = listeners.get("*");
        if (globalListeners != null && !globalListeners.isEmpty()) {
            for (RuleUpdateListener listener : globalListeners) {
                try {
                    listener.onRuleUpdate(resource);
                } catch (Exception e) {
                    logger.error("Failed to notify global rule update: resource={}", resource, e);
                }
            }
        }
        
        logger.info("Rule update notified: resource={}, listeners={}", 
                resource, listeners.size());
    }
    
    /**
     * 注册规则更新监听器
     */
    public void registerListener(String resource, RuleUpdateListener listener) {
        listeners.computeIfAbsent(resource, k -> new CopyOnWriteArraySet<>()).add(listener);
        logger.info("Rule update listener registered: resource={}", resource);
    }
    
    /**
     * 取消注册规则更新监听器
     */
    public void unregisterListener(String resource, RuleUpdateListener listener) {
        Set<RuleUpdateListener> resourceListeners = listeners.get(resource);
        if (resourceListeners != null) {
            resourceListeners.remove(listener);
            if (resourceListeners.isEmpty()) {
                listeners.remove(resource);
            }
        }
    }
    
    /**
     * 规则更新监听器接口
     */
    public interface RuleUpdateListener {
        void onRuleUpdate(String resource);
    }
}
