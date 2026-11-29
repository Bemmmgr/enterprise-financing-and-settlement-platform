# 05 资金记录模型 · Financial Records Model

> **状态 · Status**：见 [README](README.md) ｜ 决策 D-31、D-34、D-36、D-42、D-47、D-49
> **目的 · Purpose**：定义 EFSP 的资金方视角运营子账，而不是资金方的法定财务报表或银行总账。
> Defines a funder-perspective **operational shadow subledger**, not a statutory general ledger.

## 1. 边界与证据 · Boundaries and evidence

- **EFSP 不持有资金**。资金方与银行系统执行付款；EFSP 以外部证据记录运营事实。
  **EFSP does not custody money.** The funder and its bank execute transfers; EFSP records evidence-backed operational events.
- **业务批准与额度预留不等于资金流动**，不得创建已付款分录。
  **Business approval and credit reservation are not cash movements** and do not create executed-payment postings.
- `EXECUTED` 必须在资金方接口契约中明确定义为“外部可验证的付款执行证据”，而非仅消息已接收；不能自动声称供应商最终到账。
  `EXECUTED` requires a contractually defined execution evidence; it does not automatically prove final beneficiary credit.
- 买方偿付以可识别的银行交易记录为证据；导入和匹配、资金确认、结清是不同步骤。
  Repayment relies on identifiable bank evidence; import, allocation, confirmation and closure are distinct.
- V1 的付款回执与资金方账户流水都来自 Funder Simulator 的模拟数据，不构成独立的银行验证（D-42）。
  In V1 both execution reports and account statements are simulated by the Funder Simulator.
- **明确限制**：本账本是面向演示和运营对账的账务模型。它不声称满足 IFRS 9 的资产分类、有效利率、预期信用损失、收益确认或正式财务报告要求。
  **Explicit limitation:** not an IFRS 9 accounting implementation.

## 2. 决策 · Decision（D-31）

**建议采用 B：复式运营子账 · Choose B: double-entry operational subledger**, within an explicit funder-program reporting viewpoint. The simpler immutable event journal remains the fallback if implementing B would compromise correctness.

| 选择 · Option | 能力 · Capability | 成本 / 限制 · Trade-off |
|---|---|---|
| A. Immutable transaction journal | 可靠事件、金额、来源、未清偿金额推导 | 账户级余额和借贷平衡需要另行建模 |
| **B. Double-entry operational subledger（选用）** | 复式平衡、不可变分录、账户余额、来源幂等 | 必须定义账户含义；只作为运营模型，非正式会计总账 |

采用固定 EUR、单资金方项目的窄范围，不支持总账期间结转、税务、准备金、汇兑或正式会计凭证。
Single-currency EUR, single-funder program; no statutory accounting, FX, taxation or impairments.

## 3. 五个运营科目 · Five operational accounts

| Code | 中文 · English | 运营含义 · Operational interpretation |
|---|---|---|
| `PURCHASED_RECEIVABLES` | 已购应收 · Gross purchased receivables | 按面值追踪尚未回收的本金，借方余额 = 运营未清偿金额 |
| `CASH_CLEARING` | 清算往来 · Cash clearing | 外部证据确认的净付款与收款；**不是 EFSP 持有的银行现金账户** |
| `UNAMORTIZED_DISCOUNT` | 未摊销贴现 · Contra-asset discount adjustment | 对已购应收的贷方抵减项目；**不是未经论证的负债** |
| `DISCOUNT_INCOME` | 模拟贴现收益 · Simulated discount income | 仅供运营展示的简化收益归类；不是 IFRS 收益确认 |
| `UNALLOCATED_RECEIPTS` | 待分配收款 · Unallocated receipts | 已有资金入账证据但尚未确定对应融资的暂挂金额 |

> 运营净持仓（示意）= `PURCHASED_RECEIVABLES` 借方余额 − `UNAMORTIZED_DISCOUNT` 贷方余额。
> This is an **operational reporting measure**, not an independently validated financial-statement carrying value.

## 4. 同一笔 €100,000 的交易 · Worked transaction

**交易假设 · Transaction assumption:** 面值 €100,000；贴现 €1,000；资金方付款 €99,000；到期回款 €100,000。购买与转让在外部付款达到约定的 **`EXECUTED` 确认点**才生效，这是 V1 选择的业务契约简化，**不是法律通则**。
Purchase and assignment become effective upon the specifically defined external execution confirmation **by V1 contract assumption**, not by universal law.

### Event 0 — 报价接受、预留额度 · Quote accepted / credit reserved

**无分录 · No postings.** 只创建融资申请、占用、额度预留、决定及付款操作（后续按状态推进）。
Only business records are created.

### Event 1 — 资金方确认执行 €99,000 付款 · Confirmed outgoing payment

| Account | Dr (€) | Cr (€) |
|---|---:|---:|
| `PURCHASED_RECEIVABLES` | 100,000 | |
| `CASH_CLEARING` | | 99,000 |
| `UNAMORTIZED_DISCOUNT` | | 1,000 |

借贷平衡；应收面值余额 €100,000，运营净持仓 €99,000。金额取融资上接受时锁定的条款（D-36），入账日期为实际执行日；即使在执行窗口内晚于计划付款日执行，金额也不变。确认后融资 ACTIVE、额度 RESERVED → FUNDED（不过账），并记录转让生效、启动通知（04 §7）。
Balanced; gross outstanding €100,000, illustrative net position €99,000. Assignment/notice workflow proceeds from contract-defined confirmation.

### 回款统一两步过账 · Two-step repayment posting（D-47）

| 步骤 · Step | 借 Dr | 贷 Cr | 来源键 · Source key |
|---|---|---|---|
| ① 流水入账：确认收到现金 · Receipt recognised | `CASH_CLEARING` | `UNALLOCATED_RECEIPTS` | 流水来源账户 + externalId |
| ② 核销分配：转入对应债权 · Allocation | `UNALLOCATED_RECEIPTS` | `PURCHASED_RECEIVABLES` | allocationId |

① 每笔流水只发生一次，无论之后能否匹配；② 可以发生零次、一次或多次。① 与 ② 是两个独立的过账，G3 把它们放在两个事务中（D-58），两者都可安全重试。
Cash is recognised exactly once per statement line; allocations only move money from unallocated to receivables.

### Event 2 — 全额回款 €100,000 · Full repayment

| 步骤 | Account | Dr (€) | Cr (€) |
|---|---|---:|---:|
| ① | `CASH_CLEARING` | 100,000 | |
| ① | `UNALLOCATED_RECEIPTS` | | 100,000 |
| ② | `UNALLOCATED_RECEIPTS` | 100,000 | |
| ② | `PURCHASED_RECEIVABLES` | | 100,000 |

结清时（V1 运营归类，不是会计政策）· On closure, operational convention only：

| Account | Dr (€) | Cr (€) |
|---|---:|---:|
| `UNAMORTIZED_DISCOUNT` | 1,000 | |
| `DISCOUNT_INCOME` | | 1,000 |

结果：已购应收 0，待分配收款 0，融资 CLOSED。

### Event 3 — 只收到 €60,000 · Partial repayment

① 借 `CASH_CLEARING` 60,000 / 贷 `UNALLOCATED_RECEIPTS` 60,000；② 借 `UNALLOCATED_RECEIPTS` 60,000 / 贷 `PURCHASED_RECEIVABLES` 60,000。

结果：待分配收款 **0**；已购应收 **€40,000** = 融资未清偿；融资 PARTIALLY_REPAID，额度释放 €60,000（D-32）；贴现调整暂不变动。未收到的 €40,000 是未清偿债权，**不是**待分配现金。

### Event 4 — 收到但无法全部分配 · Receipt not (fully) allocated

| 情形 · Case | ① 流水入账 | ② 分配 | 待分配余额 · Unallocated |
|---|---|---|---|
| 无参考号或参考号无对应融资 | €100,000 | 无 | €100,000（异常件 REPAYMENT_UNMATCHED） |
| 多付：收到 €120,000，未清偿 €100,000 | €120,000 | €100,000 | €20,000（异常件 REPAYMENT_EXCESS） |
| 之后由运营方确认归属 | — | 按确认金额补做 ② | 相应减少 |

融资处于付款冻结（`paymentHold`，D-49）时，① 照常入账，② 不自动执行，款项留在待分配并生成异常件。

## 5. 不变量及审计 · Invariants and audit

1. 每个 posting group 借贷合计相等 · Every posting group balances.
2. 分录只追加；更正以冲正和新分录完成 · Append-only; correct through reversal and replacement.
3. 以稳定来源键幂等：付款执行用 `operationId + EXECUTED`，流水入账用 `流水来源账户 + externalId`，分配用 `allocationId` · Deduplicate by stable source keys.
4. 每笔流水的现金只确认一次（I-23）；待分配余额 = 实收 − 分配之和 ≥ 0（I-24）；分配给一笔融资的累计金额 ≤ 其面值（I-13） · Cash once per line; unallocated never negative; never over-allocate a financing.
5. 金额用 BigDecimal，保留到分；每组分录内无舍入差 · BigDecimal, cent precision, no rounding difference within a group.
6. 资金账务与外部证据能追溯，但**双边平衡本身不证明钱已到账或会计政策正确** · Balance alone proves neither settlement nor accounting correctness.
7. `EXECUTED` 后发生退回或证据冲突：保存证据、生成异常件、设置 `paymentHold`；V1 不自动冲正、不反转转让、不重新付款（D-49） · Post-execution returns freeze automation and go to an exception.

## 6. 五个问题的答案 · Answers to the five questions

| # | 问题 · Question | 答案 · Answer |
|---|---|---|
| Q1 | €99,000 何时算“发生”？ | 资金方按接口契约报告 `EXECUTED`（或查询证实）时；发出指令、资金方受理都不算（Event 1） |
| Q2 | €1,000 贴现怎么记？ | 付款时记入 `UNAMORTIZED_DISCOUNT`（应收的抵减项）；结清时按 V1 简化规则转入模拟贴现收益 |
| Q3 | €100,000 债权由谁、怎么记？ | EFSP 在资金方视角的运营子账中以 `PURCHASED_RECEIVABLES` 按面值记录 |
| Q4 | 只回款 €60,000 时如何表示还欠 €40,000？ | 两步过账后 `PURCHASED_RECEIVABLES` 余额 €40,000，`UNALLOCATED_RECEIPTS` 为 0；额度释放 €60,000（Event 3，D-32、D-47） |
| Q5 | 哪些事实必须有外部证据？ | 付款执行（资金方回执或查询结果）、回款（银行流水）；转让通知只记录事实，不过账 |

## 7. 与 G3/G4 的边界 · Implementation boundary

**G3** 决定分录表结构（每条分录携带 financingId 维度，O-10）、事务边界、序列号/唯一索引、现金清算语义；**G4** 证明真实数据库并发、重复消息、故障恢复和账务不变量。
**G3** selects persistence and transaction boundaries; **G4** validates concurrency, replay, crash recovery and posting invariants.

**遗留假设的去向 · Where remaining assumptions live：** `EXECUTED` 的权威证据等级 → O-09（G3）；购买与转让的生效时点 → D-34（V1 合同假设）；收益归类仅作运营展示 → D-31。
Explicit assumptions are documented and do not imply regulatory or accounting compliance.
