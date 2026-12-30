# G4 进度 · Build Progress

> **规则（D-70）**：Now 持续覆盖；工作项表只改状态和 PR，保留历史；切片表持续累计。
> 只在三个时间点更新：W 项开始、需要跨会话交接（只改 Next）、W 项合并。进度修改随功能分支提交，合并时进入 main，不单独提交。
> 不写实现细节：原因在 PR，改动在 Git，测试结果在 CI。

## 当前 · Now

- **Slice**：G4.1
- **Current**：W-6a
- **Status**：Doing
- **PR**：[#7](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/7)
- **Next**：停点 1，亲写用户 JWT 签发及公钥验签测试。 / Checkpoint 1, implement user JWT issuance and test it with the public key.

状态 · Status：`Todo` 尚未确认范围 · `Doing` 已确认范围并开出 Draft PR · `Review` 待审查与合并 · `Done` 已合并。
切片“进行中”只表示阶段已启动，其中任何 W 项仍须先经 Prepare 确认才能开工。

## 工作项 · Work items

按执行顺序排列；范围与完成标志见 [G3 04 §6](../G3-architecture/04-verification.md)。W-12a / 12b / 12c 各自一个分支和 PR。学习模式在 Prepare 时确定，写在 PR 中。

| W | 内容 · Item | 状态 | PR |
|---|---|---|---|
| W-0 | 工作流基线（直接提交 main） | Done | — |
| W-1 | Gradle 多项目 | Done | [#1](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/1) |
| W-2 | docker-compose：PostgreSQL ×2 库（迁移与应用账号）、Kafka | Done | [#2](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/2) |
| W-3 | CI，并设为 main 的必需检查 | Done | [#3](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/3) |
| W-4 | 11 个模块包结构 + Modulith 校验 | Done | [#4](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/4) |
| W-5a | 一次性迁移任务框架、资金方库、W-2 权限断言迁入 Testcontainers | Done | [#5](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/5) |
| W-5b | 核心库表与约束、种子数据、授权、分录只追加（W-5 完成标志） | Done | [#6](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/6) |
| W-6a | 用户登录、JWT、租户过滤、发票只读接口 | Doing | [#7](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/7) |
| W-6b | 服务令牌签发、资金方认证与授权、公钥轮换 | Todo | — |
| W-12a | 前端：登录页 | Todo | — |
| W-7 | 发票与报价、BusinessCalendar、Idempotency-Key | Todo | — |
| W-8 | 链路 A：接受报价、占用、额度预留 | Todo | — |
| W-12b | 前端：送入发票、报价与接受 | Todo | — |
| W-13 | 契约：JSON Schema 与两侧契约测试 | Todo | — |
| W-9 | 链路 B：资金方决定、付款指令、Outbox 发布器 | Todo | — |
| W-10 | Funder Simulator（Kotlin）：执行、记账、回执 | Todo | — |
| W-11 | 核心消费回执 → 融资 ACTIVE | Todo | — |
| W-12c | 前端：交易详情 | Todo | — |
| W-14 | S-01 到 ACTIVE、S-06、G4.1 不变量测试 | Todo | — |

G4.1 验收通过后打标签 `g4.1-pass`，再在本表追加 G4.2 的工作项（从 W-15 起）。

## 跟踪项 · Follow-up

**W-3 C-1 · 外部依赖下载失败 / Dependency download failures**（Maven Central HTTP 429、`Resource missing`）

- 在 [PR #3](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/3) 记录合并后首次 main 构建的 Gradle 缓存写入结果。后续 PR 按提交、按 job 记录首次结果、缓存命中情况和重跑次数，下载失败时注明来源和错误。
- 若连续两个不同提交均因外部下载导致 Compose 首次运行失败，或连续两个不同提交的 Build 均命中缓存却仍因外部下载首次失败，由用户决定是否单独立项改进缓存。

Record the first main build's Gradle cache write in PR #3. For each subsequent PR commit, record each job's first result, cache hit or miss, rerun count and any download error with its source. Ask the owner to consider a separate caching task if two consecutive distinct commits both fail on the first Compose attempt due to downloads, or both fail on the first Build attempt due to downloads despite cache hits.

**[W-4 C-1](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/4) · 模块边界后续核对 / Module boundary follow-up**

- **W-6**：复核“当前主体”抽象。评估由 `shared` 声明只含用户 ID、机构 ID 和角色的接口，由 `identity` 实现，避免各业务模块直接依赖 `identity`。同时核对系统身份和服务令牌。
  Review whether `shared` should define a current principal interface limited to user ID, organization ID and roles, with `identity` providing the implementation. Check system identities and service tokens as well.
- **W-9**：收款户名来源已由 D-76 确定（入驻 `payoutName`，指令快照 `beneficiaryName`）。W-9 创建付款指令时验证取值路径与快照不随入驻变更。
  D-76 settles the payee name source (enrollment `payoutName`, snapshotted as `beneficiaryName`). In W-9, verify the lookup path and that the snapshot does not change when enrollment data changes.

**[W-5b P-10](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/6) · W-11 / I-09 账组借贷平衡 / Balanced posting groups**

W-11 补上借贷平衡的数据库延迟约束触发器。G4.1 收尾前验证平衡账组可提交，绕过过账接口直接写入的不平衡账组在提交时被数据库拒绝。

In W-11, add a deferred database constraint trigger for balanced posting groups. Before G4.1 closes, verify that a balanced group commits and that the database rejects an unbalanced group at commit even when a direct write bypasses the posting API.

**[W-5b C-1](https://github.com/Bemmmgr/enterprise-financing-and-settlement-platform/pull/6) · W-6 / W-7 测试夹具复用 / Database fixture reuse**

W-6 评估按业务测试类复用 PostgreSQL 容器，区分同事务回滚和跨连接提交的隔离。W-7 根据启动次数、测试耗时及跨用例污染检查决定推广范围。保留迁移隔离、真实账号权限测试和 I-11 提交后换连接读回的验证。

In W-6, evaluate one PostgreSQL container per application test class. Isolate committed writes across connections separately from tests that can roll back. In W-7, compare startup counts, test durations and isolation results before expanding reuse. Preserve migration isolation, real-role permission checks and the I-11 read after commit on a new connection.

## 切片 · Slices

| 切片 | 状态 | 标签 |
|---|---|---|
| G4.1 最薄端到端链路 | 进行中 | — |
| G4.2 额度并发与重复融资 | 未拆分 | — |
| G4.3 超时、作废与回执乱序 | 未拆分 | — |
| G4.4 子账、流水、分配与结清 | 未拆分 | — |
| G4.5 通知、到期、异常、审计、完整演示 | 未拆分 | — |
