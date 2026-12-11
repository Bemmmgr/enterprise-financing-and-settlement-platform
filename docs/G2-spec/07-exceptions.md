# 07 异常矩阵 · Exception Matrix

> **状态 · Status**：见 [README](README.md) ｜ 每条要么自动处理，要么进入异常队列；不允许静默忽略。
> Every case is handled automatically or routed to the exception queue; nothing is silently dropped.
> 编号 `X-xx` 供测试与演示引用。状态与处理规则以 [04](04-lifecycles.md) 为准，本文只写结论并引用。

异常件类型 · Exception types：`DISBURSEMENT_UNKNOWN` · `CONFLICTING_REPORT` · `UNKNOWN_OPERATION` · `NOTICE_NOT_CONFIRMED` · `REPAYMENT_PARTIAL` · `REPAYMENT_EXCESS` · `REPAYMENT_UNMATCHED` · `REPAYMENT_OVERDUE` · `PAYMENT_RETURNED`（识别与冻结 P1，冲正 P2）· `VOP_MISMATCH`（P2）

---

## A. 数据输入 · Input

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-01 | 同一批次（相同幂等键）提交两次 | 返回第一次的结果 | F-11 | P0 |
| X-02 | 发票号重复（批内或跨批） | 拒绝该行，其余照常 | F-12 | P0 |
| X-03 | 供应商未入驻 | 导入，但不可融资 | F-20 | P0 |
| X-04 | 金额 ≤ 0、币种非 EUR、到期日已过或超最长期限 | 拒绝并给出原因 | F-13 | P0 |
| X-05 | 批量中部分行出错 | 正确行入库，错误行逐行报告 | F-14 | P1 |
| X-06 | 买方修改已占用发票 | 拒绝（更正流程 P2） | I-15 | P0 |
| X-07 | 买方撤回已占用发票 | 拒绝 | F-16, D-44 | P1 |

## B. 资格、报价与资金方决定 · Eligibility, pricing, funder decision

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-10 | 接受时报价已过期 | 拒绝，提示重新报价 | I-14 | P0 |
| X-11 | 接受后定价版本更新 | 不影响已锁定的金额 | I-14, D-36 | P0 |
| X-12 | 距到期不足最短期限，或最晚放款日到到期日不足通知检查余量 | 不可融资 | F-20, D-72 | P0 |
| X-13 | 计划付款日、executeBy 跨越周末或 TARGET 关闭日 | 按营业日计算 | F-23, I-18 | P0 |
| X-16 | 到期日落在非营业日 | 顺延到下一营业日，贴息天数随之变化 | F-24, I-18 | P1 |
| X-14 | 接受之后、决定之前条件失效（供应商暂停、承诺缺失、占用或预留不一致） | REJECTED_BY_FUNDER，记录失败项，释放占用与额度 | I-19, D-39 | P0 |
| X-15 | 失败后供应商重新接受同一发票 | 仅当旧付款已最终 REJECTED / CANCELLED；重新通过全部资格与期限检查（已到期或不足最短期限的不可融资）；新报价、新融资、新 operationId | D-43, I-02 | P0 |
| X-17 | 旧付款仍为 UNKNOWN 时尝试重新融资 | 拒绝（发票仍有有效占用） | I-01, I-02 | P0 |

## C. 并发 · Concurrency

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-20 | 同一报价被重复提交接受 | 只产生一笔融资 | I-01, I-02 | P0 |
| X-21 | 多张发票同时接受，额度只够部分 | 有效占用不超限，多出的被拒 | I-03 | P0 |
| X-22 | 买方撤回与供应商接受同时发生 | 只有一个成功，另一个得到明确原因 | I-01 | P1 |
| X-23 | 额度释放与新的接受同时发生（例：一笔融资刚好全额结清，另一笔正在占用释放出来的额度） | 不丢失、不重复释放、不超限；G4 用真实数据库并发测试 | I-03, I-04 | P1 |

## D. 放款 · Disbursement（放款结果未知 = D-41a）

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-30 | 超时无回执 | UNKNOWN；查询；不重定价、不重付 | 04 §3, I-05 | P0 |
| X-31 | 资金方明确拒绝 | REJECTED → PAYMENT_FAILED | 04 §5, D-35 | P0 |
| X-32 | 重复回执 | 去重；不重复过账 | I-06, I-10 | P0 |
| X-33 | 回执乱序 | 状态不回退；晚到回执只记录 | I-06 | P0 |
| X-34 | 终态后收到矛盾回执 | 异常件 CONFLICTING_REPORT | I-06 | P0 |
| X-35 | 回执中的 operationId 不存在 | 异常件 UNKNOWN_OPERATION | — | P1 |
| X-36 | Funder Simulator 宕机 | 指令留在 Outbox / Kafka，恢复后继续 | I-08 | P0 |
| X-37 | Kafka 不可用 | Outbox 积压，恢复后补发 | I-08 | P0 |
| X-38 | 查询多次失败 | 保持 UNKNOWN 与占用；异常件 DISBURSEMENT_UNKNOWN | 04 §3 | P0 |
| X-39 | 付款执行后被退回 | V1：保存证据，paymentHold = true，冻结自动后续操作，异常件 PAYMENT_RETURNED；不冲正、不重付（完整流程 P2） | D-49, I-25 | P1 |
| X-40 | 收款人核验不匹配 | 付款前暂停，异常件 VOP_MISMATCH | O-08 | P2 |
| X-41 | 到达 executeBy 仍无终态 | 调用 `cancelIfNotExecuted`：CANCELLED / REJECTED → PAYMENT_FAILED；EXECUTED → 正常；IN_PROGRESS → 等待最终回执；无法取得结果 → 保持 UNKNOWN 并重试 | F-49, D-36, D-55 | P0 |
| X-42 | 原子作废返回 UNKNOWN | 保持现状；异常件 DISBURSEMENT_UNKNOWN | D-33 | P0 |
| X-43 | 作废请求与执行同时发生 | 恰好一方成功；EFSP 按返回结果推进 | I-05, O-09 | P0 |
| X-44 | 查询返回“未找到” | 保持 UNKNOWN；不视为失败 | D-33 | P0 |
| X-45 | 发票到期日仍为放款结果未知 | 异常件升级；发票保持 IN_FINANCING | 04 §6, D-41 | P0 |

## E. 转让与通知 · Assignment and notice

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-46 | 买方获取通知时响应中断（已记 FETCHED，买方未收到） | 买方可重复获取，内容不变；交付以 ACKNOWLEDGED 为准 | 04 §7, D-52 | P0 |
| X-47 | 到期前 noticeLeadBusinessDays 仍未确认或未更新收款人 | 异常件 NOTICE_NOT_CONFIRMED | F-37, D-38 | P1 |
| X-48 | 买方确认了通知，但未确认收款人更新 | 同 X-47；确认不视为法律生效条件 | D-38 | P1 |

## F. 到期 · Maturity（回款未确认 = D-41b）

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-50 | 每日到期任务执行两次 | 结果相同 | F-70 | P0 |
| X-51 | 到期日已到、流水尚未导入 | maturityStatus = DUE；宽限期内不生成异常件 | 04 §2.1, I-22 | P0 |
| X-52 | 宽限期后仍有未清偿 | OVERDUE + 异常件 REPAYMENT_OVERDUE；额度保持 | F-71, D-40 | P1 |
| X-53 | 买方错付给供应商 | 表现为 X-52；运营方线下处理，系统不追款 | D-40 | P1 |
| X-54 | 业务日期跨日（服务器 UTC） | 按 Europe/Amsterdam 计算 | I-18 | P1 |

## G. 回款与对账 · Repayment and reconciliation（三次判断见 04 §8.1）

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-60 | 参考号命中，金额 = 未清偿 | 现金入账 → 全额分配 → CLOSED，额度 RELEASED | F-61, D-48 | P0 |
| X-61 | 参考号命中，金额不足（€60,000） | 现金入账 → 分配 €60,000 → PARTIALLY_REPAID，释放 €60,000；异常件 REPAYMENT_PARTIAL | I-12, I-24, D-48 | P0 |
| X-62 | 参考号命中，金额多于未清偿 | 分配未清偿部分；剩余留在待分配；异常件 REPAYMENT_EXCESS | F-66, I-13 | P1 |
| X-63 | 一笔流水覆盖多笔融资 | 按参考号拆成多次分配；拆不开的留在待分配 + 异常件 | F-65, I-24 | P1 |
| X-64 | 无参考号或参考号无对应融资 | 现金入账，留在待分配；异常件 REPAYMENT_UNMATCHED | F-62, D-37 | P0 |
| X-65 | 金额舍入 | BigDecimal，保留到分；舍入模式 G3 定 | D-29 | P0 |
| X-66 | 同一流水导入两次 | 按 (来源账户, externalId) 去重；不再确认现金 | I-23, D-47 | P0 |
| X-67 | 参考号属于已结清的融资 | 留在待分配 + 异常件 REPAYMENT_UNMATCHED | I-13 | P1 |
| X-68 | 融资处于付款冻结时收到回款 | 现金入账，不自动分配；留在待分配 + 异常件 | D-49, I-25 | P1 |
| X-69 | 不同来源账户出现相同 externalId | 视为两笔不同流水 | D-47 | P0 |
| X-70 | 运营方事后确认待分配款项的归属 | 只做第 ② 步分配，不再确认现金；通过 P1 最小人工分配接口（F-67，D-71） | I-23, I-24 | P1 |

## H. 状态 · State

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-71 | 对已付款的融资请求撤销 | 拒绝（非法转换） | 04 §2 | P0 |

## I. 权限 · Authorization

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-80 | 供应商用他人发票 ID 调用接口 | 404 | I-16, A-3 | P0 |
| X-81 | 资金方访问不属于自己的项目 | 拒绝 | I-16 | P0 |
| X-82 | 买方尝试替供应商接受报价 | 拒绝 | A-5 | P0 |
| X-83 | 请求参数伪造机构 ID | 以令牌中的机构为准 | A-1 | P0 |

## J. 恢复 · Recovery

| # | 场景 · Case | 处理 · Handling | 关联 · Refs | 层级 |
|---|---|---|---|---|
| X-90 | 服务在处理途中重启 | 状态可恢复，无半完成业务 | I-08 | P0 |
| X-91 | 消费者重新消费历史消息 | 结果不变 | I-10 | P1 |
| X-92 | 发现记错账 | 冲正分录 | I-11, F-52 | P1 |
