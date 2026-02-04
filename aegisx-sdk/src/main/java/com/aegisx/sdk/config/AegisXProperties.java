package com.aegisx.sdk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AegisX配置属性
 */
@ConfigurationProperties(prefix = "aegisx")
public class AegisXProperties {
    
    private boolean enabled = true;
    
    private Redis redis = new Redis();
    
    private MySQL mysql = new MySQL();
    
    public boolean isEnabled() {
        return enabled;
    }
    
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
    
    public Redis getRedis() {
        return redis;
    }
    
    public void setRedis(Redis redis) {
        this.redis = redis;
    }
    
    public MySQL getMysql() {
        return mysql;
    }
    
    public void setMysql(MySQL mysql) {
        this.mysql = mysql;
    }
    
    public static class Redis {
        private String url = "redis://localhost:6379";
        private int timeout = 50;
        
        public String getUrl() {
            return url;
        }
        
        public void setUrl(String url) {
            this.url = url;
        }
        
        public int getTimeout() {
            return timeout;
        }
        
        public void setTimeout(int timeout) {
            this.timeout = timeout;
        }
    }
    
    public static class MySQL {
        private String url = "jdbc:mysql://localhost:3306/aegisx";
        private String username = "root";
        private String password = "password";
        
        public String getUrl() {
            return url;
        }
        
        public void setUrl(String url) {
            this.url = url;
        }
        
        public String getUsername() {
            return username;
        }
        
        public void setUsername(String username) {
            this.username = username;
        }
        
        public String getPassword() {
            return password;
        }
        
        public void setPassword(String password) {
            this.password = password;
        }
    }
}
