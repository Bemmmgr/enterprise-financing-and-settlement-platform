# 01 范围与功能矩阵 · Scope and Feature Matrix

> **状态 · Status**：见 [README](README.md) ｜ 层级定义见 [00-charter.md §5](../00-charter.md)

V1 完成线 = P0 + P1 · V1 done = P0 + P1。功能编号 `F-xx` 供测试、ADR 和演示脚本引用；每条功能注明依据的决策 `D-xx`（见 [decisions.md](../decisions.md)）。

---

## 1. 功能矩阵 · Feature matrix

### 1.1 项目与参与方 · Program and participants

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-01 | 预置融资项目、机构、用户、额度、定价与时限参数 · Seeded program, orgs, users, limit, pricing and timing parameters | P0 | 种子数据；额度上限 V1 不可修改（D-45）；时限参数见 D-65 |
| F-02 | 供应商入驻记录 · Supplier enrollment | P0 | 只有入驻有效的供应商可融资 |
| F-03 | 项目只读视图 · Program read-only view | P1 | 各方查看自己可见的参数 |
| F-04 | 项目配置界面 · Program configuration UI | P2 | — |

### 1.2 发票接入 · Invoice intake

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-10 | 买方 API 单张送入已批准发票 · Submit an approved invoice | P0 | 分别记录内部批准与正式付款承诺（D-09） |
| F-11 | 批量导入 · Batch import | P0 | 同一幂等键只处理一次 |
| F-12 | 重复发票检测 · Duplicate detection | P0 | 买方 + 供应商 + 发票号唯一 |
| F-13 | 字段校验 · Field validation | P0 | 金额、币种、到期日、期限 |
| F-14 | 批量部分失败报告 · Partial failure report | P1 | 正确行入库，错误行逐行说明 |
| F-15 | 发票更正流程 · Correction flow | P2 | P0 只拒绝修改已占用发票 |
| F-16 | 买方撤回未占用发票 · Withdraw an unencumbered invoice | P1 | 已占用的拒绝（D-44） |

### 1.3 资格与报价 · Eligibility and pricing

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-20 | 资格规则 · Eligibility rules | P0 | 入驻有效、有正式付款承诺、无有效占用、未付款、期限在范围内（含通知检查余量，D-72）、未过陈旧期 |
| F-21 | 报价计算 · Quote calculation | P0 | ACT/360，BigDecimal，保留到分 |
| F-22 | 报价有效期、定价版本与接受时锁价 · Quote validity, pricing version, price lock on acceptance | P0 | 接受时锁定金额、版本与计划付款日（D-23、D-36） |
| F-23 | 基础营业日计算 · Basic business-day arithmetic | P0 | 周末 + TARGET 关闭日；下一个营业日、加 N 个营业日；到期日落在非营业日时顺延为 `adjustedDueDate`，贴息天数按它计算；计划付款日与 executeBy 依赖它（D-28、D-72） |
| F-24 | 营业日日历展示 · Calendar display | P1 | 在界面上展示营业日与顺延结果；顺延计算本身已并入 F-23（D-72） |

### 1.4 融资 · Financing

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-30 | 供应商接受单张报价 · Accept a single quote | P0 | 权威资格检查 + 原子预留额度 + 锁定发票（D-20、D-24）；失败后可重新融资，须重新通过全部检查（D-43） |
| F-31 | 批量接受 · Batch accept | P0 | 逐笔处理，额度不足的逐笔拒绝（D-21） |
| F-32 | 资金方自动决定（重新验证全部关键条件）· Rule-based funder decision with full re-validation | P0 | D-22、D-39 |
| F-33 | 转让与通知证据 · Assignment and notice evidence | P0 | 分别记录转让生效、通知可获取、买方获取、买方确认、收款人更新；买方拉取（D-34、D-38、D-52） |
| F-34 | 付款前撤销 · Cancel before payment | P2 | — |
| F-35 | 资金方人工审批 · Manual funder approval | P2 | — |
| F-36 | 回款参考号 · Repayment reference | P0 | 每笔融资唯一，随通知发给买方（D-37） |
| F-37 | 通知未确认 / 收款人未更新的到期前异常 · Pre-maturity notice exception | P1 | D-38 |

### 1.5 付款 · Payment

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-40 | 生成付款指令（稳定 operationId、执行截止 executeBy）· Create payment instruction | P0 | D-15、D-36 |
| F-41 | Outbox → Kafka → Funder Simulator · Reliable instruction delivery | P0 | D-12 |
| F-42 | 回执幂等处理 · Idempotent receipt handling | P0 | 重复、乱序回执 |
| F-43 | 结果未知的查询恢复 · Unknown-outcome recovery | P0 | 查询；超窗或到发票到期日仍未知 → 异常件（D-41a） |
| F-44 | 付款最终未执行的处理 · Handling definitive non-execution | P0 | REJECTED 或 CANCELLED（D-33、D-35） |
| F-45 | 付款尝试历史 · Payment attempt history | P1 | 交易详情页展示 |
| F-46 | Funder Simulator 故障注入 · Fault injection | P0 | 超时、拒绝、重复/乱序回执、查询未找到、作废与执行竞态、超窗；退回（P1） |
| F-47 | 付款后退回 · Return after settlement | P1 / P2 | P1：保存证据、paymentHold、异常件、冻结自动操作（D-49）；P2：冲正与重付流程 |
| F-48 | 收款人核验不匹配 · VoP mismatch | P2 | O-08 |
| F-49 | 执行窗口与超窗作废 · Execution window and expiry cancellation | P0 | 超过 executeBy 未执行 → `cancelIfNotExecuted`（D-36） |

### 1.6 资金记录 · Financial records

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-50 | 不可变复式运营子账 · Append-only operational subledger | P0 | 资金方项目视角，非正式会计总账（D-31） |
| F-51 | 余额由分录推导 · Balances derived from postings | P0 | 每笔融资的未清偿面值可单独推导（O-10） |
| F-52 | 更正用冲正分录 · Corrections by reversal | P1 | 不修改原分录 |

### 1.7 回款、对账与结清 · Repayment, reconciliation, closure

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-60 | 导入资金方账户流水并确认现金 · Import statement lines and recognise cash | P0 | 由 Funder Simulator 模拟（D-42）；按 (来源账户, externalId) 去重；每笔流水现金只确认一次（D-47 ①） |
| F-61 | 自动归属与核销 · Auto attribution and allocation | P0 | 参考号确定归属，金额决定核销多少、是否结清（D-37、D-48、D-47 ②） |
| F-62 | 部分核销、无法归属进入异常队列 · Partial / unattributed to exception queue | P0 | 无法归属的款项留在待分配 |
| F-63 | 对账后结清并释放额度 · Close and release credit | P0 | D-32 |
| F-64 | 部分回款的界面展示 · Partial repayment UI | P1 | 处理逻辑属于 P0（F-61、S-05、D-26） |
| F-65 | 一笔流水覆盖多张发票 · One line covering several financings | P1 | 按参考号拆分 |
| F-66 | 多付处理 · Overpayment | P1 | 多出部分留在待分配 + 异常件 |
| F-67 | 人工分配 · Manual allocation | P1 / P2 | P1：最小人工分配接口，运营从异常队列调用（X-70）；P2：完整人工分配工作台。人工分配同样只做第 ② 步（D-71） |

### 1.8 到期 · Maturity

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-70 | 每日到期任务（幂等）· Daily maturity job | P0 | 更新到期状态 NOT_DUE → DUE；发票 MATURED_UNFINANCED；不建预期回款对象（D-46） |
| F-71 | 宽限期与逾期 · Grace period and overdue | P1 | DUE → OVERDUE + 异常件，覆盖买方错付（D-40、D-41b） |
| F-72 | 到期提醒 · Maturity reminders | P2 | — |

### 1.9 权限、审计、运营 · Access, audit, operations

| # | 功能 · Feature | 层级 · Tier | 说明 · Notes |
|---|---|---|---|
| F-80 | 身份认证（预置用户，真实令牌）· Authentication | P0 | D-14 |
| F-81 | 租户与资源级授权 · Tenant and resource-level authorization | P0 | 权限矩阵见 02 |
| F-82 | 审计记录 · Audit trail | P0 | — |
| F-83 | 交易时间线（交易详情页）· Transaction timeline | P1 | 状态、付款尝试、转让与通知、分录、对账 |
| F-84 | 异常队列 · Exception queue | P0 | 异常类型见 07 |
| F-85 | 资金方额度与敞口视图 · Funder exposure view | P1 | 预留敞口、已融资敞口、可用额度 |
| F-86 | 基础可观测性 · Basic observability | P1 | 日志、指标、追踪 ID |
| F-87 | 敞口报表读模型 · Exposure reporting read model | P2 | 可从事件重建 |

## 2. 明确排除 · Explicit exclusions

| 排除项 · Excluded | 理由 · Reason | 去向 · Where |
|---|---|---|
| 多资金方、资金方竞价分配 | V1 纵向闭环优先 | 路线图 |
| 动态折扣、仓单质押、订单融资、多级流转 | 生命周期和资金规则不同（G1 R13） | 路线图 |
| 三单匹配、EN 16931 电子发票 | 匹配在买方系统完成 | 路线图（供应链叙事） |
| 供应商 KYC 与入驻流程 | 不产生 V1 要验证的工程问题 | 预置数据 |
| 商业争议、贷项通知 | 行业做法是在项目外处理（BAFT） | P2 更正流程 |
| 真实银行接入、即时支付、独立银行验证 | 资金方及其账户由 Funder Simulator 模拟（D-42） | 路线图（沙箱适配器） |
| 买方违约后的坏账核销、罚息、催收 | 资金方职责（D-45） | 只做逾期与异常件 |
| 运行中修改额度上限 | 额度为预置数据（D-45） | P2 |
| 多币种、税务、会计期间、正式会计政策 | 与核心工程问题无关（D-31） | 不做 |
| 用户注册、找回密码等账户管理 | 不是本项目要证明的能力（D-02） | 预置用户 |

## 3. P0 端到端场景 · P0 end-to-end scenarios

| # | 场景 · Scenario | 功能 · Features | 异常 · Exceptions |
|---|---|---|---|
| S-01 | 正常融资：送入发票 → 报价 → 接受 → 自动决定 → 付款执行 → 转让与通知 → 到期 → 全额回款 → 对账 → 结清 | F-10, F-20…F-23, F-30, F-32, F-33, F-36, F-40…F-42, F-50, F-60…F-63, F-70 | — |
| S-02 | 并发接受：额度只够部分发票，结果不超额 | F-30, F-31 | X-20, X-21 |
| S-03 | 付款超时 → 查询恢复 → 只有一笔付款、一组分录 | F-41…F-43 | X-30, X-32 |
| S-04 | 超过执行截止未执行 → 原子作废 → 融资失败、发票解锁、额度释放 → 可重新融资 | F-44, F-49, F-30 | X-41, X-43 |
| S-05 | 回款不足 → 部分对账 → 异常件 | F-60…F-62 | X-61 |
| S-06 | 越权访问被拒绝 | F-81 | X-80 |
