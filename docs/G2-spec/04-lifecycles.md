# 04 生命周期 · Lifecycles

> **状态 · Status**：见 [README](README.md) ｜ 状态推进以 [05](05-financial-records.md) 的证据时点为准。
> 原则：不同证据推进不同状态（M-1）。没有外部证据，不宣称付款或回款已经完成；没有最终证据，不宣称付款没有发生。
> Principle: without evidence, never claim money moved; without definitive evidence, never claim it did not.

---

## 1. 总览 · Overview

| 对象 · Object | 状态 · States | 推进依据 · Driven by |
|---|---|---|
| Invoice | OPEN → IN_FINANCING → FINANCED → CLOSED；WITHDRAWN；MATURED_UNFINANCED | 买方、融资结果、到期任务 |
| Quote | ISSUED → ACCEPTED / EXPIRED / SUPERSEDED | 供应商、时间 |
| Financing（主状态） | ACCEPTED → APPROVED → PAYMENT_PENDING → ACTIVE → PARTIALLY_REPAID → CLOSED；REJECTED_BY_FUNDER；PAYMENT_FAILED | 供应商、资金方决定、付款证据、对账 |
| Financing（到期状态 maturityStatus） | NOT_DUE → DUE → OVERDUE | 营业日历、对账 |
| CreditReservation | RESERVED → FUNDED → PARTIALLY_RELEASED → RELEASED；RESERVED → CANCELLED | 融资结果、付款证据、对账 |
| PaymentInstruction | CREATED → DISPATCHED → ACKNOWLEDGED → EXECUTED / REJECTED / CANCELLED；UNKNOWN（可恢复）；EXECUTED 后的退回只记录证据（D-49） | Outbox、回执、查询、原子作废 |
| Financing（付款冻结 paymentHold） | false ↔ true | 退回或矛盾证据置 true；运营方处理异常后置 false（D-49） |
| AssignmentNotice | AVAILABLE → FETCHED → ACKNOWLEDGED；收款人更新另行记录 | EFSP 生成，买方拉取与确认（D-52） |
| BankTransaction | UNALLOCATED（导入时）→ PARTIALLY_ALLOCATED / FULLY_ALLOCATED | 导入（V1 只导入 CREDIT，D-71）、分配（D-47、D-48） |
| ExceptionCase | OPEN → RESOLVED / DISMISSED | 运营人员 |

## 2. 融资 · Financing

```mermaid
stateDiagram-v2
  [*] --> ACCEPTED: 接受有效报价：锁价 + 占用发票 + 预留额度（同一事务）
  ACCEPTED --> APPROVED: 资金方重新验证全部条件通过
  ACCEPTED --> REJECTED_BY_FUNDER: 任一条件不满足
  APPROVED --> PAYMENT_PENDING: 付款指令写入 Outbox
  PAYMENT_PENDING --> ACTIVE: 指令 EXECUTED（过账）
  PAYMENT_PENDING --> PAYMENT_FAILED: 指令 REJECTED 或 CANCELLED
  ACTIVE --> PARTIALLY_REPAID: 对账分配 < 未清偿
  ACTIVE --> CLOSED: 对账分配 = 未清偿
  PARTIALLY_REPAID --> CLOSED: 剩余部分对账完成
  REJECTED_BY_FUNDER --> [*]
  PAYMENT_FAILED --> [*]
  CLOSED --> [*]
```

| 转换 · Transition | 触发 / 证据 · Trigger | 前提 · Preconditions | 效果 · Effects |
|---|---|---|---|
| → ACCEPTED | 供应商 | 报价有效；资格检查通过；额度足够；发票无有效占用 | 锁定金额、定价版本、计划付款日，计算 executeBy（D-36）；生成 repaymentReference（D-37）；创建占用与额度预留（原子） |
| ACCEPTED → APPROVED | 资金方规则（V1 自动） | 重新验证：入驻有效、发票状态与付款承诺、期限、本融资的有效占用、额度预留有效（D-39） | 记录 FunderDecision 及各项检查结果 |
| ACCEPTED → REJECTED_BY_FUNDER | 资金方规则 | 任一项不满足 | 记录失败项；释放占用，额度 CANCELLED |
| APPROVED → PAYMENT_PENDING | 系统 | — | 生成付款指令（operationId、executeBy），与状态变更同事务写入 Outbox |
| PAYMENT_PENDING → ACTIVE | 指令 EXECUTED | — | 过账（05 Event 1）；额度 RESERVED → FUNDED；转让生效（D-34）；生成通知 AVAILABLE（D-52）；发票 → FINANCED |
| PAYMENT_PENDING → PAYMENT_FAILED | 指令 REJECTED 或 CANCELLED | — | 释放占用，额度 CANCELLED；发票回到 OPEN，可重新融资（D-43）；不过账 |
| ACTIVE / PARTIALLY_REPAID → PARTIALLY_REPAID / CLOSED | 回款分配（§8） | 分配金额 > 0；paymentHold = false | 两步过账的第 ② 步（05 Event 2/3）；按分配金额释放额度（§4）；未清偿 = 0 时 CLOSED 并归类贴现收益 |

### 2.1 到期状态 · Maturity status（D-41b）

只适用于已生效的融资（ACTIVE、PARTIALLY_REPAID）。与主状态独立：部分回款的融资也可能逾期。

| 转换 · Transition | 触发 · Trigger | 效果 · Effects |
|---|---|---|
| NOT_DUE → DUE | 每日到期任务：到达到期日（营业日调整后） | 等待回款流水；**宽限期内不生成异常件**（流水可能尚未导入，D-25） |
| DUE → OVERDUE | 到期日 + graceBusinessDays 个营业日后仍有未清偿 | 异常件（类型 REPAYMENT_OVERDUE），涵盖买方错付给供应商等情形；系统不追款（D-40） |
| 任一 → （结束） | 融资 CLOSED | — |

## 3. 付款指令 · Payment instruction

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> DISPATCHED: Outbox 已发布到 Kafka
  DISPATCHED --> ACKNOWLEDGED: 回执：已受理
  DISPATCHED --> EXECUTED: 回执：已执行
  DISPATCHED --> REJECTED: 回执：已拒绝
  ACKNOWLEDGED --> EXECUTED: 回执：已执行
  ACKNOWLEDGED --> REJECTED: 回执：已拒绝
  DISPATCHED --> UNKNOWN: 超时无回执
  ACKNOWLEDGED --> UNKNOWN: 超时无最终回执
  UNKNOWN --> EXECUTED: 查询：已执行
  UNKNOWN --> REJECTED: 查询：已拒绝
  DISPATCHED --> CANCELLED: 原子作废已确认
  CREATED --> ACKNOWLEDGED: 回执先于发布标记到达
  CREATED --> EXECUTED: 回执先于发布标记到达
  CREATED --> REJECTED: 回执先于发布标记到达
  ACKNOWLEDGED --> CANCELLED: 原子作废已确认
  UNKNOWN --> CANCELLED: 原子作废已确认
  EXECUTED --> [*]
  REJECTED --> [*]
  CANCELLED --> [*]
```

| 规则 · Rule | 说明 · Detail | 依据 |
|---|---|---|
| 状态只前进 · Monotonic | CREATED < DISPATCHED < ACKNOWLEDGED < 终态；UNKNOWN 可回到任一终态；晚到的低级回执只记录不回退。回执可能先于 DISPATCHED 标记到达，CREATED 可直接前进到更高状态；标记 DISPATCHED 只在仍为 CREATED 时生效（D-72） | I-06 |
| 终态互斥 · Exclusive finals | EXECUTED、REJECTED、CANCELLED 互斥；终态后收到矛盾回执 → 异常件 | D-35 |
| 执行截止 · Execute-by | 资金方不得在 executeBy 之后**开始**执行，截止前已开始的可以在之后完成。到达 executeBy 仍无终态 → EFSP 调用 `cancelIfNotExecuted` | D-36、D-55 |
| 原子作废 · Atomic cancel | 资金方保证作废与执行互斥且持久化：返回 CANCELLED（之后同 ID 一律不执行）、EXECUTED，或 UNKNOWN（保持现状） | D-33，O-09 |
| NOT_FOUND 不是失败 · Not-found ≠ failure | 查询返回“未找到”时保持 UNKNOWN；只能通过原子作废得到 CANCELLED | D-33 |
| 不重定价、不重付 · No repricing or re-payment | 结果未知期间不改价格，不为同一融资生成新指令 | D-36 |
| 放款结果未知的升级 · Escalation（D-41a） | 作废返回 UNKNOWN 或查询多次失败 → 异常件 DISBURSEMENT_UNKNOWN；到发票到期日仍未知 → 异常件升级。额度与占用全程保持 | D-41 |
| 重复回执 · Duplicates | 按 messageId 去重；过账按来源键去重（05 §5 第 3 条） | I-10 |
| 退回 · Return | V1：保存退回证据，指令状态不变，融资 paymentHold = true，异常件 PAYMENT_RETURNED；不冲正、不重付。完整流程 P2 | D-49 |

## 4. 额度预留 · Credit reservation（D-32）

| 状态 · State | 计入 · Counts as | 进入条件 · Entered when |
|---|---|---|
| RESERVED | 预留敞口 | 供应商接受报价 |
| FUNDED | 已融资敞口（金额 = 未清偿面值） | 付款指令 EXECUTED |
| PARTIALLY_RELEASED | 已融资敞口（剩余部分） | 部分回款对账分配 |
| RELEASED | 0 | 全部回款对账分配，融资 CLOSED |
| CANCELLED | 0 | 融资 REJECTED_BY_FUNDER 或 PAYMENT_FAILED |

**有效占用 = 预留敞口 + 已融资敞口**，同一预留只计入其中一项。可用额度 = 上限 − 有效占用。

| 事件 · Event（上限 €5,000,000） | 预留状态 | 可用额度变化 |
|---|---|---|
| 接受 €100,000 发票 | RESERVED | −100,000 |
| 付款 EXECUTED | FUNDED | 不变（预留转为已融资） |
| 付款 REJECTED / CANCELLED | CANCELLED | +100,000 |
| 放款结果未知 | 不变 | 不变 |
| 回款 €60,000 对账完成 | PARTIALLY_RELEASED | +60,000（仍占 40,000） |
| 剩余 €40,000 对账完成 | RELEASED | +40,000 |

这是 **EFSP V1 的额度政策**，不是欧洲资金方的统一规则。

## 5. 失败与未确认的处理 · Failure and unconfirmed handling

| 情况 · Case | 融资 | 占用 | 额度 | 过账 | 异常件 | 层级 |
|---|---|---|---|---|---|---|
| 资金方决定时条件不满足 | REJECTED_BY_FUNDER | 释放 | CANCELLED | 无 | 无（记录失败项） | P0 |
| 付款被资金方拒绝（REJECTED） | PAYMENT_FAILED | 释放 | CANCELLED | 无 | 无 | P0 |
| 超过执行截止，原子作废成功（CANCELLED） | PAYMENT_FAILED | 释放 | CANCELLED | 无 | 无 | P0 |
| 放款结果未知（D-41a） | 保持 PAYMENT_PENDING | 保持 | 保持 | 无 | 作废返回 UNKNOWN 或查询多次失败时生成；到期日仍未知时升级 | P0 |
| 回款未确认，宽限期内（D-41b） | 不变，maturityStatus = DUE | — | 保持 | 无 | 无 | P0 |
| 回款未确认，超过宽限期（含买方错付）（D-40） | 不变，maturityStatus = OVERDUE | — | 保持 | 无 | REPAYMENT_OVERDUE | P1 |
| 付款执行后被退回（V1 降级处理） | 主状态不变，paymentHold = true；冻结自动分配、结清、额度变动、通知、重新融资 | 保持 | 保持 | 无（冲正属 P2） | PAYMENT_RETURNED | P1 |
| 收款人核验不匹配 | 付款前暂停 | 保持 | 保持 | 无 | 有 | P2 |

English: a timeout or `NOT_FOUND` is never a failure; credit and encumbrance stay until the funder returns `REJECTED` or confirms `CANCELLED` atomically.

## 6. 发票 · Invoice

| 转换 · Transition | 触发 · Trigger |
|---|---|
| → OPEN | 买方送入，校验通过 |
| OPEN → IN_FINANCING | 融资 ACCEPTED |
| IN_FINANCING → OPEN | 融资 REJECTED_BY_FUNDER 或 PAYMENT_FAILED。可重新融资，但须重新通过全部资格与期限检查（D-43） |
| IN_FINANCING → FINANCED | 融资 ACTIVE |
| FINANCED → CLOSED | 融资 CLOSED |
| OPEN → WITHDRAWN | 买方撤回（P1，D-44） |
| OPEN → MATURED_UNFINANCED | 每日到期任务：已到期且从未融资（D-46） |

IN_FINANCING 的发票到期时不转 MATURED_UNFINANCED；放款结果仍未知按 §3 升级处理。

## 7. 转让通知 · Assignment notice（D-38）

| 事实 · Fact | 状态或字段 · State / field | 规则 · Rule |
|---|---|---|
| 转让生效 | Assignment.effectiveAt | 付款 EXECUTED 时记录（D-34，V1 合同假设） |
| 通知可获取 | AVAILABLE | 与融资 ACTIVE 同一事务生成，内容含 repaymentReference 与新收款人；不存在“发送失败” |
| 买方获取 | FETCHED（firstFetchedAt、fetchCount） | 买方经认证拉取；辅助证据。响应途中断网时买方可重复获取，内容不变 |
| 买方确认 | ACKNOWLEDGED（buyerAcknowledgedAt） | V1 的主要交付证据；运营证据，不是法律生效条件 |
| 收款人更新 | payeeUpdatedAt | 买方确认已在 ERP 中把收款人改为资金方 |
| 到期前检查 | — | 到期前 noticeLeadBusinessDays 仍未确认或未更新收款人 → 异常件 NOTICE_NOT_CONFIRMED（P1） |

**事实相互独立 · Independent facts**：获取、确认、收款人更新可以按任意顺序到达，各自保存；任何一项都不推定另一项（例如买方确认不推定已更新收款人；获取不推定已确认）。补来的事实照常记录，已打开的异常件由运营方关闭。付款冻结期间暂停通知流程（D-49）。

## 8. 报价、对账与异常件 · Quote, reconciliation, exceptions

| 对象 | 规则 · Rule |
|---|---|
| Quote | 计划付款日 = 报价生成日的下一个营业日；贴息天数 = `adjustedDueDate` − 计划付款日（V1 简化，不建模 PSP 截止时间）。期限检查（D-72）：`executeByDate` = `BusinessCalendar.addBusinessDays(plannedPaymentDate, executionWindowBusinessDays)`（Europe/Amsterdam 业务日）；`adjustedDueDate` = 到期日按 F-23 顺延后的营业日；要求 `businessDaysBetween(executeByDate, adjustedDueDate) > noticeLeadBusinessDays`，且剩余期限在 `minTenorDays`–`maxTenorDays` 之内。报价、接受、资金方决定三处都检查，决定时用已锁定的 `plannedPaymentDate`。有效期内可接受；过期 → EXPIRED；同一发票出新报价时旧报价 → SUPERSEDED；接受后价格锁定在融资上（D-36） |
| BankTransaction | 见下方“回款三次判断” |
| ExceptionCase | OPEN → RESOLVED（已处理）/ DISMISSED（确认无需处理）；同一对象同一类型同时最多一个 OPEN 异常件，重复触发只追加记录；处理动作写审计 |

### 8.1 回款三次判断 · Three repayment judgments（D-47、D-48）

```
流水导入 ──① 现金入账（每笔一次）──▶ 待分配
   │
   ├─ 归属：回款参考号唯一命中一笔融资？
   │     否 → 留在待分配，异常件 REPAYMENT_UNMATCHED
   │     是 ↓
   ├─ 核销：分配金额 = min(流水剩余未分配, 融资未清偿) ──② 转入已购应收
   │     流水仍有剩余 → 留在待分配，异常件 REPAYMENT_EXCESS
   │
   └─ 结清：融资未清偿 = 0？
         是 → CLOSED，额度 RELEASED
         否 → PARTIALLY_REPAID，异常件 REPAYMENT_PARTIAL，按到期状态继续跟踪
```

| 流水状态 · Line status | 含义 · Meaning |
|---|---|
| UNALLOCATED | 已入账，尚无任何分配 |
| PARTIALLY_ALLOCATED | 已分配一部分，剩余仍在待分配 |
| FULLY_ALLOCATED | 全部分配完毕 |

参考号正确、金额不足是合法的部分核销，不是匹配失败（D-48）。融资 paymentHold = true 时不自动分配，款项留在待分配并生成异常件（D-49）。

