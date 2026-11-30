# 02 角色与授权 · Roles and Authorization

> **状态 · Status**：见 [README](README.md)

---

## 1. 参与方与系统 · Parties and systems

| 参与方 · Party | 在 EFSP 中 · In EFSP | 在 EFSP 之外 · Outside EFSP |
|---|---|---|
| 买方 · Buyer | 送入已批准发票；确认收到转让通知、确认收款人已更新；查看到期应付 | 自己的 ERP、内部审批、收款人更新、实际付款（经其银行） |
| 供应商 · Supplier | 查看可融资发票与报价；接受融资；查看到账 | 签 RPA；自己的银行账户 |
| 资金方 · Funder | 查看敞口与融资；（P2）人工审批 | 签 PSA / RPA；信用政策；实际付款与收款（由 Funder Simulator 代表） |
| 平台运营方 · Operator | 对账、处理异常、查看全部 | 不出资、不经手资金 |
| 银行 · Bank | — | 执行转账、提供回执与流水。V1 中付款回执与资金方账户流水都由 Funder Simulator 模拟，不是独立的银行验证（D-42） |

## 2. 责任矩阵 · Responsibility matrix

谁做决定、谁拥有权威数据、出错时谁负责。
Who decides, who owns the authoritative data, who is accountable.

| 业务事项 · Matter | 决定者 · Decides | 权威数据在哪 · System of record | EFSP 的职责 · EFSP's role |
|---|---|---|---|
| 发票是否真实、是否批准 | 买方 | 买方 ERP | 保存买方送入的副本与批准证据；不修改 |
| 买方的付款承诺 | 买方（按 PSA） | EFSP 中的承诺记录 | 记录承诺内容、时间、版本 |
| 发票能否融资 | 项目规则（资金方与买方约定） | EFSP | 执行资格规则 |
| 融资价格 | 资金方（定价参数） | EFSP（报价及版本） | 计算并保存可复现的报价 |
| 是否提前收款 | 供应商 | EFSP | 记录接受行为 |
| 是否购买这张发票 | 资金方 | EFSP（资金方决定记录） | V1 按资金方预设规则自动执行 |
| 额度上限 | 资金方 | EFSP（额度配置） | 原子占用和释放，绝不超限 |
| 额度实时占用 | — | **EFSP**（权威） | 唯一来源；读模型只用于展示 |
| 付款执行 | 资金方 / 其银行 | 资金方系统（Funder Simulator） | 发出指令、跟踪状态、查询恢复；不判断“应该付了” |
| 超过执行截止后的作废 | 资金方（原子判断作废或已执行） | 资金方系统 | 到期发起 `cancelIfNotExecuted`，按返回结果推进（D-36） |
| 付款是否发生 | — | 资金方回执 + 银行流水 | 以外部证据为准记录 |
| 转让何时生效 | 合同（V1 假设：付款执行时）| EFSP（转让记录） | 按 D-34 记录生效时点；不据此作法律结论 |
| 转让通知 | EFSP 发布，买方拉取 | EFSP（通知与获取、确认记录） | 生效时生成通知；记录买方的获取与确认（D-38、D-52） |
| 买方确认与收款人更新 | 买方 | 买方 ERP；EFSP 保存买方的确认 | 记录确认时间；到期前未完成 → 异常件（P1）；确认不等于法律生效 |
| 回款参考号 | EFSP 生成 | EFSP | 每笔融资唯一，随通知发出（D-37） |
| 回款是否到账、对不对 | — | 资金方账户流水（V1 由 Funder Simulator 模拟） | 导入、对账；差异进入异常队列 |
| 异常处理 | 平台运营方（V1） | EFSP（异常件） | 记录处理过程与结论 |
| 付款冻结的设置与解除 | 系统设置；平台运营方解除 | EFSP（融资的 paymentHold 与异常件） | 退回或矛盾证据出现时自动冻结；运营方处理后解除（D-49） |
| 逾期或错付后的追收 | 资金方 | 资金方 | 只做逾期状态与异常件（D-40） |

## 3. 权限矩阵 · Permission matrix

图例 · Legend：✅ 可以 · allowed ｜ 👁 只读 · read-only ｜ 🔒 仅本机构相关的数据 · own scope only ｜ — 不可以 · denied

| 操作 · Action | 买方 Buyer | 供应商 Supplier | 资金方 Funder | 运营 Operator |
|---|---|---|---|---|
| 查看项目参数 · View program | 👁🔒 | 👁🔒（与自己相关的部分） | 👁🔒 | 👁 |
| 送入 / 批量导入发票 · Submit invoices | ✅🔒 | — | — | — |
| 撤回未占用发票（P1）· Withdraw invoice | ✅🔒 | — | — | — |
| 确认收到通知、确认收款人已更新 · Acknowledge notice, confirm payee | ✅🔒 | — | — | — |
| 查看发票 · View invoices | 👁🔒（自己是买方的） | 👁🔒（自己是供应商的） | 👁🔒（本项目内已融资的） | 👁 |
| 查看报价 · View quote | — | ✅🔒 | 👁🔒 | 👁 |
| 接受报价 · Accept quote | — | ✅🔒 | — | — |
| 资金方决定（P2 人工）· Funder decision | — | — | ✅🔒 | — |
| 查看融资与付款状态 · View financing and payment | 👁🔒（到期应付、收款人、回款参考号） | 👁🔒 | 👁🔒 | 👁 |
| 查看额度与敞口 · View limit and exposure | 👁🔒（总额与已用） | — | 👁🔒 | 👁 |
| 查看资金记录 · View financial records | — | 👁🔒（自己的付款） | 👁🔒 | 👁 |
| 导入银行流水 · Import statements | — | — | — | ✅ |
| 处理异常件 · Resolve exceptions | — | — | 👁🔒 | ✅ |
| 查看审计记录 · View audit trail | — | — | — | 👁 |

**设计选择（假设）**：买方看不到供应商的贴现费。现实中这取决于项目约定，V1 按“融资成本是供应商与资金方之间的事”处理。

## 4. 授权规则 · Authorization rules

| # | 规则 · Rule |
|---|---|
| A-1 | 每个请求都带有真实身份令牌；角色和所属机构从令牌得出，不信任请求参数中的机构 ID |
| A-2 | 所有查询按机构范围过滤（租户隔离），在后端完成 |
| A-3 | 资源级检查：通过 ID 访问资源时，验证当前机构与资源的关系（防止越权读取 IDOR） |
| A-4 | 越权访问返回“不存在”（404），不泄露资源是否存在 |
| A-5 | 写操作检查角色 + 资源归属 + 状态前提，三者都满足才执行 |
| A-6 | 系统内部操作（定时任务、消费者）使用系统身份，并写入审计记录 |
| A-7 | 演示用的角色切换 = 切换到另一个预置用户重新登录（D-14） |

## 5. 演示用户 · Demo users

| 用户 · User | 机构 · Org | 角色 · Role |
|---|---|---|
| anna@hollandia.example | Hollandia Distribution | BUYER |
| piotr@polsteel.example | Polsteel | SUPPLIER |
| lena@baltic-coils.example | Baltic Coils（第二个供应商，用于隔离演示） | SUPPLIER |
| mark@northbank.example | Northbank | FUNDER |
| ops@efsp.example | EFSP | OPERATOR |
