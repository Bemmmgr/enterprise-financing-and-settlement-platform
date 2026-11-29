# 术语表 · Glossary

> 中英对照，英文名同时作为代码中的命名依据。新增术语先加到这里。
> CN/EN terms. The English name is also the naming basis in code. Add new terms here first.
>
> **更新 · Updated**：2026-11-24

## 1. 业务与参与方 · Business and parties

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 应付账款融资 / 反向保理 | Approved Payables Finance / Reverse Factoring | — | 买方主导；供应商把买方已批准的发票提前卖给资金方 |
| 买方 / 核心企业 | Buyer / Anchor | `BUYER` | 批准发票、到期付款的大企业 |
| 供应商 | Supplier | `SUPPLIER` | 卖货、拥有应收账款、选择是否提前收款 |
| 资金方 | Funder | `FUNDER` | 买下应收账款、提前付款给供应商 |
| 平台运营方 | Platform Operator | `OPERATOR` | 运营 EFSP，处理异常与对账 |
| 机构 / 租户 | Organization / Tenant | `Organization` | 每个参与企业是一个租户 |
| 融资项目 | Financing Program | `Program` | 买方 × 资金方之间的融资安排及参数 |
| 供应商入驻 | Supplier Enrollment | `SupplierEnrollment` | 供应商在某个项目内的参与资格 |
| 服务协议 | Payables Services Agreement (PSA) | — | 买方与资金方之间的协议 |
| 应收账款购买协议 | Receivables Purchase Agreement (RPA) | — | 供应商与资金方之间的协议 |
| 真实出售 / 无追索 | True sale / Without recourse | — | 买方不付款时资金方不能找供应商追偿（欺诈等例外除外） |

## 2. 发票与融资 · Invoices and financing

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 发票 / 应收账款 | Invoice / Receivable | `Invoice` | 买方欠供应商的一笔款项，由买方送入平台 |
| 导入批次 | Import batch | `ImportBatch` | 一次发票上传；用于导入幂等 |
| 付款承诺 | Payment commitment | — | 买方在项目协议下确认到期付款；不同于 ERP 内部批准 |
| 融资资格 | Financing eligibility | `EligibilityCheck` | 已批准的发票能否融资的独立判断 |
| 报价 | Quote / Offer | `Quote` | 某张发票在某时点的融资价格，有有效期和版本 |
| 面值 | Face value | `faceValue` | 发票金额，例 €100,000 |
| 贴现费 / 贴息 | Discount | `discount` | 资金方的收益，例 €1,000；不是贷款利息 |
| 购买价 | Purchase price | `purchasePrice` | 面值 − 贴现费，例 €99,000 |
| 贴现率 | Discount rate | `discountRate` | 年化，例 6%，ACT/360 |
| 融资 | Financing | `Financing` | 一张发票从供应商接受报价到结清的全过程 |
| 资金方决定 | Funder decision | `FunderDecision` | 资金方接受或拒绝购买；V1 按规则自动 |
| 发票占用 | Invoice encumbrance | `InvoiceEncumbrance` | 发票被一笔融资锁定，防止重复融资和直接修改 |
| 债权转让 | Assignment | `Assignment` | 应收账款权利从供应商转到资金方 |
| 转让通知 | Notice of assignment | `AssignmentNotice` | 通知买方到期付给资金方 |
| 收款人变更 | Payee change | — | 买方 ERP 中该发票的收款人改为资金方 |
| 未清偿金额 | Outstanding amount | `outstandingAmount` | 资金方尚未收回的金额 |

## 3. 额度 · Credit

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 授信额度 | Credit facility / Limit | `CreditFacility` | 资金方对某买方愿意承担的最大敞口 |
| 敞口 | Exposure | `exposure` | 资金方当前对买方的风险金额 |
| 额度预留 | Credit reservation | `CreditReservation` | 某笔融资对额度的占用记录 |
| 可用额度 | Available limit | `available` | 上限 − 已占用 |

## 4. 付款与对账 · Payments and reconciliation

| 中文 | English | 代码名 · Code | 说明 · Definition |
|---|---|---|---|
| 付款指令 | Payment instruction | `PaymentInstruction` | 平台请资金方向供应商付款的请求 |
| 操作标识 | Operation ID | `operationId` | 一笔经济付款的稳定唯一标识，重试时不变 |
| 回执 | Status report / Receipt | `PaymentStatusReport` | 资金方返回的付款状态（参照 pain.002） |
| 结果未知 | Outcome unknown | `UNKNOWN` | 超时等情况下无法确定是否已付款 |
| 拒绝 | Reject | `REJECTED` | 结算前被拒绝，钱没有动 |
| 退回 | Return | `RETURNED` | 结算后被退回，钱回到付款方 |
| 收款人核验 | Verification of Payee (VoP) | — | 付款前核对收款人名称与账户是否匹配 |
| 回款 | Repayment | `Repayment` | 买方到期付给资金方的款项 |
| 银行流水 | Bank statement line | `BankTransaction` | 银行报告的实际资金变动（参照 camt.053 / camt.054） |
| 对账 | Reconciliation | `Reconciliation` | 比较预期资金变动与实际银行流水 |
| 核销分配 | Allocation / Match | `Allocation` | 一笔流水分配到一张或多张发票 |
| 异常件 | Exception case | `ExceptionCase` | 需要人工处理的事项 |
| 结清 | Closure / Settlement | `CLOSED` | 融资全部收回，额度释放 |
| 逾期 | Overdue | `OVERDUE` | 超过到期日 + 宽限期仍未收回 |
| 营业日 | Business day | `BusinessCalendar` | 周末与 TARGET 关闭日之外的日期 |

## 5. 工程 · Engineering

| 中文 | English | 说明 · Definition |
|---|---|---|
| 业务不变量 | Business invariant | 任何并发或故障下都必须成立的规则 |
| 幂等 | Idempotency | 同一请求处理多次，效果与一次相同 |
| 事务性发件箱 | Transactional Outbox | 业务变更与待发消息在同一事务里写入，之后再发布 |
| 至少一次投递 | At-least-once delivery | 消息不会丢，但可能重复 |
| 资金方模拟服务 | Funder Simulator | Kotlin 独立服务，代表资金方及其付款银行 |
| 资金方集成适配器 | Funder Integration Adapter | Java 核心中与资金方交互的边界 |
| 可运行骨架 | Walking skeleton | 最薄但端到端可运行的系统 |
