# AegisX - 企业级高并发限流与熔断平台

## 项目简介

AegisX 是一个独立部署、可作为基础设施的流量治理平台，支持微服务、网关、RPC、HTTP 等多种调用场景。

**核心特性：**
- 高性能：单节点可支撑百万级 QPS
- 多算法：支持固定窗口、滑动窗口、漏桶、令牌桶四种限流算法
- 分布式：支持单机限流和集群分布式限流
- 熔断降级：基于失败率、慢调用比例、RT的智能熔断
- 动态规则：支持规则热更新（毫秒级生效）
- 低侵入：基于AOP注解，对业务代码近乎无感
- 可观测：集成Prometheus指标，支持Grafana可视化

## 项目结构

```
D:\AegisX\
├── aegisx-core/              # 核心引擎（限流算法、熔断状态机）
├── aegisx-common/            # 公共组件（规则模型、工具类）
├── aegisx-control-plane/     # 控制面（规则发布、同步，Netty服务）
├── aegisx-data-plane/        # 数据面（高性能执行引擎）
├── aegisx-sdk/               # SDK（AOP注解、Spring集成）
├── aegisx-storage/           # 存储层（Redis、MySQL适配器）
├── aegisx-observability/    # 可观测性（Prometheus指标、日志）
└── aegisx-examples/          # 示例项目
```

## 快速开始

### 1. 环境要求

- JDK 17+
- Maven 3.6+
- Redis 6.0+
- MySQL 8.0+

### 2. 编译项目

```bash
cd D:\AegisX
mvn clean install -DskipTests
```

### 3. 配置数据库

创建MySQL数据库：

```sql
CREATE DATABASE aegisx CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

数据库表会在首次启动时自动创建。

### 4. 配置Redis

确保Redis服务运行在 `localhost:6379`，或修改 `application.yml` 中的配置。

### 5. 运行示例

```bash
cd aegisx-examples
mvn spring-boot:run
```

### 6. 测试接口

```bash
# 获取用户信息（限流：QPS=10）
curl http://localhost:8080/api/users/1

# 创建用户（限流+熔断）
curl -X POST "http://localhost:8080/api/users?name=test&email=test@example.com"

# 批量查询（分布式限流）
curl "http://localhost:8080/api/users/batch?page=1&size=10"
```

## 使用指南

### 限流注解

```java
@RateLimit(
    resource = "user.getUserInfo",
    qps = 100,
    algorithm = LimitAlgorithm.TOKEN_BUCKET,
    distributed = false
)
public UserInfo getUserInfo(Long userId) {
    // 业务逻辑
}
```

### 熔断注解

```java
@CircuitBreaker(
    resource = "user.createUser",
    failureRatioThreshold = 0.5,
    slowCallRtThreshold = 1000,
    recoveryTimeout = 60000
)
@Fallback(fallbackMethod = "createUserFallback")
public User createUser(String name) {
    // 业务逻辑
}
```

## 架构设计

### 双层限流架构

1. **本地限流层**（第一层）
   - 使用Caffeine本地缓存存储限流器实例
   - 本地QPS = 分布式QPS / 节点数 * 0.9（预热）
   - 本地通过率 ≈ 90%，减少Redis压力

2. **Redis限流层**（第二层）
   - 使用Lua脚本保证原子性
   - 超时控制：50ms，超时则放行
   - Redis不可用时降级为仅本地限流

### 熔断状态机

- **CLOSED**：正常处理请求
- **OPEN**：拒绝所有请求，直接返回失败
- **HALF_OPEN**：允许少量探测请求通过，检测服务是否恢复

## 性能指标

- **单节点QPS**：百万级
- **限流判断延迟**：纳秒级（本地限流）
- **规则更新延迟**：毫秒级
- **Redis超时阈值**：50ms

## 监控指标

Prometheus指标：
- `aegisx_rate_limit_total`：限流总数（通过/拒绝）
- `aegisx_rate_limit_qps`：当前QPS
- `aegisx_circuit_breaker_state`：熔断状态
- `aegisx_circuit_breaker_failure_rate`：失败率
- `aegisx_request_rt`：响应时间分位数

访问 `http://localhost:8080/actuator/prometheus` 查看指标。

## 技术栈

- **Java 17+**：Records、Pattern Matching
- **Netty**：控制面高性能通信
- **Redis**：分布式限流计数（Lua脚本）
- **MySQL**：规则持久化
- **Caffeine**：本地缓存（W-TinyLFU算法）
- **Disruptor**：规则更新事件总线（无锁队列）
- **Micrometer**：Prometheus指标采集
- **Spring Boot**：SDK集成

## 并发安全保证

1. **原子操作**：使用`AtomicLong`、`LongAdder`、CAS
2. **可见性**：使用`volatile`修饰状态变量
3. **线程安全集合**：`ConcurrentHashMap`、`CopyOnWriteArrayList`
4. **无锁设计**：Disruptor事件总线、CAS更新

## 未来演进方向

- 多活数据中心
- AI自适应限流（预测流量）
- OpenAPI / 插件化策略
- 服务网格 / eBPF方向

## 许可证

MIT License

## 贡献

欢迎提交Issue和Pull Request！
