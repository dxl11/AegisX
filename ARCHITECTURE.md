# AegisX 架构设计文档

## 一、系统架构概览

AegisX采用**控制面与数据面分离**的架构设计，确保高性能和可扩展性。

```
┌─────────────────────────────────────────────────────────────┐
│                     控制面 (Control Plane)                   │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐      │
│  │ RulePublisher│  │ RuleSync     │  │ Netty Server │      │
│  │              │  │ Service      │  │              │      │
│  └──────────────┘  └──────────────┘  └──────────────┘      │
│           │                │                │                │
│           └────────────────┴────────────────┘                │
│                            │                                │
│                    ┌───────▼────────┐                       │
│                    │  MySQL/Redis   │                       │
│                    └────────────────┘                       │
└─────────────────────────────────────────────────────────────┘
                            │
                            │ 规则同步
                            │
┌─────────────────────────────────────────────────────────────┐
│                     数据面 (Data Plane)                       │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐      │
│  │ Local        │  │ Distributed  │  │ RateLimit   │      │
│  │ RateLimiter  │  │ RateLimiter  │  │ Executor    │      │
│  └──────────────┘  └──────────────┘  └──────────────┘      │
│           │                │                │                │
│           └────────────────┴────────────────┘                │
│                            │                                │
│                    ┌───────▼────────┐                       │
│                    │  Caffeine Cache│                       │
│                    └────────────────┘                       │
└─────────────────────────────────────────────────────────────┘
                            │
                            │ SDK调用
                            │
┌─────────────────────────────────────────────────────────────┐
│                      业务应用 (SDK)                          │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐      │
│  │ @RateLimit   │  │ @Circuit     │  │ @Fallback    │      │
│  │              │  │ Breaker      │  │              │      │
│  └──────────────┘  └──────────────┘  └──────────────┘      │
└─────────────────────────────────────────────────────────────┘
```

## 二、核心模块设计

### 2.1 限流引擎 (aegisx-core)

#### 2.1.1 令牌桶限流器 (TokenBucketLimiter)

**设计要点：**
- 使用`AtomicLong` + CAS实现无锁令牌生成
- 基于纳秒级时间戳避免时钟回拨问题
- 令牌生成算法：`tokens = min(capacity, tokens + (now - lastRefill) * refillRate)`

**并发安全：**
- CAS操作保证原子性
- `volatile`保证可见性
- 无锁设计，高并发性能优异

#### 2.1.2 滑动窗口限流器 (SlidingWindowLimiter)

**设计要点：**
- 将时间窗口分成10个段，分段计数
- 使用`LongAdder`提升并发性能
- O(1)时间复杂度计算窗口内总计数

#### 2.1.3 固定窗口限流器 (FixedWindowLimiter)

**设计要点：**
- 基于时间窗口的计数器
- 窗口重置使用`System.nanoTime()`避免时钟回拨
- 使用`AtomicLong` + CAS操作

#### 2.1.4 漏桶限流器 (LeakyBucketLimiter)

**设计要点：**
- 固定流出速率，平滑流量
- 基于时间戳计算流出量
- 使用`AtomicLong`记录桶容量

### 2.2 熔断状态机 (CircuitBreakerStateMachine)

**状态转换：**
```
CLOSED ──失败率超阈值──> OPEN
  ↑                        │
  │                        │ recoveryTimeout
  │                        ▼
  └──成功率达到阈值── HALF_OPEN
```

**实现要点：**
- 使用`AtomicReference<State>`保证状态原子性
- 滑动窗口统计失败率（最近N次请求）
- 使用`LongAdder`统计成功/失败/慢调用次数
- 状态变更事件发布到Disruptor（异步处理，不阻塞主链路）

### 2.3 数据面执行引擎 (aegisx-data-plane)

#### 2.3.1 双层限流架构

**第一层：本地限流**
- 使用Caffeine本地缓存存储限流器实例
- 本地QPS = 分布式QPS / 节点数 * 0.9（预热）
- 本地通过率 ≈ 90%，减少Redis压力

**第二层：Redis限流**
- 使用Lua脚本保证原子性
- Key设计：`aegisx:limit:{resource}:{dimension}:{window}`
- 超时控制：50ms，超时则放行
- Redis不可用时降级为仅本地限流（宽松模式）

#### 2.3.2 执行流程

```
请求 → 熔断检查 → 本地限流 → 分布式限流 → 执行业务 → 记录指标
```

### 2.4 存储层 (aegisx-storage)

#### 2.4.1 Redis适配器

**特性：**
- 使用Lettuce异步客户端
- 连接池管理（CPU核心数 * 2）
- Lua脚本保证原子性
- 超时控制（50ms）

**Lua脚本：**
```lua
local key = KEYS[1]
local limit = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
local current = redis.call('INCR', key)
if current == 1 then
    redis.call('EXPIRE', key, window)
end
return current <= limit
```

#### 2.4.2 MySQL规则仓库

**功能：**
- 规则持久化
- 版本管理（支持灰度发布和回滚）
- 自动建表

### 2.5 控制面 (aegisx-control-plane)

#### 2.5.1 规则发布流程

```
控制台更新规则 → MySQL持久化 → Redis缓存 → Netty同步 → 数据面更新
```

#### 2.5.2 规则热更新机制

1. 控制台更新规则 → MySQL持久化
2. 控制面Netty服务接收更新事件
3. 通过Disruptor异步发布规则变更事件
4. 数据面监听事件，更新本地缓存（Caffeine）
5. Redis规则缓存同步更新

**关键设计：**
- 规则版本号：每次更新递增，支持回滚
- 灰度发布：支持按节点/百分比灰度
- 规则校验：更新前校验，避免错误规则影响生产

### 2.6 SDK (aegisx-sdk)

#### 2.6.1 AOP切面实现

**执行流程：**
```
请求 → AOP拦截 → 限流检查 → 熔断检查 → 执行业务方法 → 记录指标
```

**异常处理：**
- `RateLimitException`：限流拒绝
- `CircuitBreakerOpenException`：熔断开启
- 异常不影响主业务逻辑（仅记录日志和指标）

#### 2.6.2 Spring Boot自动配置

- `@EnableAegisX`：启用AegisX
- 自动配置类：`AegisXAutoConfiguration`
- 配置属性：`aegisx.redis.host`, `aegisx.mysql.url`等

## 三、高性能优化设计

### 3.1 纳秒级判断优化

1. **本地优先策略**
   - 规则本地缓存（Caffeine，命中率>99%）
   - 限流器本地实例化（避免每次创建）
   - 使用`ThreadLocal`缓存限流器引用

2. **无锁设计**
   - `LongAdder`替代`AtomicLong`（高并发场景）
   - CAS操作替代锁（令牌桶、计数器）
   - `ConcurrentHashMap`分段锁（规则存储）

3. **内存布局优化**
   - 使用`@Contended`避免False Sharing
   - 对象池化（限流器实例复用）

### 3.2 Redis瓶颈规避

1. **本地预热**
   - 本地限流阈值 = 分布式阈值 / 节点数 * 0.9
   - 本地通过后再检查Redis

2. **批量操作**
   - 使用Pipeline批量获取规则
   - 异步更新Redis计数（不影响主链路）

3. **连接池优化**
   - Lettuce连接池大小：CPU核心数 * 2
   - 超时控制：50ms

## 四、可观测性设计

### 4.1 Prometheus指标

**核心指标：**
- `aegisx_rate_limit_total{resource, dimension, result}`：限流总数（通过/拒绝）
- `aegisx_rate_limit_qps{resource, dimension}`：当前QPS
- `aegisx_circuit_breaker_state{resource, state}`：熔断状态（0=CLOSED, 1=OPEN, 2=HALF_OPEN）
- `aegisx_circuit_breaker_failure_rate{resource}`：失败率
- `aegisx_request_rt{resource, percentile}`：响应时间分位数

### 4.2 日志设计

- 结构化日志（JSON格式）
- 关键事件：限流拒绝、熔断开启/关闭、规则更新
- TraceID关联：支持分布式追踪

## 五、并发安全保证

1. **原子操作**：使用`AtomicLong`、`LongAdder`、CAS
2. **可见性**：使用`volatile`修饰状态变量
3. **线程安全集合**：`ConcurrentHashMap`、`CopyOnWriteArrayList`
4. **无锁设计**：Disruptor事件总线、CAS更新
5. **内存屏障**：关键路径使用`Unsafe`保证顺序

## 六、性能指标

- **单节点QPS**：百万级
- **限流判断延迟**：纳秒级（本地限流）
- **规则更新延迟**：毫秒级
- **Redis超时阈值**：50ms
- **本地缓存命中率**：>99%

## 七、扩展性设计

### 7.1 多活数据中心

- 规则同步：通过Netty跨数据中心同步
- 分布式限流：Redis集群模式

### 7.2 AI自适应限流

- 预留接口：`AdaptiveRateLimiter`
- 可集成机器学习模型预测流量

### 7.3 插件化策略

- 策略接口：`RateLimitStrategy`
- 支持自定义限流算法

### 7.4 服务网格集成

- 预留Envoy/Istio集成接口
- 支持eBPF方向（未来）
