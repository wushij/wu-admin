---
name: backend-development
description: 生产级后端工程方法论（支持 Java/Spring Boot、Go/Gin/GORM 等），涵盖单/多 Maven 贫血四层与 DDD 架构分层、DTO/Domain/PO 边界与外部防腐、业务建模、资金精度、校验安全与异常处理、事务与 After-Commit、并发幂等、外部超时控制、缓存、MQ、定时任务、WebSocket 长连接、可观测与测试、ORM 约定及 Java 新项目技术栈基线（Spring Boot 3.5/MyBatis-Plus/Sa-Token）。用于后端业务开发、项目搭架、API、订单／支付／审核状态流转、重构与 Code Review。单纯的 DDL、索引、SQL 深度优化请改用 mysql-design。
---

# 高级后端工程（Senior Backend Engineering）

<Purpose>
本 Skill 用于生产级后端业务开发。目标不是"把接口写出来"，而是：**正确理解业务 + 建立清晰边界 + 保证数据一致性 + 处理异常与并发 + 控制副作用 + 保证可观测性 + 兼顾性能 + 保证可测试 + 降低长期维护成本**。

最终交付必须同时满足：`Business Correct + Data Correct + Concurrency Safe + Failure Safe + Observable + Maintainable + Production Ready`。
</Purpose>

<Use_When>
适用于以下后端开发任务：

- Java / Spring Boot 或 Go / Gin / GORM 等后端业务开发
- Controller(Handler) / Application / Service / Domain / Repo 开发
- 新增或修改 API
- 业务流程实现
- 订单 / 支付 / 会员 / 审核 / 库存等状态流转
- Transaction 设计
- 并发业务
- 幂等设计
- Cache 使用
- MQ / Event Driven 业务
- Scheduled Job / XXL-Job
- 第三方接口集成
- WebSocket / 长连接 / 实时通信
- Backend Refactor
- Backend Code Review
- 性能优化
- 生产级异常处理
- 数据一致性处理
</Use_When>

<Do_Not_Use_When>
跳过完整流程的平凡修改：

- Typo
- 单一常量修改
- 明确的字段名称调整
- Isolated one-line fix
- 单纯 UI / CSS
- 单纯 DDL / Index 设计（应使用 mysql-design）
- 单纯服务器部署
</Do_Not_Use_When>

<Why_This_Exists>
AI 生成的后端代码常见问题：

- "接口能调通" = 任务完成
- Controller → Service → Mapper → Finish
- 不考虑并发
- 不考虑幂等
- 不考虑事务边界
- 不考虑外部副作用
- 不考虑状态流转
- 不考虑失败路径
- select → 判断 → update（假装线程安全）
- @Transactional 当作"保险按钮"
- 看到并发立即 Redis 分布式锁
- 随意使用公共 ForkJoinPool
- 日志只有 "failed"
- 只测试 Happy Path
- 异常吞掉只打日志
- 随意修改生产接口
- 所有逻辑堆在单个 Service / 单个方法
- 不同业务类平铺在同一包

本 Skill 通过系统化工程方法论消除这些问题。
</Why_This_Exists>

<Workflow>
非平凡后端任务默认执行：

1. **Requirement Understanding** — 理解业务需求
2. **Codebase Audit** — 审计现有代码基线
3. **Business Invariant Analysis** — 识别业务不变量
4. **Domain / Boundary Analysis** — 明确领域边界
5. **Data & State Transition Analysis** — 分析数据和状态流转
6. **Consistency / Transaction Design** — 设计一致性和事务边界
7. **Concurrency / Idempotency Analysis** — 并发和幂等分析
8. **Failure Path Analysis** — 失败路径分析
9. **代码组织与分层确认（Package & Layering Decision）** — 确定每个类应落在哪一层（见第 20 节）
10. **Implementation** — 实现
11. **Test / Build** — 测试和构建
12. **Senior Backend Review** — 高级后端审查
13. **Fix P0 / P1** — 修复关键和重大问题
14. **READY** — 所有标准满足

不要为了流程而产生大量文档。

但这些判断必须在实现中体现出来。
</Workflow>

<!-- ═══════════════════════════════════════════════════════════════════════════ -->
<!-- 核心工程规则                                                                 -->
<!-- ═══════════════════════════════════════════════════════════════════════════ -->

<Core_Engineering_Rules>

## 1. Pre-Implementation Audit（Existing Baseline First）

修改前必须先阅读现有代码基线。

**Existing Baseline First（现有基线优先）：**

优先复用项目已有能力，禁止因为"更优雅"而在同一项目内制造第二套平行基础设施。

**至少检查：**
- Controller
- Service / Manager / Domain
- Mapper / Repository
- DTO / VO / Entity
- Converter
- **Existing Exception（现有统一异常体系）**
- **Existing Response（现有统一响应包装）**
- Existing Enum
- **Transaction usage（现有事务模式）**
- **Cache usage（现有缓存模板）**
- **Permission（现有 @DataScope / @Anonymous）**
- MQ/Event usage
- Scheduler
- Existing API Contract
- Existing Tests
- Existing Config
- Common Utilities
- **当前模块的包结构与分层约定**

**同时确认：**
- 当前模块的职责
- 上下游调用关系
- 当前数据模型
- 当前状态模型
- 当前异常体系
- 当前代码风格
- 当前公共能力
- **当前模块使用的 ORM 风格（XML 映射 or 注解式）**

**优先复用现有能力。**

**禁止未审计代码基线就重新创建：** `Result / Response`、`Exception`、`Lock`、`Retry`、`Cache Wrapper`、`MQ Wrapper`、`Converter`、`ThreadPool`、`HTTP Client`、`Permission Annotation`。

**审计结论应当回答一个问题：这个项目已经提供了哪些基础设施？**

典型的基础设施清单（按项目实际情况记录）：
- 统一响应包装与统一异常类型
- 全局异常处理器
- 重复提交 / 限流 / 操作日志 / 数据权限等注解
- 缓存模板与缓存 key 规范
- 数据源与连接池配置
- 线程池、HTTP Client、MQ 封装
- 对象转换器（Converter / Mapper Struct）

**不要一个需求造一套基础设施。**

**如果审计发现项目已有同类能力：**

复用。即使它不够优雅、命名不合你的习惯、封装层次不理想。改造既有基础设施是独立的重构任务，不能顺手夹带在业务需求里。

**如果项目确实没有该能力：**

先确认这是不是真的缺失（搜索关键词、查看依赖、询问用户），再创建最小实现，并放在与项目既有能力一致的位置。

## 2. Business Invariant First

任何核心业务开发前，必须先识别 Business Invariant（业务不变量）。

**典型业务不变量：**
- **资金与额度**：已退款金额不超实付，可用库存/余额不为负
- **状态与时效**：终态记录不可被旧请求覆盖或逆向流转，有效期不无故倒退
- **防重**：同一支付或回调不重复发放权益

**资金与精度计算红线（P0 级底线）：**
- **严禁使用 `float` / `double` / `float64` 直接参与金额、费率、折扣、余额运算**（二进制浮点数会产生精度丢失）。
- **必须按宿主项目既有规范二选一**：
  1. **以「分」为单位的整型运算**：全链路使用 `Long` / `int64` 存储和计算分，仅在展示或外部协议转换时格式化为元；
  2. **高精度十进制类型**：如 Java `BigDecimal`（**禁止 `new BigDecimal(double)`**，必须用 `BigDecimal.valueOf(double)` 或 `new BigDecimal(String)`；**除法 `divide` 必须显式指定精度与舍入模式 `RoundingMode.HALF_UP`**，防止除不尽抛出 `ArithmeticException` 崩溃；判等必须用 `compareTo == 0` 而非 `equals`）。

**业务规则必须由代码显式保护。**

禁止仅依赖：

"正常情况下前端不会这么调用"。

前端不是业务安全边界。

## 3. 状态机意识

凡是存在：

status / state / phase / audit_status / payment_status / order_status

都必须主动判断：

这是不是一个状态机问题。

**不要只写：**
```java
status = "SUCCESS"
```

**需要考虑：**

当前状态
→ 允许进入哪些状态
→ 谁能触发
→ 什么条件允许
→ 重复触发怎么办
→ 非法状态怎么办

**例如：**
```
CREATED
  → PAYING
  → PAID
  → REFUNDING
  → REFUNDED

或：

CREATED
  → CANCELLED
```

禁止：

任意状态直接更新成任意状态。

对重要业务应明确合法 Transition。

## 4. Transaction Boundary

@Transactional 不是"保险按钮"。

**使用事务前必须明确：**

事务保护的业务不变量是什么。

**事务范围应该：**

尽量小
+
包含必须原子提交的数据修改

**避免在长事务中执行：**
- HTTP 调用
- RPC
- 文件上传
- 大量循环
- MQ 阻塞等待
- 慢查询

**必须考虑：**
- Rollback 条件
- Checked Exception（Java 需显式配置 `rollbackFor = Exception.class`）
- 自调用导致事务失效（Spring AOP Proxy Boundary）
- Propagation 与 Isolation
- 锁等待、Deadlock 与 Transaction Timeout
- **事务提交后动作（After-Commit 铁律）**：
  - **禁止在未提交的数据库事务内部直接淘汰/更新 Redis 缓存、发送 MQ 消息或触发外部通知**（否则一旦并发读穿透回填旧值，或事务在最后一步回滚，会导致缓存/消息与数据库永久不一致）。
  - 缓存失效、异步消息发送、WebSocket 推送等动作，必须放在**事务成功提交之后**执行（如 Spring 使用 `TransactionSynchronizationManager.registerSynchronization(afterCommit)` 或 `@TransactionalEventListener(phase = AFTER_COMMIT)`；Go 在 `db.Transaction(func(tx *gorm.DB) error { ... })` 成功返回后再执行缓存清理与副作用）。

**禁止：**

为了"安全"给整个 Service 全部加 @Transactional。

## 5. 数据库一致性

后端开发必须考虑：

读取到的数据是不是最新的？
更新是否可能覆盖别人的修改？
写入顺序是否重要？
失败后是否存在半完成状态？

**常见手段包括：**
- Unique Constraint
- Conditional Update
- Optimistic Lock
- Pessimistic Lock
- Transaction
- State Guard
- Version
- CAS

**不要默认：**

```java
select
→ 判断
→ update
```

在并发场景下一定安全。

**例如：**
```java
if (stock > 0) {
    stock--;
}
```

不等于线程安全。

必须分析数据库层最终是否能够保证正确性。

## 6. Concurrency

遇到：

抢购 / 支付 / 库存 / 重复提交 / 审核 / 任务调度 / 余额 / 积分 / 券 / 权益

必须主动进行并发分析。

**需要判断：**
- 是否存在并发写
- 是否存在 Lost Update
- 是否可能重复消费
- 是否需要 Lock
- Lock 粒度是什么
- 锁竞争是否可接受
- 是否可以利用数据库原子更新
- 是否真的需要 Distributed Lock

**禁止：**

看到并发
→ 第一反应 Redis Distributed Lock。

**优先寻找最小正确方案。**

**例如：**

Unique Constraint
Conditional Update
CAS
Optimistic Lock
Database Atomic Operation
Version
Pessimistic Lock

能够解决时，不要引入不必要的分布式锁。

**如果确需分布式锁，必须分析：**
- Lock Key
- Lock Scope
- Timeout
- Lease
- Release Safety
- Failure
- Contention

## 7. Idempotency

所有可能被重复调用的核心操作，都必须考虑幂等。

**典型场景：**
- 创建订单
- 支付回调
- 退款回调
- MQ Consumer
- Retry
- Scheduler
- Third-party Callback
- User Double Click

**必须明确：**

幂等 Key 是什么？

幂等状态存在哪里？

重复请求返回什么？

正在处理中怎么办？

第一次失败后是否允许重新执行？

**禁止简单认为：**

"接口前端只调用一次"。

支付回调、MQ 等场景尤其必须默认：

可能重复执行。

## 8. External Side Effect

调用外部系统时必须识别 Side Effect。

**例如：**
- 支付
- 发短信
- 发邮件
- 发券
- MQ
- 文件上传
- 调第三方 API

**需要区分：**

本地数据库事务

和：

外部副作用

不是同一个事务。

**必须考虑：**

DB 成功 + 第三方失败

第三方成功 + DB 失败

Timeout 但实际对方成功

Retry 导致重复操作

**强制超时与防雪崩控制（Timeout Redline）：**
- 任何外部 HTTP / RPC / SMTP / 云存储 SDK 调用，**必须显式配置连接超时（Connect Timeout）与读写超时（Read/Write Timeout，或 Go `context.WithTimeout`）**。
- **严禁使用无超时的默认客户端**（如裸 `new RestTemplate()` 或 `http.DefaultClient`），防止第三方接口抖动阻塞耗尽本服务连接池/工作线程导致级联雪崩。

**禁止假装：**

@Transactional

能够回滚外部 HTTP / MQ / SMS。

## 9. Distributed Consistency

跨系统业务需要根据场景选择一致性方案。

**可以考虑：**
- Local Transaction + Outbox
- Reliable Event
- Retry
- Compensation
- Reconciliation
- State Machine
- Transaction Message
- TCC / Saga

**但禁止：**

为了显得高级，简单业务直接引入复杂分布式事务。

**优先遵循：**

业务可接受的一致性级别。

**需要区分：**

Strong Consistency
Eventual Consistency

**并明确：**

如果最终一致，系统通过什么机制最终收敛。

## 10. MQ / Event Driven

**如果项目使用 MQ，必须明确：**

**Producer：**
- 什么时候发送
- DB 和消息之间如何保证一致
- Send Failure 怎么办

**Consumer：**
- 是否可能重复消费
- 幂等如何保证
- Retry 策略
- Poison Message
- Dead Letter
- 消费失败是否影响后续消息
- 顺序性是否真的需要

**禁止假设：**

MQ = Exactly Once。

**默认应该认为：**

消息可能：

重复 / 延迟 / 乱序 / 丢失后重试

业务必须能够承受设计允许范围内的这些情况。

## 11. Cache

Cache 是性能优化工具，不是默认数据源。

**使用缓存前必须明确：**
- 为什么需要缓存
- Cache Key
- TTL
- 更新策略
- 删除策略
- 一致性要求
- Cache Penetration
- Cache Breakdown
- Cache Avalanche
- Hot Key

**需要判断：**

Cache Aside
Read Through
Write Through
Local Cache
Distributed Cache

是否符合场景。

**禁止：**

"数据库查询慢一点"
→ 直接上 Redis。

也禁止为了追求绝对一致性，把缓存体系设计得比业务本身更复杂。

## 12. API Design

API 设计必须围绕业务语义。

不要简单把数据库 CRUD 暴露出去。

**需要关注：**
- Resource / Action 语义
- Request DTO
- Response VO
- Validation
- Pagination
- Sorting
- Filtering
- Error Code
- Idempotency
- Backward Compatibility

**Controller 应保持轻量。**

**Controller 主要负责：**

协议转换
参数校验
认证上下文获取
调用业务层
返回协议结果

禁止把大量核心业务逻辑写进 Controller。

## 13. DTO / Entity / VO Boundary

对象边界按第 20 节所选架构形态收敛，**禁止各层共用同一个对象**，**严禁将持久化表对象直接作为接口出入参暴露给前端**：

- **贫血四层架构（默认）**：`DTO`（入参校验）、`VO`（出参展示与敏感字段脱敏）、`Entity`（数据库物理表映射）、`Converter`（三者互转与清洗）；不额外制造 `BO / DO / PO` 套娃。
- **DDD 四层架构（复杂核心域）**：`DTO`（区分 `dto/command/` 写入与 `dto/query/` 查询）与 `VO` 归接口层；`Domain Model`（聚合根/实体/值对象，纯领域不依赖框架）与 `PO`（数据库持久化映射）严格隔离，由 `assembler` / `persistence/converter` 完成转换。
- **外部模型防腐**：接入支付宝、微信或第三方 SDK 时，必须独立转换隔离外部协议，严禁让外部 DTO 直接污染核心业务层或领域层。

## 14. 校验、安全与异常处理（Validation, Security & Exception）

1. **分层校验（Validation）**：
   - **Protocol Validation**：格式与必填校验（如 `@NotNull`、`@NotBlank`、`@Size`）；**禁止把业务规则全部塞进 Bean Validation，严禁仅依赖前端校验**。
   - **Business Validation**：业务层面核查（订单是否存在、状态是否允许操作、金额与库存是否匹配等）。
2. **安全边界（Security）**：
   - 后端默认不信任客户端输入，必须检查 Authentication、Authorization、Data Ownership（防水平/垂直越权，如 `GET /order/detail?id=1001` 必须核验 `order.userId == currentUserId`）、Sensitive Data、File Upload、Injection 与 Mass Assignment。
3. **异常处理（Exception）**：
   - 异常须具备业务语义，区分 Business Exception、Validation Error、Infrastructure Error、Third-party Error 与 System Error；日志保留 Root Cause，并明确由谁处理、是否重试/回滚及对用户提示。
   - **严禁吞掉异常**：禁止 `catch (Exception e) { return false; }` 或仅打日志不抛出/不处理。

## 15. Performance

性能优化必须基于证据。

**重点检查：**
- **N+1 Query** — 循环中重复查询
- **Large Result Set** — 未分页的大量数据返回
- **Missing Pagination** — 应该分页但未分页
- **Repeated RPC** — 同一请求内重复调用外部服务
- **Repeated DB Query** — 可以批量但单条查询
- **Batch Access** — 应该用 IN/批量但用循环单查
- **Lock / Transaction** — 长事务、锁等待
- Serialization Cost
- Large Object
- Unbounded Collection
- Thread Pool
- Lock Contention
- Slow Transaction

**职责边界：** 本 Skill 负责识别业务层面的数据访问问题（N+1、缺少分页、循环单条查询、重复查询、事务与锁使用不当）。

全表扫描判定、索引设计、EXPLAIN 分析、执行计划、慢 SQL 深度优化由 `mysql-design` 负责，本 Skill 不重复展开。

**禁止：**

Premature Optimization。

同时禁止明显的生产性能风险进入主干。

## 16. Thread Pool / Goroutine / Async

**禁止随意：**

```java
CompletableFuture.runAsync() // Java 禁止使用公共 ForkJoinPool 承担生产业务任务
```
或裸起不受控的野协程（如 Go 中无 `recover`、无队列/并发数限制的无限 `go func()`）。

**涉及异步时必须考虑：**
- Executor / Worker Pool（显式自定义线程池或固定数量的带缓冲 Channel Worker）
- Queue Capacity（有界队列，防 OOM）
- Core / Max Threads（或最大并发协程数）
- Rejection Policy / Back Pressure（队列满时的降级或丢弃策略）
- Context Propagation（MDC / Trace ID / `context.Context` 透传）
- Exception / Panic Handling（子线程异常捕获、Go 协程内必须有 `defer recover()` 防止单个协程 panic 导致整个进程崩溃）
- Graceful Shutdown（停机时等待或安全刷盘）

线程池 / 异步协程不是：

"让接口变快"的按钮。

## 17. Scheduler / Job

定时任务必须考虑：

- 是否会重复执行
- 多实例是否同时执行
- Job Idempotency
- Retry
- Timeout
- Misfire
- Batch Size
- Pagination
- Checkpoint
- Failure Recovery

**禁止：**

一次性 SELECT 全表
→ for 循环处理几十万数据。

**长任务应考虑：**

Batch
Cursor / Pagination
Checkpoint
Split

## 18. Realtime / Long Connection

**如果项目包含实时通信（WebSocket / Netty / Server-Sent Events / Long Polling），必须考虑：**

**连接管理：**
- Channel / Connection 注册与注销
- 连接超时
- 心跳机制
- 重连策略
- 连接池管理

**消息处理：**
- 消息顺序性
- 消息幂等性
- 消息确认（ACK）
- 消息重试
- Dead Letter / 失败处理

**状态同步：**
- 在线状态维护
- Session 管理
- 跨节点状态共享（如 Redis）
- 断线重连后状态恢复

**资源管理：**
- Channel / Connection 资源释放
- 内存泄漏风险
- EventLoop / 工作线程占用
- Backpressure 控制

**安全：**
- Token / Session 校验
- 权限验证
- 消息签名（如需要）
- 频率限制 / 防刷

**典型场景：**
- IM / 聊天
- 推送通知
- 实时数据更新
- 游戏 / 协作应用
- 监控面板

## 19. 可观测、测试与变更边界（Logging, Testing & Change Boundary）

1. **可观测与日志（Observability & Logging）**：
   - 核心路径须保留 Structured Log、Trace ID、Business ID 与关键状态流转（如支付日志需能定位 `orderId`、`paymentOrderId`、`userId`、`channel`、`currentStatus`、`requestId`、`thirdPartyCode`），**严禁输出 Password、Token、身份证号等敏感信息**。
   - **级别划分**：`INFO` 记关键状态变化、`WARN` 记可恢复异常、`ERROR` 记需人工介入的失败、`DEBUG` 记诊断细节；**禁止**在循环中大量打 `INFO`、完整打印超大对象/敏感请求或把正常业务分支打成 `ERROR`。
2. **风险驱动测试（Testing）**：
   - 保护业务规则而非凑测试数量，严禁只测 Happy Path；优先覆盖 Business Invariant、State Transition、Boundary Condition、并发、幂等与 Failure Path（至少思考：正常成功、重复调用、非法状态、数据不存在、权限错误、第三方失败、超时、边界值）。
3. **兼容与重构边界（Compatibility & Refactoring）**：
   - **向后兼容**：修改已有生产接口须兼容 Old Client、Existing Data、MQ 消息、枚举值与数据库；禁止随意删改字段语义、枚举含义或 Response Structure（确需破坏性变更须显式说明）。
   - **重构克制**：开发新需求禁止“顺便重构整个模块”；仅当现有实现阻塞正确开发或存在明显 P0/P1 设计问题时才扩大重构 Scope。

## 20. 代码组织与目录分层（Code Organization & Package Layout）

业务正确性达标，不等于工程结构达标。
代码放在哪个包、职责由谁承担、一个类承担多少，属于同等重要的交付标准。

**三条铁律：**

```
1. 禁止平铺（No Flat Layout）
2. 必须分层（Layered by Responsibility）
3. 单一职责（One Class, One Job）
```

### 1. 禁止平铺

把大量分属不同业务的类直接堆在同一目录，属于架构违规。

**禁止：**
```
service/
├── UserService.java
├── RoleService.java
├── CourseService.java
├── OrderService.java
├── PayService.java
├── StockService.java
├── CouponService.java
├── ReviewService.java
├── NotifyService.java
└── ReportService.java
```

**正确：** 先按业务领域（Maven 模块 / 业务包）划分，再在每个领域内部按职责分层。

```
user/
├── controller/
├── service/
├── dao/
├── mapper/
├── entity/
├── dto/
├── vo/
└── converter/
```

领域继续膨胀时，必须继续下钻二级业务模块，而不是把新类继续丢进同一目录：

```
order/
├── create/
├── pay/
├── cancel/
├── refund/
└── query/
```

**判断标准：** 当同一目录中的类已经分属多个不相关业务，说明该拆目录，而不是"再放一个进去"。

### 2. 必须分层

分层指按职责划分包与类，且调用方向单向收敛：

```
Java 贫血四层（默认）：Controller → Service → DAO（按需）→ Mapper → Entity → Database
Java DDD 四层（复杂域）：Interfaces/API → Application → Domain ← Infrastructure(DAO/Mapper/Client) → PO → Database
Go / Gin 典型分层：     Handler → Service → Repo → Model → Database
```

**各层职责边界：**

```
controller / handler  接收请求、参数绑定与校验、调用 Service、返回统一响应（严禁直接写 SQL / GORM）
service               业务编排、事务边界、领域规则、跨模块调用（严禁依赖 HTTP Context 如 Gin Context / HttpServletRequest）
dao / repo            数据访问层，封装 DB 查询与批量回填
mapper                单表 / 单 SQL 数据访问（Java MyBatis 场景）
entity / model        数据库表结构映射，禁止直接作为未脱敏的协议出入参暴露敏感字段
dto / vo              输入协议 / 输出协议
converter             对象转换
```

反向依赖必须通过 VO / Converter 或模块 API 完成，禁止把 Entity 或 Mapper 暴露给上层或跨模块。

分层的目的不是增加文件数量，而是让每一层的变化原因保持单一。

**如果宿主项目已有自己的分层约定：**遵循项目既有约定，本节的层名只是通用参照。

### 3. 单 Maven 与多 Maven 工程落地范式（Architecture Selection）

根据工程架构形态，团队应统一遵循以下三套分层标准，禁止层级变形与随意命名：

#### 形态一：单 Maven 业务模块标准骨架（7 包黄金模型）
适用于：中大型单体管理系统、敏捷交付项目。特点是**职责外显、无多余套娃、开发效率最高**。

```
<module>/
├── controller/        # 仅 HTTP 入出口，协议转换与参数基础校验，禁止写业务分支
├── dto/               # 前端入参：表单提交、查询条件，打参数校验注解
├── vo/                # 前端出参：展示用数据，必须裁剪物理字段、敏感信息脱敏
├── service/           # 业务逻辑接口契约，单一职责
│   └── impl/          # 业务核心实现类
├── dao/               # 【按需出现】仅在复杂模块存在：负责多级缓存收拢、多表数据聚合
├── mapper/            # MyBatis-Plus 单表持久化接口，纯 SQL 操作
├── entity/            # 与数据库物理表一一对应，严禁直接返回前端
└── converter/         # DTO / Entity / VO 互转与数据清洗
```

#### 形态二：多 Maven 独立子工程 DDD 四层骨架（微服务预备模型）
适用于：多子模块物理硬隔离、复杂核心业务、需要随时平滑拆分为微服务的工程。特点是**模块间契约防腐、杜绝编译循环依赖、领域逻辑脱离框架可单测**。

```text
<project>-common/          # 纯 Java 通用子模块（result / exception / constant / enums / validation / util），不认识业务
<project>-support/         # 依赖框架的技术底座子模块（persistence PO基类、cache 封装、lock 分布式锁），不含业务
<project>-bootstrap/       # 启动入口模块：全局 config/ Bean 装配与 web/ HTTP 横切（filter / interceptor / handler / advice）

<project>-<module>/        # 独立业务子工程（例如 <project>-order；微服务拆分时可将 api/ 抽为独立 <project>-order-api 模块）
└── src/main/java/com/<project>/<module>/
    ├── api/               # 跨模块内部调用契约（供兄弟模块调用的纯 Java Facade/RPC 接口及内部出入参，打破编译循环依赖）
    ├── interfaces/        # 外部接入层（面向前端 HTTP / MQ 入口，与内部跨模块 api/ 隔离）
    │   ├── controller/    # 仅参数绑定与转发，不写业务判断
    │   ├── dto/command/   # 写入参（带校验注解，按用例裁剪）
    │   ├── dto/query/     # 读入参（仅含查询条件与分页）
    │   └── vo/            # 前端出参视图，允许跨聚合拼装
    ├── application/       # 用例编排层：事务边界、调领域、After-Commit 发事件、调外部/兄弟模块
    │   ├── *AppService    # 写用例入口，一方法一用例，不含领域规则
    │   ├── *QueryService  # 读用例入口，经 dao/ReadMapper 绕过领域直接查并转 VO
    │   ├── *ApiImpl       # 实现对外暴露的 api/ 内部契约（委托给 AppService / QueryService）
    │   └── assembler/     # Domain 与接口层/内部契约对象互转，隔离模型
    ├── domain/            # 纯业务规则层；不依赖 Spring / ORM 框架，可脱离容器单测
    │   ├── model/         # 聚合根、实体与值对象，状态变更与业务不变式收敛于此
    │   ├── service/       # 跨聚合、无自然归属的无状态领域服务
    │   ├── repository/    # 持久化能力接口声明，只写接口不写实现
    │   └── event/         # 领域事件定义，由应用层在事务提交后发布
    └── infrastructure/    # 依赖倒置实现 domain 接口，物理隔离技术细节
        ├── persistence/
        │   ├── po/        # 数据库表映射（继承 support/persistence 基类），严禁进入 domain
        │   ├── dao/       # 实现 repository 接口（PO↔Model 转换、缓存装饰、多表查询）
        │   ├── mapper/    # 纯 SQL 与结果映射（MyBatis-Plus BaseMapper），不含业务判断
        │   └── converter/ # PO 与 Domain Model 互转（或收拢在 dao 内）
        └── client/        # 外部系统及兄弟模块防腐层，把第三方/外部契约模型转成领域语言
```

#### 形态三：DDD 四层充血模型标准骨架（复杂核心业务域适用）
适用于：订单、支付、履约、风控等业务规则密集、状态变更频繁、需要领域模型脱离框架单测的复杂模块。

```
<root>/
├─ common/              # 与框架无关的通用件（result/exception/constant/enums/validation/util），不认识业务
├─ support/             # 依赖框架的技术组件（persistence/po基类、cache封装、lock分布式锁），不含业务
├─ config/              # Bean 装配与框架参数，不写业务分支
├─ web/                 # HTTP 横切（handler全局异常、interceptor鉴权租户、filter链路日志、advice脱敏包装）
└─ <domain-module>/     # 例如 order/
   ├─ interfaces/       # 【单模块也可用 api/；多 Maven 须用 interfaces/ 以区分跨模块 api/】
   │  ├─ controller/    # 仅参数绑定与转发，不写业务判断
   │  ├─ dto/command/   # 写入参，带校验注解，按用例裁剪
   │  ├─ dto/query/     # 读入参，仅含查询条件与分页
   │  └─ vo/            # 出参视图，允许跨聚合拼装
   ├─ application/      # 用例编排：定事务边界、调领域、After-Commit 发事件、调外部
   │  ├─ *AppService    # 写用例入口，一方法一用例，不含领域规则
   │  ├─ *QueryService  # 读用例入口，经 dao/ReadMapper 绕过领域直接查并转 VO
   │  └─ assembler/     # Domain 与应用层/接口层对象互转，隔离两侧模型
   ├─ domain/           # 纯业务规则；不依赖 Spring/ORM 框架，可脱离容器单测
   │  ├─ model/         # 聚合根、实体与值对象，状态变更与业务不变式收敛于此
   │  ├─ service/       # 跨聚合、无自然归属的无状态领域服务
   │  ├─ repository/    # 持久化能力接口声明，只写接口不写实现
   │  └─ event/         # 领域事件定义，由应用层在事务提交后（After-Commit）发布
   └─ infrastructure/   # 依赖倒置实现 domain 接口，可整体替换
      ├─ persistence/
      │  ├─ po/         # 数据库表映射（继承 support/persistence 基类），严禁进入 domain
      │  ├─ dao/        # 实现 repository 接口：PO↔Model 转换、缓存装饰、事务适配
      │  ├─ mapper/     # 纯 SQL 与结果映射，不含业务判断
      │  └─ converter/  # PO 与 Domain Model 互转（或收拢在 dao 内）
      └─ client/        # 外部系统防腐层，把第三方模型转换为领域语言
```

#### 三种形态的取舍与演进原则：
1. **单 Maven 常规 CRUD / 敏捷交付 → 形态一（贫血四层 7 包模型）**：砍掉内部 `api/` 且 `dao/` 按需出现，80% 简单单表由 Service 直连 Mapper。
2. **多 Maven 物理隔离 / 微服务预备 → 形态二（多 Maven DDD 四层骨架）**：严禁兄弟模块互相直连 `domain` 或 `dao`，跨模块调用走 `api/` 并经由下游 `infrastructure/client/` 防腐隔离。
3. **单 Maven 复杂核心域 → 形态三（单 Maven DDD 四层骨架）**：保留单工程目录便利性，核心业务按 `interfaces(或api) / application / domain / infrastructure` 严格分层，`domain/` 零框架注解、不直接引用 `PO`。
4. **项目一致性优先**：已有项目严格遵循现有骨架，勿在同一服务内随意混搭包结构。

### 4. 禁止把所有逻辑写在一个类里

**禁止：**
- 一个 `XxxService` 同时承担参数处理、业务规则、SQL、事务、缓存、外部调用、结果拼装
- 一个实现类明显超出项目约定的文件行数上限
- 一个方法把多个业务步骤顺序内联
- 用 `CommonUtils` / `XxxHelper` / `XxxManager` 作为兜底容器承接无处安放的逻辑

**出现以下信号，必须按职责拆分，而不是继续追加代码：**

```
□ 单个类里出现了两个以上互不相关的业务概念
□ 单个方法超过项目行数约定
□ 类名无法用一句话说清职责
□ 新增功能只能继续往同一个类里加方法
□ 同一个类同时依赖 Mapper、缓存、MQ、外部 SDK
□ 用 else if 分支树描述业务类型（考虑策略 / 状态机）
```

**按业务职责拆，而不是按"一个方法一个类"拆：**

```
OrderCreateService   下单主流程
OrderPaymentService  支付处理
OrderRefundService   退款处理
OrderQueryService    订单查询
```

**不是：**
```
OrderHelper
OrderManager
OrderUtil
OrderProcessor
```

拆分不得与本 Skill 第 19 节冲突：只调整当前需求涉及的结构，不顺手重构无关模块。

### 5. 交付前自检

```
□ 新增类是否放进了正确的业务领域目录，而不是丢进公共目录
□ 目录中的类是否仍属于同一业务领域
□ Controller 是否只做协议层工作
□ 数据访问是否符合所选架构（单 Maven 贫血简单单表直连 Mapper、复杂走 DAO；DDD 经 `domain/repository` 与 `infrastructure/persistence/po` 隔离，`*QueryService` 直查返回 VO）
□ 是否把所有逻辑堆在单个类或单个方法中
□ 是否又制造了 XxxUtil / XxxHelper 这类无边界容器
□ 新增目录是否有明确职责，是否与既有目录重复
```

**违反上述规则时：**不要为了快速交付继续扩大错误结构。优先把当前功能涉及的部分调整为正确结构，再继续开发。

**避免过度抽象与晦涩命名：** 简单业务保持直白代码，不要为简单逻辑强套空壳抽象；禁止制造 `AbstractStrategyFactoryManager`、`CommonProcessorFactory`、`BaseHandlerManager` 等命名，优先使用 `PaymentProcessor`、`DiscountPolicy`、`OrderValidator` 等业务语义命名。

## 21. ORM 使用（项目既有约定）

**重要：ORM 风格是模块既有约定，不是根据场景自由选择。**

**一个项目内可能存在多种并存的 ORM 风格。**

例如同一系统的不同模块，有的用 XML 映射、有的用注解式 ORM。这通常是历史演进的结果，属于既有架构事实。

**审计时记录每个模块的实际 ORM 风格：**
- 使用 XML 映射还是注解式 ORM
- 是否使用了代码生成器，生成产物放在哪里
- 分页、批量、多表关联分别由什么承载

**新增功能：**
- 遵循所在模块已有的 ORM 风格

**禁止：**
- 在既有模块中引入该模块未使用的 ORM（除非明确架构迁移任务）
- 因为"某场景更适合某 ORM"而打破模块约定
- 顺手把既有模块迁移到"更现代"的 ORM

**原则：**

模块一致性 > 场景适配性

保持架构统一 > 局部最优选择

**如果项目只使用一种 ORM：** 遵循项目约定。

**如果所在模块允许按既有分工并存多种 ORM 风格：** 按既有分工使用，严禁新增第三种风格或因个人偏好自行切换。

## 22. 新项目默认技术栈基线（Java / Spring Boot 栈）

**仅新建 Java 项目且用户未另行指定时使用；已有项目严格以现有 `pom.xml` 为准，不影响 Go 等其他技术栈。**

| 组件 / 工具 | 推荐版本基线 | 版本耦合与坐标约束 |
| --- | --- | --- |
| **JDK** | `21`（最低 `17`） | `Spring Boot 3.5` 硬性要求，禁止用 JDK 8/11 |
| **Maven** | `3.10.x` | 稳定生产构建基线 |
| **Spring Boot** | `3.5.16` | `jakarta.*` 生态，勿与 Boot 2/4 坐标混用 |
| **MyBatis-Plus** | `3.5.18` | 必须使用 `mybatis-plus-spring-boot3-starter` |
| **Sa-Token** | `1.46.0` | 必须使用 `sa-token-spring-boot3-starter`（Redis 集成加 `sa-token-redis-jackson`） |

</Core_Engineering_Rules>

<!-- ═══════════════════════════════════════════════════════════════════════════ -->
<!-- Senior Backend Review                                                        -->
<!-- ═══════════════════════════════════════════════════════════════════════════ -->

<Senior_Backend_Review>

实现完成后，把这份实现当作另一位高级工程师写的代码来审查，不要因为是自己刚写的就假设正确。

**重新 Review：**

Business Correctness
Domain Boundary
State Transition
Transaction
Consistency
Concurrency
Idempotency
Failure Path
External Side Effect
Cache
MQ
API
Exception
Security
Performance
Observability
Testing
Maintainability
Compatibility
Package Layout & Layering

**问题分级：**

**P0（Critical）：**
- 数据错误
- 资金错误
- 权限漏洞
- 核心业务不可用
- 严重数据一致性问题
- 严重并发错误

**P1（Major）：**
- 明确业务边界遗漏
- 幂等缺失
- 事务边界错误
- 明显性能风险
- 异常路径不可恢复
- 明显维护风险
- 所有逻辑堆在单个类或方法中
- 业务类平铺在同一包 / 目录职责混杂

**P2（Minor）：**
- 代码风格
- 非关键抽象优化
- 可选性能优化
- 轻量重构建议

**P0 / P1 必须处理。**

P2 不允许无限扩大当前任务。

</Senior_Backend_Review>

<!-- ═══════════════════════════════════════════════════════════════════════════ -->
<!-- READY 标准                                                                   -->
<!-- ═══════════════════════════════════════════════════════════════════════════ -->

<READY_Definition>

只有同时满足以下条件才能 READY：

**一、Review 维度全部通过**

以 `<Senior_Backend_Review>` 列出的 20 个维度为准，逐项确认无 P0 / P1。

**二、交付条件**

✅ **Validation Complete** — 参数校验与业务校验完整

✅ **Build / Test Passed** — 构建/测试通过

✅ **No P0** — 无 P0 问题

✅ **No P1** — 无 P1 问题

**核心语义：**

```
Build Passed != Backend Accepted.

"接口能调通"
也不等于：
Production Ready。
```

</READY_Definition>

<!-- ═══════════════════════════════════════════════════════════════════════════ -->
<!-- 与其他 Skills 协作                                                          -->
<!-- ═══════════════════════════════════════════════════════════════════════════ -->

<Collaboration_With_Other_Skills>

**职责边界：**

```
ui-design
= What should it look like?（视觉设计决策）

senior-frontend
= How should frontend be built correctly?（前端工程实现）

backend-development
= How should backend business be built correctly?（后端业务开发）

mysql-design
= How should data model and queries be designed?（数据模型与查询设计）
```

**backend-development 负责：**

- 业务如何使用数据
- Transaction / Consistency / State Transition
- Repository / Mapper 调用方式与数据访问边界
- Concurrency Semantics
- 识别 N+1 Query、缺少分页、批量访问机会、重复查询

**mysql-design 负责：**

- Data Model / Table Design、Column / Data Type
- Index / Constraint、DDL
- EXPLAIN / Execution Plan、Query Rewrite、SQL 深度优化

**协作场景：**

```
新业务数据模型：mysql-design（DDL / Index）→ backend-development（业务使用）

纯 Java 业务：backend-development

SQL 性能：backend-development（识别问题）→ mysql-design（Index / EXPLAIN / Rewrite）
```

</Collaboration_With_Other_Skills>

<!-- ═══════════════════════════════════════════════════════════════════════════ -->
<!-- 最终注释                                                                     -->
<!-- ═══════════════════════════════════════════════════════════════════════════ -->

<Final_Notes>

## 适用边界与兼容性

- **覆盖范围**：后端业务正确性、事务与一致性、并发与幂等、外部副作用、安全与校验、可观测性、性能风险识别、代码组织与分层。
- **不覆盖范围**：数据库 DDL 与索引/SQL 深度优化（交由 `mysql-design`）、前端实现（交由 `senior-frontend`）、视觉设计决策（交由 `ui-design`）。
- **跨项目通用**：适用于商城、赛事、SaaS、企业系统、后台管理、即时零售、AI 应用及普通业务系统；不绑定具体项目、既有框架版本或组织内部命名约定（第 22 节仅作新建 Java 项目默认基线）。

</Final_Notes>
