# 03 领域模型 · Domain Model

> **状态 · Status**：见 [README](README.md) ｜ 只定义业务术语、对象、关系和归属；表结构在 G3。
> Business terms, objects, relationships and ownership only; table design is G3.
> **术语来源 · Terminology**：本文是中英术语与代码命名的唯一依据。新增术语先加到这里。
> This document is the single source of CN/EN terms and code names.

---

## 0. 术语 · Terms

对象的中英名称见 §2；这里只列不是独立对象的概念。状态名的定义见 [04](04-lifecycles.md)。
Object names are in §2; this section lists non-object concepts. States are defined in 04.

### 0.1 业务与参与方 · Business and parties

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 应付账款融资 / 反向保理 | Approved Payables Finance / Reverse Factoring | — | 买方主导；供应商把买方已批准的发票提前卖给资金方 |
| 买方 / 核心企业 | Buyer / Anchor | `BUYER` | 批准发票、到期付款的大企业 |
| 供应商 | Supplier | `SUPPLIER` | 卖货、拥有应收账款、选择是否提前收款 |
| 资金方 | Funder | `FUNDER` | 买下应收账款、提前付款给供应商 |
| 平台运营方 | Platform Operator | `OPERATOR` | 运营 EFSP，处理异常与对账 |
| 服务协议 | Payables Services Agreement (PSA) | — | 买方与资金方之间的协议 |
| 应收账款购买协议 | Receivables Purchase Agreement (RPA) | — | 供应商与资金方之间的协议 |
| 真实出售 / 无追索 | True sale / Without recourse | — | 买方不付款时资金方不能找供应商追偿（欺诈等例外除外） |
| 付款承诺 | Payment commitment | `commitmentAt` | 买方在项目协议下确认到期付款；不同于 ERP 内部批准 |
| 融资资格 | Financing eligibility | `EligibilityCheck` | 已批准的发票能否融资的判断；接受时与资金方决定时各做一次（D-20、D-39） |
| 收款人更新 | Payee update | `payeeUpdatedAt` | 买方 ERP 中该发票的收款人改为资金方，由买方确认 |
| 回款参考号 | Repayment reference | `repaymentReference` | 每笔融资唯一；买方付款时填入汇款信息（D-37） |

### 0.2 金额与额度 · Amounts and credit

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 面值 | Face value | `faceValue` | 发票含税应付总额（gross payable），例 €100,000；税务处理不在 V1 范围 |
| 贴现费 / 贴息 | Discount | `discount` | 示例 €1,000；不直接代表资金方净利润或正式会计收益 |
| 购买价 | Purchase price | `purchasePrice` | 面值 − 贴现费，例 €99,000 |
| 贴现率 | Discount rate | `annualRate` | 年化，例 6%，ACT/360 |
| 锁价 | Price lock | `lockedAt` | 接受报价时锁定金额、定价版本与计划付款日（D-36） |
| 未清偿金额 | Outstanding amount | `outstandingAmount` | 资金方尚未收回的面值，由分录推导 |
| 预留敞口 | Reserved exposure | `reservedExposure` | 报价已接受、付款未被证实执行时预留的面值 |
| 已融资敞口 | Funded exposure | `fundedExposure` | 付款执行被证实后尚未清偿的面值 |
| 可用额度 | Available credit | `availableCredit` | 上限 − 预留敞口 − 已融资敞口（D-32） |

### 0.3 付款、到期与证据 · Payment, maturity and evidence

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 操作标识 | Operation ID | `operationId` | 一笔经济付款的稳定唯一标识，重试时不变 |
| 计划付款日 | Planned payment date | `plannedPaymentDate` | 报价所依据的付款日，接受时锁定 |
| 执行截止 | Execute-by | `executeBy` | 计划付款日 + 执行窗口；资金方不得在此之后**开始**执行；已开始的执行可在此之后完成（D-36、D-55） |
| 原子作废 | Cancel if not executed | `cancelIfNotExecuted` | 资金方接口：作废与执行互斥；资金方返回 CANCELLED / EXECUTED / REJECTED / IN_PROGRESS。调用超时等无法取得结果时，EFSP 本地记为 UNKNOWN 并重试，这不是资金方的返回值（D-33、D-55） |
| 放款结果未知 | Disbursement outcome unknown | `UNKNOWN` | 付款指令无法确定是否已执行（D-41a） |
| 回款未确认 | Repayment unconfirmed | `maturityStatus = DUE / OVERDUE` | 融资已到期但回款尚未经对账确认（D-41b） |
| 到期状态 | Maturity status | `maturityStatus` | NOT_DUE / DUE / OVERDUE；与融资主状态独立 |
| 收款人核验 | Verification of Payee (VoP) | — | 付款前核对收款人名称与账户（P2） |
| 对账 | Reconciliation | — | 比较预期资金变动与资金方账户流水 |
| 现金入账 | Receipt recognition | — | 流水导入时确认现金一次，进入待分配收款（D-47 ①） |
| 核销分配 | Allocation | `Allocation` | 把待分配金额转入某笔融资的已购应收（D-47 ②）；可零次、一次或多次 |
| 归属 / 核销 / 结清 | Attribution / Allocation / Settlement | — | 回款的三次独立判断（D-48） |
| 付款冻结 | Payment hold | `paymentHold` | 付款执行后出现退回或矛盾证据时冻结自动后续操作（D-49） |
| 营业日 | Business day | `BusinessCalendar` | 周末与 TARGET 关闭日之外的日期 |

## 1. 业务领域划分 · Business areas

| 领域 · Area | 负责什么 · Responsible for | 主要对象 · Main objects |
|---|---|---|
| 身份与机构 · Identity | 机构、用户、角色 | Organization, User |
| 项目 · Program | 融资安排与参数、供应商资格 | Program, SupplierEnrollment |
| 发票 · Receivables | 发票接入、承诺、占用 | ImportBatch, Invoice, InvoiceEncumbrance |
| 定价 · Pricing | 报价与定价版本 | PricingVersion, Quote |
| 融资 · Financing | 从接受到结清、资金方决定、转让与通知 | Financing, FunderDecision, Assignment, AssignmentNotice |
| 额度 · Credit | 上限与占用 | CreditFacility, CreditReservation |
| 付款 · Payment | 付款指令与外部状态 | PaymentInstruction, PaymentStatusReport |
| 资金记录 · Records | 不可变运营分录 | FinancialRecord（见 05） |
| 对账 · Reconciliation | 账户流水、匹配 | BankTransaction, Allocation |
| 运营 · Operations | 异常与审计 | ExceptionCase, AuditEntry |

外部系统 · External：**Funder Simulator**（Kotlin）模拟资金方及其账户：执行付款、返回回执、响应查询与原子作废、提供账户流水（D-11、D-42）。

## 2. 对象 · Objects

### 2.1 身份与项目 · Identity and program

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| Organization<br>机构 / 租户 | id, name, type（BUYER / SUPPLIER / FUNDER / OPERATOR）, country | 租户 |
| User<br>用户 | id, email, organizationId, role | 预置 |
| Program<br>融资项目 | id, buyerId, funderId, currency, minTenorDays, maxTenorDays, staleDays, graceBusinessDays, executionWindowBusinessDays, noticeLeadBusinessDays, autoAccept, quoteValidityMinutes | 买方 × 资金方，V1 只有一个；参数取值见 D-65 |
| SupplierEnrollment<br>供应商入驻 | programId, supplierId, status（ACTIVE / SUSPENDED）, payoutName, payoutIban | 资格与收款账户；`payoutName` 为银行收款户名，可与机构显示名不同（D-76） |

### 2.2 发票 · Receivables

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| ImportBatch<br>导入批次 | id, buyerId, idempotencyKey, receivedAt, acceptedCount, rejectedLines | 同一幂等键只处理一次 |
| Invoice<br>发票 / 应收账款 | id, programId, buyerId, supplierId, invoiceNumber, faceValue, currency, issueDate, dueDate, buyerApprovedAt, commitmentAt, commitmentRef, status, version | 唯一键：买方 + 供应商 + 发票号；批准与承诺分开（D-09） |
| InvoiceEncumbrance<br>发票占用 | invoiceId, financingId, status（ACTIVE / RELEASED）, createdAt, releasedAt, reason | 一张发票同时最多一个有效占用（D-24） |

### 2.3 定价 · Pricing

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| PricingVersion<br>定价版本 | id, programId, annualRate, dayCountBasis, effectiveFrom | 只新增不修改 |
| Quote<br>报价 | id, invoiceId, pricingVersionId, plannedPaymentDate, daysFinanced, discount, purchasePrice, validUntil, status | 给定版本和日期，结果确定（D-23） |

### 2.4 融资、转让与额度 · Financing, assignment and credit

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| Financing<br>融资 | id, invoiceId, quoteId, pricingVersionId, faceValue, discount, purchasePrice, plannedPaymentDate, executeBy, lockedAt, repaymentReference, status, maturityStatus, paymentHold, fundedAt, closedAt | 金额与版本接受时锁定（D-36）；未清偿金额由分录推导，不存字段（M-6）；paymentHold 见 D-49 |
| FunderDecision<br>资金方决定 | financingId, decision（APPROVED / REJECTED）, checkedConditions, failedCondition, decidedAt | 记录每项重新验证的结果（D-39） |
| Assignment<br>债权转让 | financingId, effectiveAt, basis（V1_EXECUTION_EVIDENCE） | 生效时点按 V1 合同假设（D-34）；不据此作法律结论 |
| AssignmentNotice<br>转让通知 | id, financingId, contentVersion, repaymentReference, status（AVAILABLE / FETCHED / ACKNOWLEDGED）, availableAt, firstFetchedAt, fetchCount, buyerAcknowledgedAt, payeeUpdatedAt | 买方拉取；获取是辅助证据，确认是主要交付证据；收款人更新另行记录（D-38、D-52） |
| CreditFacility<br>授信额度 | id, programId, funderId, buyerId, limit | V1 预置、不可修改（D-45） |
| CreditReservation<br>额度预留 | id, facilityId, financingId, amount, status, releasedAmount | 状态区分预留敞口与已融资敞口（D-32，见 04 §4） |

### 2.5 付款与对账 · Payment and reconciliation

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| PaymentInstruction<br>付款指令 | id, operationId, financingId, beneficiaryName, beneficiaryIban, amount, executeBy, status, executedAt, attempts | operationId 是外部幂等依据（D-15）；终态 EXECUTED / REJECTED / CANCELLED（D-35）；收款户名与 IBAN 在创建指令时从入驻记录快照，之后不随入驻变更（D-76） |
| PaymentStatusReport<br>付款回执 | operationId, messageId, externalStatus, reportedAt, receivedAt, rawPayload | 原样保存；messageId 用于消费去重 |
| BankTransaction<br>账户流水 | id, sourceAccountId, externalId, bookingDate, amount, direction, reference, status（UNALLOCATED / PARTIALLY_ALLOCATED / FULLY_ALLOCATED）, importBatchId | (sourceAccountId, externalId) 唯一，externalId 不假设全局唯一；V1 只导入 CREDIT 流水（D-71）（D-47）；来源为 Funder Simulator 模拟账户（D-42） |
| Allocation<br>核销分配 | id, bankTransactionId, financingId, amount, method（AUTO / MANUAL）, createdAt | 一笔流水可分配到多笔融资 |

### 2.6 资金记录与运营 · Records and operations

| 对象 · Object（中文） | 关键属性 · Key attributes | 说明 · Notes |
|---|---|---|
| FinancialRecord<br>资金记录 | 见 [05](05-financial-records.md) | 只追加；携带 financingId 维度（O-10） |
| ExceptionCase<br>异常件 | id, type, subjectType, subjectId, status（OPEN / RESOLVED / DISMISSED）, resolution, resolvedBy | 类型见 07 |
| AuditEntry<br>审计记录 | actorUserId, actorRole, organizationId, action, subjectType, subjectId, at, details | 谁在何时做了什么；只存用户 ID 与角色，不存邮箱等个人数据（D-72） |

## 3. 关系 · Relationships

```mermaid
erDiagram
  PROGRAM ||--o{ SUPPLIER_ENROLLMENT : enrolls
  PROGRAM ||--|| CREDIT_FACILITY : has
  PROGRAM ||--o{ PRICING_VERSION : prices
  PROGRAM ||--o{ INVOICE : contains
  INVOICE ||--o{ QUOTE : quoted
  INVOICE ||--o{ INVOICE_ENCUMBRANCE : "locked by (max 1 active)"
  INVOICE ||--o{ FINANCING : "financed by (max 1 active)"
  FINANCING ||--o| FUNDER_DECISION : decided
  FINANCING ||--o| ASSIGNMENT : assigns
  FINANCING ||--o| ASSIGNMENT_NOTICE : notifies
  FINANCING ||--|| CREDIT_RESERVATION : reserves
  CREDIT_FACILITY ||--o{ CREDIT_RESERVATION : allocates
  FINANCING ||--o| PAYMENT_INSTRUCTION : pays
  PAYMENT_INSTRUCTION ||--o{ PAYMENT_STATUS_REPORT : reports
  FINANCING ||--o{ ALLOCATION : repaid_by
  BANK_TRANSACTION ||--o{ ALLOCATION : allocated
  FINANCING ||--o{ FINANCIAL_RECORD : records
```

V1 每笔融资至多一个付款指令；付款失败后的重新融资是**新的融资**，带新的报价与 operationId（D-43）。

## 4. 建模要点 · Modelling notes

| # | 要点 · Note | 原因 · Why |
|---|---|---|
| M-1 | 发票、融资、到期、付款、额度、通知、对账各有独立状态，不合并 | 它们由不同的人和证据推进（G1 R12） |
| M-2 | 占用是独立对象 | 失败时单独释放；并发防重靠它的唯一约束 |
| M-3 | 额度实时占用只有一个权威来源（Credit），视图都是派生的 | 视图延迟不能影响额度控制 |
| M-4 | 外部证据（回执、流水）原样保存且只读 | 对账与审计需要原始依据 |
| M-5 | 金额一律带币种；V1 只有 EUR | 将来不必改模型 |
| M-6 | 未清偿金额只由分录推导 | 避免两处数据不一致（D-26） |
| M-7 | 一张发票可有多笔历史融资，同时最多一笔有效 | 支持失败后重新融资（D-43） |
| M-8 | 预期回款不建对象，由融资到期日推导 | D-46 |
