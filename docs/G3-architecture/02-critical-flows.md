# 02 关键链路 · Critical Flows

> **状态 · Status**：步骤 2、3 完成，已按审阅补充 0.2、0.2a 与 D-59 ｜ 契约细节见 [03](03-contracts.md) ｜ 决策 D-53、D-55–D-59
> 每条链路回答四件事：事务边界、并发控制、崩溃点与恢复、重复处理。
> Each flow states its transaction boundary, concurrency control, crash points and duplicate handling.

| 链路 · Flow | 范围 · Scope | G2 原子操作组 |
|---|---|---|
| A | 接受报价：锁价、占用、额度预留 | 第 1 组 |
| B | 资金方决定与付款指令 | 第 2 组 |
| C | 付款执行：指令 → 资金方 → 回执 → ACTIVE | 第 3 组 |
| D | 回款：流水入账、归属、分配、额度释放、结清 | 第 4 组 |

---

## 0. 通用机制 · Shared mechanisms（D-56）

### 0.1 正确性靠什么 · What correctness relies on

PostgreSQL 默认隔离级别 READ COMMITTED。正确性不依赖更高的隔离级别，而依赖三样东西：
1. **唯一约束**：防止重复（如每张发票最多一个有效占用、每个来源键只过账一次）；
2. **带状态条件的更新**：`UPDATE … WHERE status = '期望状态'`，影响 0 行即表示被别人抢先；
3. **行锁**：需要“先读后算再写”时用 `SELECT … FOR UPDATE`。

### 0.2 全局加锁顺序 · Global lock order

所有会被**更新**的行，按同一顺序获取锁，避免死锁（只插入新行、不更新已有行的表不参与排序：分录、Outbox、`processed_message`、审计）：

```
银行流水 → 付款指令 → 融资 → 报价 → 发票 → 占用 → 额度 → 额度预留
BankTransaction → PaymentInstruction → Financing → Quote → Invoice → Encumbrance → CreditFacility → CreditReservation
```

| 事务 · Transaction | 实际更新顺序 · Rows updated in order | 符合 |
|---|---|---|
| A 接受 | 报价 → 发票 → （插入占用）→ 额度 → （插入预留、融资） | ✅ |
| B 决定（拒绝分支） | 融资 → 发票 → 占用 → 额度 → 预留 | ✅ |
| B 决定（通过分支） | 融资 → （插入决定、指令、Outbox） | ✅ |
| C 回执超时 / 作废结果 | 付款指令 →（作废成功时）融资 → 发票 → 占用 → 额度 → 预留 | ✅ |
| C 生效 | 付款指令 → 融资 → 发票 → 额度 → 预留 →（插入分录、转让、通知） | ✅ |
| D2 分配 | 银行流水 → 融资 → 发票 → 占用 → 额度 → 预留 →（插入分配、分录） | ✅ |
| 报价过期 / 被替代 | 报价（单行） | ✅ |
| 买方撤回发票（P1） | 发票（单行，条件更新） | ✅ |

**同表多行**：一个事务需要锁同一张表的多行时（如 F-65 一笔流水分配给多笔融资），按主键升序加锁（D-72）。

G4 增加一条检查：并发运行 A、C、D2 的混合负载，确认没有死锁（数据库死锁日志为空）。

### 0.2a 控制字段与账务余额 · Control fields vs ledger balances（D-57）

账务余额只由分录求和得出。业务表上有两类**控制字段**，用于加锁和条件判断：流水的 `unallocated_amount`，额度的 `reserved_total` / `funded_total`。它们是在同一事务内与分录、预留明细一起更新的派生缓存，不是权威余额，并且必须满足一致性检查：

| 检查 · Check | 等式 · Must equal |
|---|---|
| CC-1 | 每笔流水的 `unallocated_amount` = 该流水在待分配收款科目上的分录余额 |
| CC-2 | `reserved_total` = 状态为 RESERVED 的预留金额之和；`funded_total` = FUNDED / PARTIALLY_RELEASED 预留的（金额 − 已释放）之和 |
| CC-3 | 按融资状态检查已购应收（D-71）：ACCEPTED / PAYMENT_PENDING → 无执行过账；ACTIVE / PARTIALLY_REPAID → 余额 > 0；CLOSED → 余额 = 0；REJECTED_BY_FUNDER / PAYMENT_FAILED → 无执行过账 |

G4 的每个并发与故障测试结束后都执行 CC-1–CC-3。

### 0.3 Outbox 发布器 · Outbox relay

| 项 | 做法 |
|---|---|
| 写入 | 业务事务内插入 `outbox` 行（主题、key、消息体） |
| 发布 | 发布器按 id 顺序读取未发布的行（`FOR UPDATE SKIP LOCKED`，允许多实例）→ 发送到 Kafka（`acks=all`、幂等生产者）→ 标记已发布 |
| 重复 | 发送成功但未标记时会重发；消费方必须去重 |
| 适用 | Java 核心与 Funder Simulator 各有一套 |
| 事务边界 | **G4.1 初始实现**：领取、发送、标记在同一事务内；发送有明确超时，每批数量有限；失败则回滚，消息之后重发。发送成功但提交失败会重复发布，属预期，由消费去重处理（§0.4）。这不是架构约束；是否改为持久化领取（§0.5）由故障测试决定 |

### 0.4 消费去重 · Consumer de-duplication

消费方在**处理消息的同一事务内**插入 `processed_message(messageId)`（主键）。插入冲突即表示已处理，直接确认消息；业务处理失败则整个事务回滚，消息会被重投。

### 0.5 恢复任务 · Recovery jobs（D-66）

**机制**：Spring `@Scheduled` 触发；任务状态全部存在 PostgreSQL 中。每个任务按三段执行：

1. **领取**（短事务）：`SELECT … FOR UPDATE SKIP LOCKED LIMIT n` 选出待处理行，并写入持久化的领取标记（见下表）后提交；
2. **外部调用**（不在事务中）：如对资金方的查询或作废 HTTP 调用，绝不在持有数据库锁时进行；
3. **应用结果**（短事务）：同时校验业务状态与 `claim_token`；任一不符说明已被别人处理或领取已过期，直接放弃。

SKIP LOCKED 只在领取事务内有效，提交后锁即释放，因此需要持久化的领取标记：

| 字段 · Field | 作用 · Purpose |
|---|---|
| `claimed_by` | 当前执行任务的实例 |
| `claim_expires_at` | 租约到期时间；过期后其他实例可重新领取 |
| `claim_token` | 每次领取生成的新值，区分同一任务的不同领取轮次 |

例：实例 A 领取后卡住，租约过期；实例 B 重新领取并完成。A 恢复后用旧的 `claim_token` 写回，条件不满足，写回被拒绝，不会覆盖 B 的结果。

租约时间（`claim_expires_at` 的写入与比较）取自注入的 `Clock`，以参数传入 SQL（D-74）。

领取标记的作用是减少重复劳动、阻止过期领取者写回；业务正确性仍由状态条件、幂等操作和事务保证。它不是分布式的“恰好一次”机制。

任务可以被重复触发；正确性不依赖“只有一个实例”。失败留给下次扫描，达到阈值生成异常件。扫描间隔与阈值见 [01 §12](01-architecture.md)。

| 任务 · Job | 捡起什么 · Picks up | 所属链路 |
|---|---|---|
| 决定补做 | 停在 ACCEPTED 超过 N 秒的融资 | B |
| Outbox 发布 | 未发布的 outbox 行 | B、C |
| 回执超时 | 长时间无新回执的付款指令 | C |
| 执行截止 | 超过 executeBy 仍无终态的付款指令 | C |
| 回款分配 | 状态为 UNALLOCATED / PARTIALLY_ALLOCATED 且可归属的流水 | D |
| 每日到期 | 到期日已到的融资与发票 | G2 04 §2.1 |
| 通知检查（P1） | 到期前仍未确认的通知 | G2 04 §7 |
| **Funder Simulator：执行续做** | 停在 EXECUTING 超过 N 秒的操作记录 | C |
| **Funder Simulator：Outbox 发布** | 未发布的回执 | C |

---

## 链路 A：接受报价 · Accept a quote

### A.1 事务 · Transaction（G2 第 1 组）

请求带 `Idempotency-Key`：同一个键重复提交，返回第一次的结果。批量接受时每张发票各自一个事务，逐条返回结果（D-21）。

| # | 步骤 · Step | 机制 · Mechanism | 失败时 |
|---|---|---|---|
| 1 | 校验报价属于该供应商 | 资源级授权（A-3） | 404 |
| 2 | 报价 ISSUED → ACCEPTED | 条件更新 `WHERE status='ISSUED' AND valid_until > :now`（`:now` 取自注入的 `Clock`，D-74） | 0 行 → 拒绝（已过期或已被接受，I-02、I-14） |
| 3 | 权威资格检查 | 读取入驻、发票、承诺、期限 | 拒绝并说明原因 |
| 4 | 发票 OPEN → IN_FINANCING | 条件更新 `WHERE status='OPEN'` | 0 行 → 拒绝（已被占用或已撤回） |
| 5 | 建立占用 | 插入 `invoice_encumbrance`；部分唯一索引 `UNIQUE(invoice_id) WHERE status='ACTIVE'` | 唯一冲突 → 拒绝（I-01） |
| 6 | 预留额度 | 见 A.2 | 额度不足 → 拒绝（I-03） |
| 7 | 创建融资 ACCEPTED 与预留明细 | 锁定金额、版本、计划付款日、executeBy；`repaymentReference` 唯一索引（I-21） | — |
| 8 | 审计；提交后触发链路 B | 提交后事件（D-53） | — |

任一步失败，整个事务回滚（包括第 2 步的报价状态）。

### A.2 额度预留的候选方案 · Credit reservation options（O-06）

| 方案 · Option | 做法 · How | 优点 · Pros | 代价 · Cons |
|---|---|---|---|
| **a. 条件更新计数器**（默认） | `UPDATE credit_facility SET reserved_total = reserved_total + :amt WHERE id = ? AND reserved_total + funded_total + :amt <= limit`；1 行成功，0 行不足 | 一条语句完成检查与占用；锁持有时间短 | 需要维护计数器，并证明计数器 = 预留明细之和 |
| b. 悲观锁 + 求和 | `SELECT … FOR UPDATE` 锁住额度行，再对预留明细求和后插入 | 不需要计数器，数据只有一份 | 每次都要求和；锁持有时间更长 |
| c. 乐观锁 | 额度行带版本号，冲突则重试 | 无阻塞等待 | 高并发时重试多；实现更复杂 |

三种方案都会让同一买方的接受操作在额度行上串行化；V1 只有一个买方项目，可以接受。G4.2 用同一组并发测试比较三者，结论写入 decisions.md。若采用 a，增加一条检查：计数器 = 有效预留明细之和（属性测试）。

### A.3 崩溃与重复 · Crashes and duplicates

| 情况 | 结果 |
|---|---|
| 提交前崩溃 | 全部回滚，什么都没发生 |
| 提交后、链路 B 开始前崩溃 | 融资停在 ACCEPTED，由“决定补做”任务继续 |
| 重复点击（同一 Idempotency-Key） | 返回第一次结果 |
| 不同请求接受同一报价或同一发票 | 第 3、4、7 步的条件更新或唯一约束只放行一个 |

---

## 链路 B：资金方决定与付款指令 · Funder decision and instruction（D-53）

### B.1 触发 · Trigger

链路 A 提交后，在进程内立即开启**新事务**执行；或由“决定补做”任务捡起。两条入口执行同一段逻辑。

### B.2 事务 · Transaction（G2 第 2 组）

| # | 步骤 · Step | 机制 · Mechanism |
|---|---|---|
| 1 | 锁住融资 | `SELECT … FOR UPDATE WHERE status='ACCEPTED'`；没有行 → 已被处理，直接结束（幂等） |
| 2 | 重新验证 6 项条件（D-39） | 读取 |
| 3a | 不通过 | 融资 → REJECTED_BY_FUNDER；记录失败项；占用 RELEASED；发票 → OPEN；额度预留 CANCELLED（计数器减少） |
| 3b | 通过 | 记录 FunderDecision；融资 → APPROVED → PAYMENT_PENDING；创建付款指令（新 operationId，`UNIQUE(financing_id)`）；写入 outbox `PaymentInstructionRequested` |
| 4 | 审计，提交 | — |

### B.3 崩溃与重复 · Crashes and duplicates

| 情况 | 结果 |
|---|---|
| 提交前崩溃 | 融资仍为 ACCEPTED，补做任务重试 |
| 提交后、发布前崩溃 | outbox 行留存，发布器继续（链路 C 崩溃点 1） |
| 即时执行与补做任务同时运行 | 第 1 步的行锁与状态条件只让一个执行，另一个结束 |
| FunderDecision 或付款指令重复创建 | `UNIQUE(financing_id)` 约束阻止 |

---

## 链路 C：付款执行 · Payment execution（D-55）

### C.1 核心原则 · Principle

**付款只执行一次，由资金方的一条持久化记录保证；EFSP 的定时任务只决定“多快恢复”，不决定“是否正确”。**
Exactly-once execution is guaranteed by one durable record at the funder; EFSP timers affect liveness, never correctness.

### C.2 资金方操作记录 · Funder operation record

Funder Simulator 在自己的数据库中，以 `operationId` 为主键保存一条记录。

```mermaid
stateDiagram-v2
  [*] --> RECEIVED: 收到指令（首次）
  [*] --> CANCELLED: 作废先于指令到达（写入作废记录）
  RECEIVED --> EXECUTING: 开始执行（executeBy 之前）
  RECEIVED --> REJECTED: 开始时已过 executeBy / 校验失败
  RECEIVED --> CANCELLED: 原子作废
  EXECUTING --> EXECUTED: 执行完成（含银行参考号）
  EXECUTING --> REJECTED: 执行失败，钱没有动
  EXECUTED --> [*]
  REJECTED --> [*]
  CANCELLED --> [*]
```

| 操作 · Operation | 做法 · How（PostgreSQL） | 结果 · Outcome |
|---|---|---|
| 收到指令 | `INSERT … ON CONFLICT (operation_id) DO NOTHING`，然后读取当前状态 | 重复指令不产生新记录；若已是 CANCELLED，直接回报 CANCELLED |
| 开始执行 | `UPDATE … SET status='EXECUTING' WHERE operation_id=? AND status='RECEIVED' AND now() <= execute_by` | 更新 1 行才执行；0 行则读取并回报现状 |
| 开始时已过截止 | 上一步因时间条件失败、且状态仍为 RECEIVED → 更新为 REJECTED，原因 `EXECUTE_BY_PASSED` | 迟到的指令不会被执行 |
| 原子作废 | 先 `INSERT … ON CONFLICT DO NOTHING` 写入作废占位，再 `UPDATE … SET status='CANCELLED' WHERE status='RECEIVED'`，最后读取状态返回 | 与“开始执行”更新同一行，由行锁保证恰好一方成功 |
| 执行完成 | **一个本地事务**内：插入模拟账户的记账 `funder_booking`（`UNIQUE(operation_id)`）+ `EXECUTING → EXECUTED`（或 REJECTED，不记账）+ 写入资金方 Outbox | 资金效果与最终状态同时提交或同时回滚（D-59） |

**模拟执行的原子性（D-59）**：V1 中“钱被转出”就是 Funder Simulator 数据库里的一笔模拟记账，它与 EXECUTED 状态在同一事务提交，所以不存在“钱已转出、状态未写入”的窗口。真实资金方做不到这一点（银行在它的数据库之外），只能依赖银行对同一端到端标识的幂等处理——这是模拟器的明确边界，README 中如实说明。

**executeBy 的含义（D-55）**：它限制的是“能否**开始**执行”，判定时刻是开始执行的那次条件更新，判定时钟是资金方数据库的时钟。已经开始的执行可以在截止之后完成；已开始的执行不能作废。

**executeBy 的取值**：计划付款日 + `executionWindowBusinessDays` 个营业日，取该日 Europe/Amsterdam 时间 23:59:59，转换为 UTC 时间点传给资金方（参数见 01 §12）。

### C.3 正常时序 · Happy path

```mermaid
sequenceDiagram
  participant F as financing
  participant P as payment
  participant OB as Outbox
  participant K as Kafka
  participant FS as Funder Simulator
  F->>P: 创建指令（事务：融资 PAYMENT_PENDING + 指令 CREATED + Outbox）
  OB->>K: 发布 PaymentInstructionRequested（key = operationId）
  Note over P: 指令 → DISPATCHED
  K->>FS: 消费指令 → RECEIVED（事务内写 Outbox：ACCEPTED）
  FS->>K: 回执 ACCEPTED
  K->>P: 指令 → ACKNOWLEDGED
  FS->>FS: 条件更新 RECEIVED → EXECUTING → EXECUTED
  FS->>K: 回执 EXECUTED（bankReference、executedAt）
  K->>P: 消费回执
  P->>F: 进程内事件 PaymentExecuted（同一事务）
  Note over F: G2 第 3 组：指令 EXECUTED、融资 ACTIVE、额度 FUNDED、分录、转让生效、通知 AVAILABLE、发票 FINANCED
```

生效事务按全局加锁顺序（0.2）执行：指令 → 融资 → 发票 → 额度（`reserved_total` 减、`funded_total` 加，有效占用不变）→ 分录（来源键 `operationId + EXECUTED`）。

### C.4 EFSP 侧的状态推进 · EFSP-side handling

**发布标记**：Outbox 发布指令后，以 `UPDATE … SET status = 'DISPATCHED' WHERE status = 'CREATED'` 标记；影响 0 行说明回执已先到达并推进了状态，直接忽略，绝不回退（D-72）。

**回执消费**：先按 `messageId` 去重；再按状态等级条件更新（CREATED < DISPATCHED < ACKNOWLEDGED < 终态），等级更低的回执只记录不回退；终态之后的矛盾回执 → 异常件 `CONFLICTING_REPORT`。回执消费者、超时任务、作废任务可能同时更新同一条指令，三者都使用“带当前状态条件的更新”，失败的一方重新读取后再判断。

**两个定时任务**（机制见 §0.5）：

| 任务 · Job | 条件 · When | 动作 · Action |
|---|---|---|
| 回执超时 | DISPATCHED 或 ACKNOWLEDGED 超过时限无新回执 | 标记 UNKNOWN，按 operationId 查询 |
| 执行截止 | 当前时间 > executeBy + 安全余量，且指令无终态 | 调用原子作废 |

**查询与作废的返回如何映射**：

| 资金方返回 · Funder answer | EFSP 指令状态 · EFSP state | 后续 · Next |
|---|---|---|
| EXECUTED | EXECUTED | 链路 C 的生效事务 |
| REJECTED | REJECTED | 融资 PAYMENT_FAILED，释放 |
| CANCELLED | CANCELLED | 融资 PAYMENT_FAILED，释放 |
| RECEIVED（仅查询） | ACKNOWLEDGED | 继续等待；到截止后作废 |
| IN_PROGRESS（EXECUTING） | ACKNOWLEDGED（执行中） | 不能作废；等待最终回执或再次查询 |
| NOT_FOUND（仅查询） | 保持 UNKNOWN | 不视为失败；到截止后作废 |
| 超时 / 5xx / 网络错误 | UNKNOWN | 重试；多次失败 → 异常件 `DISBURSEMENT_UNKNOWN` |

### C.5 崩溃点与恢复 · Crash points

| # | 崩溃发生在 · Crash after | 留下的状态 · State left | 恢复入口 · Recovery | 重复处理 · Duplicates |
|---|---|---|---|---|
| 1 | EFSP 提交指令事务、发布之前 | Outbox 未发送 | Outbox 发布器重启后继续 | 资金方按 operationId 去重 |
| 2 | Kafka 已收、Outbox 未标记已发送 | 消息可能再发一次 | 发布器重发 | 同上 |
| 3 | 资金方写入 RECEIVED、回报之前 | 回报在资金方 Outbox | 资金方发布器重发 | EFSP 按 messageId 去重 |
| 4 | 资金方进入 EXECUTING、完成事务提交之前 | 记录停在 EXECUTING；记账未提交 | 资金方“执行续做”任务重跑完成事务 | `funder_booking` 的 `UNIQUE(operation_id)` 保证最多一笔记账；作废返回 IN_PROGRESS（D-59） |
| 5 | 资金方写入 EXECUTED、回报之前 | 回报在资金方 Outbox | 资金方发布器重发；EFSP 也可通过查询获知 | 同 3 |
| 6 | EFSP 处理 EXECUTED 回执途中 | 事务回滚，回执未确认消费 | Kafka 重投 | messageId 去重 + 分录来源键 `operationId + EXECUTED`（I-10） |
| 7 | 作废请求已到资金方、EFSP 未收到响应 | EFSP 不知道结果 | 再次作废或查询（两者都幂等） | 作废重复执行结果相同 |
| 8 | Kafka 不可用 | 两侧 Outbox 积压 | 恢复后补发；超时任务改走 HTTP 查询 | 同上 |

### C.6 竞态 · Races（G4.3 必须测试）

| 竞态 · Race | 保证 · Guarantee |
|---|---|
| 作废与开始执行同时发生 | 同一行条件更新，恰好一方成功（I-05） |
| 作废先到、指令后到（Kafka 延迟） | 作废占位记录使后到的指令直接返回 CANCELLED |
| 指令在 executeBy 之后才被消费 | 开始执行的时间条件失败 → REJECTED |
| 执行在截止前开始、截止后完成 | 合法；作废返回 IN_PROGRESS，最终 EXECUTED |
| EXECUTED 回执与 EFSP 的 UNKNOWN 标记同时写指令 | 带状态条件的更新；终态优先，UNKNOWN 不能覆盖终态 |

本链路负责的不变量：I-05、I-06、I-07、I-08、I-10（完整映射见 04，步骤 4）。

---

## 链路 D：回款 · Repayment（D-47、D-48、D-58）

回款分两个独立事务：**D1 入账**确认现金；**D2 分配**完成核销、额度释放与结清（G2 第 4 组）。D1 不会因为分配失败（如锁竞争、无法归属）而失败；D2 可以随时重试。

### D.1 入账事务 · Import（每笔流水一个事务）

| # | 步骤 · Step | 机制 · Mechanism |
|---|---|---|
| 1 | 运营方触发导入；核心从 Funder Simulator 拉取新流水（游标分页，见 03 步骤 5） | HTTP |
| 2 | 分类：只处理 CREDIT；DEBIT 跳过，不生成流水和分录，只计数（D-71） | 游标越过整页（含跳过的行），整页处理完才前进（D-61） |
| 3 | 插入流水 | `INSERT … ON CONFLICT (source_account_id, external_id) DO NOTHING`；冲突 → 跳过（I-23） |
| 4 | 过账 ①：借 现金清算 / 贷 待分配收款 | 分录组来源键 = 来源账户 + externalId，唯一 |
| 5 | 流水状态 UNALLOCATED，待分配金额 = 流水金额 | 检查约束 `unallocated_amount >= 0`（I-24） |

导入结果记录扫描数、导入数、重复数、跳过 DEBIT 数、错误数。跳过 DEBIT 只是 V1 回款导入器的范围，不表示资金方账户没有出账。

### D.2 分配事务 · Allocation（G2 第 4 组）

由“回款分配”任务对每笔待分配流水执行；运营方的人工分配（P1 最小接口，D-71）走同一事务，只是归属由人指定。

| # | 步骤 · Step | 机制 · Mechanism |
|---|---|---|
| 1 | 锁住流水 | `SELECT … FOR UPDATE WHERE unallocated_amount > 0` |
| 2 | 归属：按回款参考号查融资 | 唯一索引；查不到 → 异常件 REPAYMENT_UNMATCHED，流水标记“无法自动归属”，结束 |
| 3 | 锁住融资 | `SELECT … FOR UPDATE`；状态须为 ACTIVE / PARTIALLY_REPAID，且 `paymentHold = false`；否则异常件，结束（X-67、X-68） |
| 4 | 计算核销金额 | 未清偿 = 该融资的已购应收余额（按 financingId 从分录求和，D-57）；核销 = min(待分配, 未清偿)（D-48） |
| 5 | 记录分配与过账 ② | 插入 Allocation；过账 ② 借 待分配收款 / 贷 已购应收（来源键 = allocationId）；流水待分配金额减少 |
| 6 | 发票与占用（仅结清时） | 未清偿归零 → 发票 CLOSED，占用 RELEASED |
| 7 | 释放额度 | 条件更新 `funded_total = funded_total - :amt`；预留 `released_amount += :amt`，不得超过预留金额（I-04）；状态 PARTIALLY_RELEASED / RELEASED |
| 8 | 融资状态 | 未清偿 = 0 → CLOSED，并过账贴现归类（来源键 = financingId + CLOSURE）；否则 PARTIALLY_REPAID + 异常件 REPAYMENT_PARTIAL |
| 9 | 多付 | 流水仍有待分配 → 异常件 REPAYMENT_EXCESS |
| 10 | 审计，提交 | — |

步骤顺序符合 0.2 的全局加锁顺序：流水 → 融资 → 发票 → 额度 → 分录。

**关键保证 · Key guarantee**：不会出现“分配和记账已成功、额度尚未释放”的中间状态——分配、过账 ②、额度释放、融资状态在**同一个本地事务**里，要么全部提交，要么全部回滚。回滚后流水仍有待分配金额，任务下次重试。

### D.3 崩溃与重复 · Crashes and duplicates

| 情况 | 结果 |
|---|---|
| D1 中途崩溃 | 该流水回滚；下次导入时重新插入（唯一约束保证不会重复入账） |
| 同一流水文件导入两次 | 第 2 步冲突，跳过 |
| D1 提交后、D2 之前崩溃 | 流水停在 UNALLOCATED；分配任务捡起 |
| D2 中途崩溃 | 全部回滚；分配任务重试 |
| 两个分配任务同时处理同一流水 | 第 1 步行锁串行化；后到者看到待分配金额已变化，重新计算 |
| 一笔融资正在结清、另一笔正在占用释放出的额度（X-23） | 额度行上的条件更新串行化：先提交者生效，后者看到最新计数（G4 并发测试） |
