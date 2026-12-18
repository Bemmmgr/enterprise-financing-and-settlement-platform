# 01 系统架构 · Architecture

> **状态 · Status**：G3 PASS（2026-11-29）｜ 决策 D-10–D-12、D-50–D-54 ｜ 业务依据：[G2](../G2-spec/README.md)
> 本文回答：系统由哪些部分组成、每块数据归谁、它们之间怎样通信。
> What the parts are, who owns which data, and how they talk.

---

## 1. 系统上下文 · Context

```mermaid
flowchart LR
  UI[React 操作台<br/>买方 · 供应商 · 资金方 · 运营] -- REST --> CORE
  BUYER[买方系统 / 演示脚本] -- REST：送入发票、拉取通知 --> CORE
  subgraph CORE_BOX[EFSP 核心 · Java / Spring Boot]
    CORE[模块化单体]
  end
  CORE --- DB1[(PostgreSQL<br/>efsp_core)]
  CORE -- Outbox → Kafka：付款指令 --> K[[Kafka]]
  K -- 付款回执 --> CORE
  K -- 付款指令 --> FS
  FS -- Outbox → Kafka：付款回执 --> K
  CORE -- HTTP：查询、原子作废、拉取流水 --> FS
  subgraph FS_BOX[Funder Simulator · Kotlin / Spring Boot]
    FS[模拟资金方及其账户]
  end
  FS --- DB2[(PostgreSQL<br/>funder_sim)]
```

两个服务各有独立数据库与凭证（D-50）；钱不经过 EFSP（D-07）。

## 2. 部署单元 · Deployable units

| 单元 · Unit | 技术 · Tech | 职责 · Responsibility |
|---|---|---|
| `frontend` | React + TypeScript | 四方操作台；以交易详情页为核心（D-13） |
| `efsp-core` | Java + Spring Boot | 全部业务规则、资金记录、对账、异常；资金一致性边界（D-10） |
| `funder-simulator` | Kotlin + Spring Boot | 模拟资金方：执行付款、回执、查询、原子作废、账户流水、故障注入（D-11、D-42、D-55） |
| `postgres` | PostgreSQL | 两个数据库：`efsp_core`、`funder_sim`；每个库一个迁移账号（表所有者，Flyway 使用）和一个应用账号（运行时，最小权限）；迁移由一次性任务执行，应用容器不持有迁移凭证（D-74） |
| `kafka` | Kafka（单 broker，KRaft） | 付款指令与回执；至少一次投递 |

本地与演示环境用 Docker Compose 一键启动。

## 3. 核心模块 · Core modules（D-51）

同一数据库，每个模块一个 schema；模块之间只调用公开接口，不直接读写对方的表。

| 模块 · Module | 负责 · Responsibility | 拥有的对象 · Owns |
|---|---|---|
| `identity` | 用户、机构、令牌、租户范围 | Organization, User |
| `program` | 项目参数、供应商入驻 | Program, SupplierEnrollment |
| `receivables` | 发票接入、承诺、占用 | ImportBatch, Invoice, InvoiceEncumbrance |
| `pricing` | 定价版本、报价、贴息与期限规则 | PricingVersion, Quote |
| `financing` | 融资生命周期、资金方决定、转让与通知、到期状态 | Financing, FunderDecision, Assignment, AssignmentNotice |
| `credit` | 额度上限与预留 | CreditFacility, CreditReservation |
| `payment` | 付款指令、回执、查询与作废（Funder Integration Adapter） | PaymentInstruction, PaymentStatusReport |
| `ledger` | 运营分录与余额 | FinancialRecord（分录组、分录） |
| `reconciliation` | 流水导入、归属、分配 | BankTransaction, Allocation |
| `operations` | 异常件、审计、定时任务调度 | ExceptionCase, AuditEntry |
| `shared` | 金额、币种、时间、营业日历（`BusinessCalendar`，纯日期运算，D-75）、Outbox 基础设施 | — |

## 4. 模块依赖 · Dependencies

```mermaid
flowchart TD
  financing --> receivables
  financing --> pricing
  financing --> credit
  financing --> payment
  financing --> ledger
  financing --> program
  reconciliation --> financing
  reconciliation --> ledger
  pricing --> program
  receivables --> program
  operations -.订阅事件.-> financing
  operations -.订阅事件.-> payment
  operations -.订阅事件.-> reconciliation
```

| 规则 · Rule | 原因 · Why |
|---|---|
| 无循环依赖 | 模块边界可测试，将来可拆 |
| `credit`、`ledger` 是叶子模块，不依赖 `financing` | 资金核心不了解业务流程，只保证数值正确 |
| `payment` 收到回执后发布进程内事件 `PaymentExecuted` / `PaymentFailed`，由 `financing` 在**同一事务内**同步处理。实现可用同步 `@EventListener` 或符合依赖规则的同步调用，W-11 准备阶段确定；禁止异步监听器（含 Spring Modulith 的 `@ApplicationModuleListener`）与 `REQUIRES_NEW` | 避免 `payment → financing` 的反向依赖，又不打破原子性 |
| 所有模块通过 `shared` 写 Outbox | Outbox 记录与业务变更同事务 |
| 所有模块可依赖 `shared`；依赖不传递（如 `reconciliation → financing → credit` 不等于允许 `reconciliation → credit`） | 每条边都要显式声明、可审查 |
| 报价取数由 `financing` 编排：读取发票、正式承诺、入驻与项目参数后，把定价所需的值传给 `pricing`；`pricing` 不读发票。接受与资金方决定各自重新读取权威数据（D-39、D-75） | 少一条依赖，三处检查共用取数路径 |
| `operations` 订阅 `financing`、`payment`、`reconciliation` 发布的同步业务事件，写审计与异常件；可调用它们的公开恢复入口进行调度；业务模块不引用 `operations`（D-75） | 审计与异常件和业务变更同事务，且不成环 |
| 跨模块读取用批量只读接口，编排层组装；不跨 schema JOIN（D-74） | 避免 N+1，守住模块边界；按派生值筛选的报表走 F-87 读模型 |

模块边界在 G4 用架构测试检查（如 Spring Modulith 或 ArchUnit，步骤 6 定）。

## 5. 数据归属 · Data ownership

| 数据 · Data | 唯一写入者 · Writer | 其他模块 · Others |
|---|---|---|
| 发票、占用 | `receivables` | 通过接口读取；占用的建立与释放由 `financing` 调用 |
| 报价、定价版本 | `pricing` | 只读 |
| 融资、决定、转让、通知 | `financing` | 只读 |
| 额度上限与预留 | `credit` | 只能通过 reserve / fund / release / cancel 接口变更 |
| 付款指令与回执 | `payment` | 只读 |
| 分录 | `ledger` | 只能通过 post(分录组) 接口追加 |
| 流水、分配 | `reconciliation` | 只读 |
| 异常件、审计 | `operations` | 业务模块在当前事务内同步发布公开业务事件，`operations` 在同一线程、同一事务内写入；写入失败则整个业务事务回滚；禁止异步监听、提交后补写与 `REQUIRES_NEW`（D-75） |
| 付款执行记录 | **Funder Simulator**（独立数据库） | EFSP 只能通过 Kafka 与 HTTP 契约获知 |

## 6. 同步与异步 · Sync and async

| 交互 · Interaction | 方式 · Mode | 原因 · Why |
|---|---|---|
| 前端、买方系统 → 核心 | REST，同步 | 用户与集成需要即时结果 |
| 接受 → 资金方决定 | 两个本地事务，进程内立即执行；崩溃后由恢复任务补做 | D-53 |
| 核心 → Funder Simulator：付款指令 | Outbox → Kafka | 指令与状态同事务提交（I-08） |
| Funder Simulator → 核心：回执 | Funder 侧 Outbox → Kafka | 回执与资金方状态同事务提交，不丢失 |
| 核心 → Funder Simulator：查询、原子作废 | HTTP，同步 | 恢复需要立即得到明确答复 |
| 核心 → Funder Simulator：账户流水 | HTTP 拉取，游标分页（D-61） | 由运营方触发导入（D-42） |
| 买方 → 核心：转让通知 | 买方拉取 | D-52 |

## 7. 身份与鉴权 · Identity and authorization

| 层次 · Layer | 机制 · Mechanism |
|---|---|
| 用户身份 | 预置用户登录后由核心签发 JWT，含用户、机构、角色（D-14、D-63、A-1） |
| 租户范围 | 每个查询在后端按机构过滤；按 ID 访问时做资源级检查（A-2、A-3） |
| 服务身份 | 核心签发的服务令牌，Funder Simulator 用公钥验证（D-54、D-63） |
| 系统内部操作 | 定时任务与消费者以系统身份执行并写审计（A-6） |

## 8. 技术栈 · Stack（D-64、D-67）

具体版本在 G4.1 初始化时锁定为当时的稳定版。

| 领域 · Area | 选择 · Choice | 依据 |
|---|---|---|
| 核心服务 | Java LTS（21 或 25，以当时 Spring Boot 稳定版正式支持为准）+ Spring Boot | D-01、D-10 |
| 资金方服务 | Kotlin + Spring Boot | D-11 |
| 数据库与迁移 | PostgreSQL；Flyway（每个服务管理自己的数据库） | D-50、D-67 |
| 持久层 | Spring Data JPA 处理常规实体；关键并发与资金 SQL 用 JdbcTemplate 显式编写（见 §9） | D-64 |
| 消息 | Kafka；JSON | D-12、D-62 |
| 模块边界检查 | Spring Modulith 的模块校验（只用校验，不用其事件发布功能） | D-67 |
| 前端 | React + TypeScript + Vite | D-13 |
| 测试 | JUnit Jupiter 6（JUnit Platform，版本随 Spring Boot BOM）、Testcontainers（PostgreSQL、Kafka）、Awaitility（异步断言） | D-67、D-73 |
| 构建与交付 | Gradle 多项目（Kotlin DSL）；Docker Compose；GitHub Actions | D-67 |
| 可观测性（P1） | Spring Boot Actuator + Micrometer；`traceId` 贯穿 REST、Outbox 与 Kafka 信封 | F-86 |

## 9. 持久层分工 · Persistence split（D-64）

| 场景 · Use | 方式 · How | 原因 |
|---|---|---|
| 机构、项目、发票、报价、融资、通知、异常件等常规实体 | Spring Data JPA | 常规读写与关联查询清楚 |
| 状态条件更新、`FOR UPDATE` 行锁 | JdbcTemplate 显式 SQL（或 JPA 原生查询） | 必须能看到并断言“影响行数” |
| 额度计数器 | JdbcTemplate | 一条条件更新完成检查与占用（02 A.2） |
| 分录、来源键幂等 | JdbcTemplate | 精确控制插入与唯一冲突 |
| Outbox 领取 | PostgreSQL SQL（`FOR UPDATE SKIP LOCKED`） | 多实例安全 |
| 流水导入 | JdbcTemplate（`ON CONFLICT DO NOTHING`） | 去重与批量写入 |

规则：
1. 两种方式共用 Spring 的同一个本地事务。
2. 由 JdbcTemplate 写入的表（额度、分录、Outbox、流水）不映射为 JPA 可修改实体，避免持久化上下文中的旧数据覆盖条件更新的结果。
3. 同一事务里先用 JPA 修改、再执行显式 SQL 时，先 `flush`。
4. 不同时引入 MyBatis 或 jOOQ。

## 10. 仓库与构建 · Repository layout（D-67）

```
efsp/
├── settings.gradle.kts        Gradle 根：包含 backend 与 services/funder-simulator
├── backend/                   efsp-core（Java）
├── services/funder-simulator/ Kotlin
├── contracts/                 JSON Schema 与示例消息（两侧各自实现，用契约测试对齐）
├── frontend/                  React
├── infrastructure/            docker-compose.yml、初始化脚本、.env.example
├── docs/                      设计文档、决策与进度；G5 对外文档在 docs/G5-showcase/（D-69）
├── AGENTS.md、CLAUDE.md       Agent 工作规则（D-70）
└── .github/                   CI 与 PR 模板
```

两个服务不共享代码库，只共享 `contracts/` 中的契约文件，保持独立开发与部署。

## 11. 核心数据结构 · Core tables and constraints

只列 G4.1 起需要的表与关键约束；完整迁移脚本在 G4 编写。

| Schema · 表 | 关键约束 · Key constraints | 切片 |
|---|---|---|
| identity.organization、identity.app_user | 邮箱唯一 | G4.1 |
| program.program、program.supplier_enrollment | `UNIQUE(program_id, supplier_id)` | G4.1 |
| receivables.invoice | `UNIQUE(buyer_id, supplier_id, invoice_number)`；status 检查 | G4.1 |
| receivables.import_batch | `UNIQUE(buyer_id, idempotency_key)` | G4.1 |
| receivables.invoice_encumbrance | `UNIQUE(invoice_id) WHERE status='ACTIVE'` | G4.1 |
| pricing.pricing_version、pricing.quote | 报价 status 检查 | G4.1 |
| financing.financing | `UNIQUE(repayment_reference)`；`UNIQUE(quote_id)` | G4.1 |
| financing.funder_decision | `UNIQUE(financing_id)` | G4.1 |
| financing.assignment、financing.assignment_notice | 各 `UNIQUE(financing_id)` | G4.1 |
| credit.credit_facility | `CHECK(reserved_total >= 0 AND funded_total >= 0 AND reserved_total + funded_total <= credit_limit)` | G4.1 |
| credit.credit_reservation | `UNIQUE(financing_id)`；`CHECK(released_amount <= amount)` | G4.1 |
| payment.payment_instruction | `UNIQUE(operation_id)`；`UNIQUE(financing_id)` | G4.1 |
| payment.payment_status_report | `UNIQUE(message_id)` | G4.1 |
| ledger.posting_group、ledger.posting | `UNIQUE(source_key)`；分录只追加（应用账号无 UPDATE / DELETE 权限；迁移由迁移账号执行） | G4.1 |
| shared.outbox、shared.processed_message、shared.idempotency_record | `processed_message` 主键 = message_id；`UNIQUE(principal, idempotency_key)` | G4.1 |
| reconciliation.bank_transaction、reconciliation.allocation、reconciliation.statement_import_cursor | `UNIQUE(source_account_id, external_id)`；`CHECK(unallocated_amount >= 0)` | G4.4 |
| operations.audit_entry | 只追加 | G4.1 起（W-5，D-75） |
| operations.exception_case | 每个对象每种类型最多一个 OPEN：`UNIQUE(subject_type, subject_id, type) WHERE status='OPEN'` | G4.3 起 |
| **funder_sim**：account、payment_operation、funder_booking、outbox、processed_message | `payment_operation` 主键 = operation_id；`funder_booking UNIQUE(operation_id)`；`processed_message` 主键 = message_id（与 operation_id 业务幂等分别防护，D-76） | G4.1 |
| **funder_sim**：statement_line | `UNIQUE(account_id, external_id)`，`seq` 递增 | G4.4 |

**外键规则（D-76）**：同一 schema 内有明确父记录的关系建外键；跨 schema（跨模块）只存 ID、不建外键，引用正确性由所属模块的公开接口和集成测试保证；两个数据库之间不建外键。

采用 O-06 方案 a 时，`credit_facility` 上的检查约束是额度不超限的最后一道防线：即使应用层的条件更新写错，数据库也会拒绝越限的提交。

## 12. 运行参数 · Runtime parameters（D-65，关闭 O-11）

参数的**含义**固定，**数值**可配置。下表是本地与演示的默认值；测试配置可以压缩时间，并通过可注入的 `Clock` 驱动。

| 参数 · Parameter | 默认 · Default | 含义 · Meaning |
|---|---|---|
| `quoteValidity` | 15 分钟 | 报价生成后可接受的时长 |
| `executionWindowBusinessDays` | 2 个营业日 | executeBy = 计划付款日 + N 个营业日，当日 23:59:59 Europe/Amsterdam |
| `graceBusinessDays` | 3 个营业日 | 到期后进入 OVERDUE 前的宽限 |
| `minTenorDays` / `maxTenorDays` | 20 天 / 180 天（演示默认，项目可配置，D-76） | 剩余期限的商业范围；通知检查余量另由 D-72 的规则保证 |
| `staleDays` | 30 天 | 发票批准后超过该天数视为陈旧，不再可融资（演示默认，D-76） |
| `noticeLeadBusinessDays` | 10 个营业日 | 到期前多少营业日检查通知确认与收款人更新 |
| `paymentAckTimeout` | 30 秒 | DISPATCHED 后无回执即标记 UNKNOWN 并查询 |
| `queryRetry` | 30 秒起指数退避，上限 10 分钟，带随机抖动；5 次失败生成异常件，之后按上限间隔继续重试 | 结果未知时的查询 |
| `cancelSafetyMargin` | 60 秒 | 超过 executeBy 这么久后才发起作废（正确性不依赖它） |
| `decisionRecoveryAfter` | 60 秒 | 融资停在 ACCEPTED 多久后由补做任务处理 |
| `executingResumeAfter`（资金方） | 30 秒 | 资金方操作停在 EXECUTING 多久后续做 |
| `simulatedExecutionDelay`（资金方） | 2 秒 | 模拟执行耗时；故障注入可改 |
| `outboxPollInterval` | 1 秒 | Outbox 发布器轮询间隔 |
| `recoveryScanInterval` | 30 秒 | 各恢复任务的扫描间隔 |
| `idempotencyRetention` | 24 小时 | 幂等记录的最短保留时长；清理前记录照常生效（D-74） |
| `userTokenTtl` / `serviceTokenTtl` | 30 分钟 / 5 分钟 | 令牌有效期 |

演示种子的定价首版 `effectiveFrom` = 2026-01-01（D-76）。

时间规则：营业日一律用 `BusinessCalendar` 计算，不用 `plusDays(N)`；核心的业务时间与领取租约一律取自注入的 `Clock`，以参数传入 SQL，不用 `now()` 做业务判断（D-74）；executeBy 由资金方数据库时钟判定（D-55）；所有时间点以 UTC 存储。
