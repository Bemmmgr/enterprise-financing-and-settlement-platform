# 06 业务不变量 · Business Invariants

> **状态 · Status**：见 [README](README.md)
> 任何并发、重试、故障下都必须成立的规则。每条都要有归属领域和自动化测试；去掉对应机制时测试应失败。
> Rules that must hold under any concurrency, retry or failure. Each has an owner and an automated test that fails without its mechanism.

验证方式 · Verification：**U** 单元测试 · unit ｜ **C** 并发集成测试（真实数据库）· concurrency integration ｜ **F** 故障注入 · fault injection ｜ **P** 属性测试 · property-based ｜ **A** 授权测试 · authorization

---

| # | 不变量 · Invariant | 为什么 · Why | 归属 · Owner | 验证 · Verify | 层级 |
|---|---|---|---|---|---|
| I-01 | 一张发票同时最多一个有效占用 · At most one active encumbrance per invoice | 防重复融资（G1 H1） | Receivables | C | P0 |
| I-02 | 一张发票同时最多一笔有效融资；新融资只能在上一笔以最终证据结束后建立，并重新通过全部检查 · At most one active financing; refinancing only after definitive termination and full re-check | 防重复融资；D-43 | Financing | C, U | P0 |
| I-03 | 预留敞口 + 已融资敞口 ≤ 额度上限 · Reserved + funded exposure ≤ limit | 资金方风险上限（D-32） | Credit | C | P0 |
| I-04 | 释放总额 ≤ 原始面值；只允许经对账回款或最终未执行的取消释放；预留转换为敞口不得重复占用 · Released ≤ reserved | 防止额度凭空增加 | Credit | U, C | P0 |
| I-05 | V1 一笔融资只允许一个经济付款 ID；资金方对该 ID 至多执行一次，作废与执行原子互斥，executeBy 之后不开始执行（D-55）· One economic payment per financing; cancel and execute are mutually exclusive; nothing starts after executeBy | 重复付款事后很难追回（EPC 撤回规则） | Payment + Funder Simulator | F（含作废/执行竞态测试） | P0 |
| I-06 | 付款状态只前进；EXECUTED、REJECTED、CANCELLED 互斥 · Payment status is monotonic; finals are exclusive | 乱序、重复回执 | Payment | U, F | P0 |
| I-07 | 没有 EXECUTED，融资不能 ACTIVE；没有 REJECTED 或 CANCELLED，不能 PAYMENT_FAILED；没有对账分配，不能结清 · No ACTIVE without EXECUTED, no PAYMENT_FAILED without REJECTED/CANCELLED, no CLOSED without allocation | 不宣称未证实的资金变动，也不宣称未证实的“没付” | Financing | U, F | P0 |
| I-08 | 付款指令与触发它的状态变更同时提交，或同时不提交 · Instruction and its state change commit together | 防止“决定了但指令丢了”或“指令发了但决定回滚” | Payment（Outbox） | F | P0 |
| I-09 | 每组运营分录借贷相等 · Every operational posting group balances | 分录内部一致性（不代表现实资金守恒） | Records | U, P | P0（05 方案 B） |
| I-10 | 同一来源键只入账一次 · One posting per source key | 重复回执、重放不重复记账 | Records | F | P0 |
| I-11 | 资金记录只追加，不修改不删除 · Records are append-only | 审计与追溯 | Records | U | P0 |
| I-12 | 融资的未清偿金额 = 已购应收余额 ≥ 0 · Outstanding = receivable balance ≥ 0 | 唯一真相来源（M-6） | Records + Financing | P | P0 |
| I-13 | 分配给一笔融资的累计金额 ≤ 其面值（不核销超过债权的金额）· Allocations to a financing ≤ its face value | 多付不能变成负的未清偿 | Reconciliation | U, C | P0 |
| I-14 | 只能接受有效期内的报价；接受后金额与定价版本锁定，之后不再重算 · Only valid quotes; terms locked on acceptance | 定价可解释（D-36） | Pricing + Financing | U | P0 |
| I-15 | 有效占用期间发票金额与到期日不可修改 · Encumbered invoices are immutable | 资金方的购买依据不能变 | Receivables | U | P0 |
| I-16 | 任何机构不能读取或修改其范围之外的资源 · No access outside tenant scope | B2B 数据隔离 | Identity | A | P0 |
| I-17 | 每次融资和付款状态变更都有审计记录 · Every state change is audited | 可追溯 | Operations | U | P0 |
| I-18 | 日期计算使用营业日历与 Europe/Amsterdam 时区 · Dates use business calendar and Amsterdam time | 到期日与贴息天数正确 | Pricing | U | P1 |
| I-19 | 资金方决定为 APPROVED 时，D-39 列出的每项条件在决定时刻都成立 · APPROVED only when all re-validated conditions hold | 接受与决定之间状态可能变化 | Financing | U | P0 |
| I-20 | 每笔 ACTIVE 融资都有转让生效记录与一条通知记录；买方确认不作为生效前提 · Every active financing has an assignment and a notice record | D-34、D-38 | Financing | U | P0 |
| I-21 | 回款参考号在全系统唯一，且只对应一笔融资 · Repayment references are unique | 自动匹配的前提（D-37） | Financing + Reconciliation | U, C | P0 |
| I-22 | 只有已生效、到期日已过的融资才能进入 DUE；OVERDUE 只在宽限期后且未清偿 > 0 时出现 · Maturity status follows the calendar and outstanding amount | 区分“未到期”“待确认”“逾期”（D-41b） | Financing | U | P0（DUE）/ P1（OVERDUE） |
| I-23 | 每笔外部流水只确认一次现金：同一 (来源账户, externalId) 不得产生第二组现金入账分录 · Cash is recognised once per (source account, externalId) | 实际收款不被记两次（D-47） | Reconciliation + Records | U, C, F | P0 |
| I-24 | 每笔流水：待分配余额 = 实收金额 − 分配之和 ≥ 0 · Unallocated = received − Σ allocations ≥ 0 per line | 同一笔钱不被分配两次 | Reconciliation | U, C, P | P0 |
| I-25 | paymentHold = true 的融资不发生自动分配、结清、额度变动、通知推进或重新融资 · No automatic follow-up while on payment hold | 已知资金异常不被自动掩盖（D-49） | Financing | U | P1 |

## 不变量 → 演示 · Invariants in the demo

| 演示 · Demo | 展示的不变量 · Shows |
|---|---|
| 并发接受（额度只够 3 张） | I-01, I-03 |
| 付款超时后查询恢复 | I-05, I-06, I-07, I-10 |
| 超过执行截止后原子作废、重新融资 | I-05, I-07, I-04, I-02 |
| 资金方服务宕机后恢复 | I-08 |
| 少付回款进入异常队列 | I-12, I-13, I-24 |
| 同一流水导入两次 | I-23 |
| 用另一供应商账号访问他人发票 | I-16 |
