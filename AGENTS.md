# AGENTS.md — EFSP Agent 工作规则 · Agent Rules

> 适用于所有 Agent（Claude Code、Codex 等）。依据 D-70。这是软约束；硬约束靠测试、CI 与分支保护。
> Applies to every coding agent. Soft rules; tests, CI and branch protection are the hard ones.

## 1. 项目与入口 · Project and entry

EFSP：欧洲 Approved Payables Finance（反向保理）平台。Java / Spring Boot 模块化单体 + Kotlin Funder Simulator + Kafka + PostgreSQL + React。平台不经手资金。

**每次新会话按顺序读 · Read first, in order**：

1. 本文件
2. [docs/G4-build/progress.md](docs/G4-build/progress.md)：当前切片、当前 W 项、下一步
3. 当前 W 项在 [G3 04 §6](docs/G3-architecture/04-verification.md) 中的完成标志与依据
4. 依据里引用的 G2 / G3 章节与 I / X / D 编号（编号规则见 [docs/README.md §3](docs/README.md)）

不要从聊天记录推断项目状态；以仓库为准。

## 2. 权限边界 · Boundaries

**可以自主做 · May do**：读代码与文档、分析、提出方案、生成脚手架与非关键代码、运行测试与构建、按审查清单列出问题。

**必须先经用户确认 · Ask first**：

- 修改 `docs/G2-spec/`、`docs/G3-architecture/`、`docs/decisions.md`、`docs/00-charter.md`。发现规格有误时，先提出新决策条目（D-xx），不直接改规格。
- 改变业务范围、已定决策、验收标准、契约字段（`contracts/`）、数据库已发布的迁移。
- 修改测试的断言或预期行为。不得为了让测试通过而削弱断言；测试本身有误时，停下说明理由。
- 新增依赖、合并 PR、推送、打标签。

## 3. 工作项流程 · Work item loop

每个 W 项一个分支 `feat/wNN-short-name`、一个 PR（模板见 `.github/pull_request_template.md`）。

| 步骤 · Step | Agent 做什么 | 人的节点 |
|---|---|---|
| 1 Prepare | 读第 1 节的材料，在 PR 描述写任务说明：目标、范围（做 / 不做）、依据编号、要通过的测试、学习模式 | ★ 确认任务边界 |
| 2 Learn | 不熟悉的机制先给最小可运行示例并解释；熟悉的跳过 | |
| 3 Implement | 由内到外：领域 → 持久层 → 事务 → 接口 → 页面；按学习模式提供协助（第 4 节） | |
| 4 Verify | 运行相关测试与检查，**贴出命令与结果**；失败时分析证据，不能只声称已通过 | |
| 5 Review | 按第 6 节清单只列问题、给理由，不直接改人写的核心代码 | ★ 批准合并 |
| 6 Close | 在同一 PR 内更新 progress.md 该行与“下一步”（决策有变化时同步登记），再 Squash 合并并删除分支 | |

会话结束前：把 progress.md 的“下一步”写清楚，让下一个会话能直接接上。

## 4. 学习模式 · Learning modes

模式按用户**当前能力**决定，同一 W 项内可以变化（如先 A 后 B，最后用一道变体题做到 D）。progress.md 里的模式是计划，开工时可调整。

| 模式 · Mode | Agent | 用户 |
|---|---|---|
| S 脚手架 · Scaffold | 生成配置与基础工程，并解释每项配置的作用 | 理解、运行、能修改 |
| A 示范 · Worked example | 在 `ref/wNN-*` 分支写最小可运行参考实现，逐段解释并对应编号 | 阅读、调试、复现 |
| B 仿写 · Imitate | 保留参考，回答问题 | 在正式分支自己敲写（不复制粘贴） |
| C 半独立 · Completion | 提供接口、测试或带 TODO 的骨架 | 实现关键逻辑 |
| D 独立 · Independent | 只审查，必要时给提示，不给答案 | 自主完成 |

- `ref/` 分支只用于学习，**永不合并**，也不得把其中代码搬进正式分支。PR 审查的是用户的实现。S 模式不需要隔离。
- 学习顺序：理解示例 → 明确行为 → 写测试 → 正式实现 → 验证。熟悉之后再转为严格测试先行。
- 核心任务（事务、额度、条件更新、Outbox、幂等、记账）收尾时，出一道小变体题，由用户不看参考独立修改。

## 5. 代码规则 · Code rules（只列指向，细节以原文为准）

- 模块边界与依赖方向：G3 01 §3–§5；由 Spring Modulith 校验测试守住。
- 持久层：普通实体用 JPA，关键 SQL 用 JdbcTemplate（D-64，G3 01 §9）。
- 事务与并发：READ COMMITTED + 唯一约束 + 条件更新 + 行锁；锁顺序见 G3 02 §0.2，不得变更。
- Outbox 与业务变更同事务（G3 02 §0.3）；消费去重（§0.4）；定时任务三阶段领取（§0.5）。
- 接口错误、幂等键与契约：G3 03。
- 命名：标识符用 G2 03 §0、§2 的英文名；代码注释用英文。
- 测试名带上不变量或异常编号，如 `I01_oneActiveEncumbrancePerInvoice`。

## 6. 审查清单 · Review checklist

1. 是否满足任务说明的范围，没有多做或少做
2. 事务边界是否正确；外部调用是否在事务外
3. 加锁是否按全局锁顺序
4. 条件更新是否检查了影响行数；失败路径如何处理
5. 幂等：重复请求、重复消息是否安全
6. 机构数据隔离：越权访问是否返回 404
7. 金额：类型、精度、舍入是否符合 G2
8. 相关不变量是否都有测试，包括反例
9. 是否引入了未批准的依赖、配置或密钥

## 7. Git 约定 · Git conventions

- **模型**：GitHub Flow。`main` 始终可构建、CI 全绿；W-0 之后所有改动都经短期分支和 PR 合入，不直接提交 `main`。
- **分支**：`feat/wNN-short-name`、`fix/short-name`。`ref/wNN-…` 只留在本地（建议用 `git worktree`），不推送、不合并。
- **提交**：Conventional Commits，作用域写 W 编号，如 `feat(w08): reserve credit on acceptance`。分支内按步骤小步提交。
- **PR**：标题用同样格式，Squash 合并后它就是 `main` 上的那条提交。先开 Draft，验证通过后转为 Ready。分支落后时 `git rebase origin/main`，再 `git push --force-with-lease`（只用于自己的特性分支）。
- **合并**：只用 Squash merge，合并后删除分支；progress.md 在同一 PR 内更新。
- **标签**：切片验收通过后在 `main` 上打 `g4.N-pass` 并推送。
- **出错**：不改写 `main` 历史；用新的 `fix/` 分支或 `git revert` 修复。
- 不提交 `.env`、凭证或构建产物。

## 8. 验证命令 · Verification commands

W-1 之后在此补充（如 `./gradlew check`、`docker compose up`）。
