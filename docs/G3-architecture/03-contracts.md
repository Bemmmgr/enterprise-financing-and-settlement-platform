# 03 接口契约 · Contracts

> **状态 · Status**：完成（步骤 2、5）｜ 决策 D-55、D-60–D-63
> 金额一律用字符串十进制表示（如 `"99000.00"`）并带币种；时间一律为 ISO-8601 UTC。
> Amounts are decimal strings with currency; timestamps are ISO-8601 UTC.

---

## 1. 消息信封 · Message envelope（Kafka）

| 字段 · Field | 说明 · Meaning |
|---|---|
| `messageId` | 每条消息唯一（UUID）；消费方据此去重 |
| `type` | 消息类型 |
| `schemaVersion` | 结构版本，从 1 开始；只做向后兼容的增加 |
| `occurredAt` | 事件在生产方提交的时间 |
| `producer` | `efsp-core` 或 `funder-simulator` |
| `traceId` | 可选；贯穿 REST、Outbox 与消费方日志（F-86） |
| `payload` | 见下 |

所有付款消息的 Kafka key = `operationId`，保证同一笔付款的消息在同一分区内有序。

## 2. 付款指令 · Payment instruction

**主题 · Topic**：`efsp.payment-instructions.v1` ｜ **方向**：EFSP → Funder Simulator ｜ **type**：`PaymentInstructionRequested`

| 字段 · Field | 示例 · Example | 说明 |
|---|---|---|
| `operationId` | `op-7f3a…` | 稳定唯一，资金方幂等的依据（D-15） |
| `financingRef` | `FIN-2026-0142` | 仅供追溯 |
| `amount` | `{"value":"99000.00","currency":"EUR"}` | 接受时锁定的购买价（D-36） |
| `beneficiary` | `{"name":"Polsteel Sp. z o.o.","iban":"PL…"}` | 来自供应商入驻记录的 `payoutName`、`payoutIban`，创建指令时快照，重发不重读（D-76） |
| `plannedPaymentDate` | `2026-12-01` | 业务日期 |
| `executeBy` | `2026-12-03T22:59:59Z` | 资金方开始执行的截止时间点（D-55） |
| `remittanceInfo` | `EFSP FIN-2026-0142` | 付款附言 |

## 3. 付款回执 · Payment status report

**主题 · Topic**：`funder.payment-reports.v1` ｜ **方向**：Funder Simulator → EFSP ｜ **type**：`PaymentStatusReported`

| 字段 · Field | 说明 |
|---|---|
| `operationId` | 对应的指令 |
| `status` | `ACCEPTED` / `EXECUTING` / `EXECUTED` / `REJECTED` / `CANCELLED` |
| `statusSequence` | 资金方为该 operationId 递增的序号；EFSP 用它识别乱序 |
| `reasonCode` | REJECTED / CANCELLED 时必填，如 `EXECUTE_BY_PASSED`、`INVALID_BENEFICIARY`、`CANCELLED_BY_REQUEST` |
| `bankReference` | EXECUTED 时必填 |
| `executedAt` | EXECUTED 时必填 |

**EXECUTED 的语义**：资金方已持久化付款执行结果并给出银行参考号；不表示供应商最终入账（D-34、D-55）。

## 4. 资金方 HTTP 接口 · Funder HTTP API

服务鉴权：只接受 EFSP 的服务身份（D-54，机制见 D-63）。两个接口都幂等。

### 4.1 查询 · Query

`GET /api/v1/payments/{operationId}`

| 响应 · Response | 含义 |
|---|---|
| `200 {"status":"RECEIVED" \| "EXECUTING" \| "EXECUTED" \| "REJECTED" \| "CANCELLED", "statusSequence":…, "reasonCode":…, "bankReference":…}` | 资金方持久化的当前状态 |
| `404 {"error":"NOT_FOUND"}` | 资金方尚无此记录；**不代表未执行或失败**（指令可能仍在 Kafka 中） |

### 4.2 原子作废 · Cancel if not executed

`POST /api/v1/payments/{operationId}/cancellation`

| 响应 `result` | 含义 · Meaning | 之后同 ID 的指令 |
|---|---|---|
| `CANCELLED` | 作废成功（包括指令尚未到达的情况） | 一律不执行 |
| `EXECUTED` | 已执行完成，不能作废 | — |
| `REJECTED` | 已被拒绝（例如超过截止） | — |
| `IN_PROGRESS` | 已开始执行，不能作废；等待最终结果 | — |

### 4.3 错误与超时 · Errors and timeouts

| 情况 | EFSP 的处理 |
|---|---|
| `401` / `403` | 配置错误：异常件，不重试 |
| `5xx`、超时、连接失败 | 视为没有答复，保持或进入 UNKNOWN，按 `queryRetry` 退避重试（01 §12） |
| `4xx`（其他） | 契约错误：异常件 |

## 5. 故障注入 · Fault injection（Funder Simulator，F-46）

通过资金方的管理接口按 operationId 或全局设置，仅用于测试与演示。

| 模式 · Mode | 效果 · Effect | 用于验证 |
|---|---|---|
| `DELAY_START` | 推迟开始执行，可跨过 executeBy | C.6 截止竞态 |
| `SLOW_EXECUTION` | 开始后延迟完成 | IN_PROGRESS 不可作废 |
| `REJECT` | 执行失败 | REJECTED 路径 |
| `SUPPRESS_REPORT` | 跳过一次回报发布 | UNKNOWN → 查询恢复 |
| `DUPLICATE_REPORT` | 同一回报发布两次 | 去重 |
| `REORDER_REPORTS` | 先发 EXECUTED 再发 ACCEPTED | 状态不回退 |
| `CRASH_AFTER_EXECUTING` | 进入 EXECUTING 后进程退出 | 崩溃点 4 |
| `CRASH_IN_COMPLETION` | 完成事务（记账 + EXECUTED）提交前进程退出 | 崩溃点 4；恢复后只有一笔记账（D-59） |

---

## 6. EFSP REST API（D-60）

### 6.1 约定 · Conventions

| 项 | 约定 |
|---|---|
| 前缀 | `/api/v1` |
| 身份 | `Authorization: Bearer <用户令牌>`；机构与角色只取自令牌（A-1） |
| 列表 | 游标分页：`?cursor=…&limit=…`（默认 50，最大 200），响应带 `nextCursor` |
| 错误 | `application/problem+json`，含 `code`（稳定的机器可读码）、`title`、`detail`、`traceId` |

### 6.2 错误分类 · Error classes

| HTTP | `code` 示例 | 含义 · Meaning |
|---|---|---|
| 400 | `VALIDATION_FAILED` | 输入格式或字段非法（X-04） |
| 401 | `UNAUTHENTICATED` | 无令牌或令牌无效、过期 |
| 403 | `ROLE_NOT_PERMITTED` | 角色不允许该操作（如买方接受报价，X-82） |
| 404 | `NOT_FOUND` | 资源不存在**或不在本机构范围内**，两者不区分（A-4） |
| 409 | `STATE_CONFLICT`、`IDEMPOTENCY_KEY_REUSED`、`IMPORT_IN_PROGRESS` | 资源状态不允许（如报价已被接受、发票已占用）；同一幂等键对应不同请求体；同一来源账户已有导入在进行 |
| 422 | `QUOTE_EXPIRED`、`CREDIT_INSUFFICIENT`、`NOT_ELIGIBLE`、`DUPLICATE_INVOICE` | 业务规则不满足；`detail` 说明具体条件 |
| 500 / 503 | `INTERNAL_ERROR`、`DEPENDENCY_UNAVAILABLE` | 系统故障；客户端可用同一幂等键重试 |

### 6.3 幂等策略 · Idempotency strategy

| 写操作 · Write | 幂等方式 · How | 理由 |
|---|---|---|
| 送入单张发票 | `Idempotency-Key` 必填 | 集成方重试常见；自然键冲突会被当作重复发票 |
| 批量导入发票 | 批次的 `idempotencyKey` 必填（F-11） | 同一批次只处理一次 |
| 生成报价 | 无需（每次生成新报价，旧报价 SUPERSEDED） | 重复调用无资金副作用 |
| 接受报价（单张、批量） | `Idempotency-Key` 必填（D-56） | 占用额度，必须防止重复 |
| 人工分配回款（P1） | `Idempotency-Key` 必填 | 资金核销 |
| 撤回发票、确认通知、确认收款人更新、处理异常件 | 依靠资源状态：重复请求若目标状态已达成，返回 200 与当前状态；状态不允许则 409 | 操作本身是状态转换 |
| 触发流水导入 | 每个来源账户同时只允许一次导入（409 `IMPORT_IN_PROGRESS`）；导入本身由唯一约束去重 | 见 §7 |

幂等记录：`(主体, Idempotency-Key)` 唯一，至少保留 24 小时；清理前的记录照常参与以下判断，过期不等于可以用同一键发送不同请求（D-74）。实现顺序（D-72）：

1. 业务事务的**第一条语句**：`INSERT … ON CONFLICT (principal, idempotency_key) DO NOTHING`，写入请求摘要，响应留空。此时尚未持有其他锁；并发的同键请求会在唯一索引上等待前一个事务结束，然后得到影响行数 0，事务不会因唯一约束报错而中止（PostgreSQL 的 23505 会使整个事务进入 25P02）。
2. 影响行数为 0：`SELECT` 已提交的记录（READ COMMITTED 下可见）。请求摘要不同 → 409 `IDEMPOTENCY_KEY_REUSED`；相同 → 返回保存的响应。
3. 影响行数为 1：执行业务，提交前 `UPDATE` 写入最终响应。
4. 业务出错导致回滚时，占位记录一起回滚：只保存已提交事务的响应，临时故障不会把键占住。

### 6.4 接口一览 · Endpoints（P0 / P1）

| 方法与路径 · Method and path | 角色 · Role | 用途 · Purpose | 层级 | 功能 |
|---|---|---|---|---|
| `POST /auth/login` | 全部 | 预置用户登录，返回访问令牌 | P0 | F-80 |
| `POST /invoices` | 买方 | 送入单张已批准发票 | P0 | F-10 |
| `POST /invoice-batches` | 买方 | 批量导入；返回逐行结果 | P0 | F-11、F-14 |
| `POST /invoices/{id}/withdrawal` | 买方 | 撤回未占用的发票 | P1 | F-16 |
| `GET /invoices`、`GET /invoices/{id}` | 买方、供应商、资金方、运营 | 按各自范围查看 | P0 | F-81 |
| `POST /invoices/{id}/quotes` | 供应商 | 生成报价 | P0 | F-21 |
| `POST /quotes/{id}/acceptance` | 供应商 | 接受报价 | P0 | F-30 |
| `POST /quote-acceptances` | 供应商 | 批量接受；逐项返回结果 | P0 | F-31 |
| `GET /financings`、`GET /financings/{id}` | 按范围 | 融资列表与详情（含状态、到期状态、付款冻结） | P0 | F-81 |
| `GET /financings/{id}/timeline` | 按范围 | 交易时间线：状态、付款尝试、转让与通知、分录、分配 | P1 | F-83 |
| `GET /notices` | 买方 | 拉取通知；首次返回时记为 FETCHED | P0 | F-33 |
| `POST /notices/{id}/acknowledgement` | 买方 | 确认收到通知 | P0 | F-33 |
| `POST /notices/{id}/payee-confirmation` | 买方 | 确认已在 ERP 中更新收款人 | P0 | F-33 |
| `GET /credit-facility` | 资金方、买方（总额与已用）、运营 | 额度、预留敞口、已融资敞口、可用额度 | P1 | F-85 |
| `POST /statement-imports` | 运营 | 触发从 Funder Simulator 拉取流水（§7） | P0 | F-60 |
| `GET /bank-transactions` | 运营、资金方（只读） | 流水与分配状态 | P0 | F-62 |
| `POST /bank-transactions/{id}/allocations` | 运营 | 人工分配待分配款项（最小接口；完整工作台 P2，D-71） | P1 | X-70 |
| `GET /exceptions`、`POST /exceptions/{id}/resolution` | 运营（资金方只读） | 异常队列与处理 | P0 | F-84 |
| `GET /audit-entries` | 运营 | 审计记录 | P0 | F-82 |

请求与响应的字段沿用 G2 03 的领域模型命名；完整 OpenAPI 描述在 G4.1 随代码生成。

## 7. 资金方流水接口 · Funder statement API（D-61）

`GET /api/v1/accounts/{accountId}/statement-lines?after={cursor}&limit=100`（服务鉴权，§9）

| 字段 · Field | 说明 |
|---|---|
| `lines[].externalId` | 该账户内唯一的流水标识 |
| `lines[].bookingDate`、`valueDate` | 记账日、起息日 |
| `lines[].amount`、`direction` | 金额（字符串十进制 + 币种）、`CREDIT` / `DEBIT`；V1 回款导入只处理 CREDIT，DEBIT 跳过并计数（D-71） |
| `lines[].counterpartyName`、`counterpartyIban` | 付款方 |
| `lines[].remittanceInfo` | 汇款信息，原样保留（含回款参考号） |
| `nextCursor`、`hasMore` | 下一页游标；是否还有更多 |

**游标语义**：游标是资金方内部的递增序号，不透明；流水一经产生不再修改，同一游标总是返回同一页。

**EFSP 的导入进度**：`statement_import_cursor(source_account_id, last_cursor)`。

| 步骤 | 做法 |
|---|---|
| 1 | 从 `last_cursor` 拉取一页 |
| 2 | 逐笔执行 D1（每笔一个事务，唯一约束去重，I-23） |
| 3 | **整页都成功落库后**，单独提交 `last_cursor = nextCursor` |
| 4 | `hasMore` 为真则继续，否则结束 |

任何一步失败或进程崩溃，游标都不前进；下次从原游标重新拉取，已入账的流水被唯一约束跳过。所以不会漏账，也不会重复入账。

**演示用接口**（只接受管理凭证，不属于 EFSP 契约）：`POST /admin/v1/accounts/{accountId}/incoming-payments`——模拟买方向资金方付款，生成一笔 CREDIT 流水；故障注入接口同在 `/admin/v1` 下（§5）。

## 8. Kafka 约定 · Kafka conventions（D-62）

| 项 | 约定 |
|---|---|
| 主题 | V1 只有两个：`efsp.payment-instructions.v1`、`funder.payment-reports.v1`（§2、§3）；其余模块间协作在 Java 进程内完成 |
| 序列化 | JSON；V1 不引入 schema registry |
| 版本 | 主题名带主版本号；`schemaVersion` 只做向后兼容的增加；消费方忽略未知字段；不兼容的变更开新主题 `.v2` |
| key 与顺序 | key = `operationId`；同一付款的消息有序，`statusSequence` 兜底识别乱序 |
| 生产 | 只经 Outbox 发布；`acks=all`；幂等生产者 |
| 消费 | 业务处理与 `processed_message` 同一事务（02 §0.4）；处理成功后才提交位点 |
| 暂时性错误 | 不提交位点，退避重试（如数据库暂时不可用） |
| 无法处理的消息 | 无法解析、版本不支持 → 转入对应的死信主题 `<主题>.dlt`，记录日志与指标，不阻塞后续消息；未知 operationId 属于业务情况，按 X-35 生成异常件 |
| 安全 | V1 在本地 / 演示网络内不启用 Kafka 鉴权，README 如实说明；生产化时启用 SASL 与 TLS |

## 9. 鉴权 · Authentication（D-63）

| 对象 · Principal | 机制 · Mechanism |
|---|---|
| 用户 | `POST /auth/login` 由核心签发短期访问令牌（JWT，RS256），载荷含用户、机构、角色；核心作为资源服务器验证 |
| EFSP → Funder Simulator | 核心用自己的私钥签发短期服务令牌（`iss=efsp-core`，`aud=funder-simulator`，`scope=payments statements`）；Funder Simulator 用配置的公钥验证；令牌头带 `kid`，同时接受新旧两把公钥以支持轮换 |
| 资金方管理接口 | 独立的管理凭证，只用于演示与测试 |
| Funder Simulator → EFSP | 只通过 Kafka，无 HTTP 调用 |

Funder Simulator 验证服务令牌时，逐项检查：签名（按 `kid` 选公钥）、`iss = efsp-core`、`aud = funder-simulator`、`exp` 未过期、`scope` 覆盖所调用的接口。签名有效但其余任一项不符，同样拒绝。

| 失败 · Failure | 响应 |
|---|---|
| 令牌缺失、签名无效、过期、`iss` 不符 | 401 |
| `aud` 或 `scope` 不符 | 403 |

管理接口（`/admin/v1`：故障注入、模拟买方付款）与付款接口隔离：不同路径、独立凭证，服务令牌无法访问；只在本地与演示配置中启用。Kafka 不鉴权只限本地与演示环境，不用于任何公开部署。

密钥通过环境变量或密钥文件注入，不进入代码仓库（`.env` 已在 `.gitignore` 中）。选择自签 JWT 而不是引入授权服务器或双向 TLS：一人项目中依赖最少，同时仍然体现“服务身份与用户身份分离”。

