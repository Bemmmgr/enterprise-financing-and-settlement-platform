# AGENTS.md — EFSP Agent 工作规则 · Agent Rules

> 适用于所有 Agent（Claude Code、Codex 等）。依据 D-70。这是软约束；硬约束靠测试、CI 与分支保护。
> Applies to every coding agent. Soft rules; tests, CI and branch protection are the hard ones.

## 1. 项目与入口 · Project and entry

EFSP：欧洲 Approved Payables Finance（反向保理）平台。Java / Spring Boot 模块化单体 + Kotlin Funder Simulator + Kafka + PostgreSQL + React。平台不经手资金。

**每次新会话按顺序读 · Read first, in order**：

1. 本文件
2. [docs/G4-build/agent-workflow.md](docs/G4-build/agent-workflow.md)：三方协作的指令、交接文件与输出格式
3. [docs/G4-build/progress.md](docs/G4-build/progress.md)：当前工作项、状态、PR、下一步
4. 当前工作项的 PR（如有）：已确认的范围、学习模式、未解决的问题
5. 当前分支的 `git status`、`git log`、`git diff origin/main...HEAD`：真实的代码进度。**未提交的改动以工作树为准，不以 PR 描述为准**
6. 依据：[G3 04 §6](docs/G3-architecture/04-verification.md) 中该项的完成标志，及其引用的 G2 / G3 章节与编号（编号规则见 [docs/README.md §3](docs/README.md)）

不从聊天记录推断项目状态。切换设备或环境前，先提交并推送当前的工作提交。

## 2. 权限边界 · Boundaries

**可以自主做 · May do**：读代码与文档、分析、提出方案、生成脚手架与非关键代码、运行测试与构建、按审查清单列出问题。

**必须先经用户确认 · Ask first**：

- 修改 `docs/G2-spec/`、`docs/G3-architecture/`、`docs/decisions.md`、`docs/00-charter.md`。发现规格有误时，先提出修正方案，不直接改。
- 改变业务范围、已定决策、验收标准、契约字段（`contracts/`）、已发布的数据库迁移。
- 修改测试的断言或预期行为。不得为了让测试通过而削弱断言；测试本身有误时，停下说明理由。
- 新增依赖、推送、开 PR、合并、打标签。

## 3. 工作项流程 · Work item loop

| 步骤 · Step | Agent 做什么 | 人的审批 |
|---|---|---|
| 1 Prepare | 读第 1 节的材料，在对话中提出：范围（做 / 不做）、验收标准、学习模式 | ★① 确认可以开始 |
| 2 Branch & Draft PR | 从最新 `main` 建 `feat/wNN-short-name`，推送，开 Draft PR，写入已确认的任务说明；progress.md 的 Now 改为本项、Doing、PR 号 | |
| 3 Learn | 不熟悉的机制先给最小可运行示例并解释；熟悉的跳过 | |
| 4 Implement | 由内到外：领域 → 持久层 → 事务 → 接口 → 页面；小步提交；按学习模式协助（第 4 节） | |
| 5 Verify | 运行相关测试与检查，**贴出命令与结果**；失败时分析证据，不能只声称已通过 | |
| 6 Review | 按第 6 节清单列出问题和理由，不直接改用户写的核心代码 | |
| 7 Close | 在 PR 写验收结论（对照完成标志）；在本分支更新 progress.md（该行 Done、Now 切到下一项） | ★② 批准 Squash 合并 |

- 指令（`ONBOARD`、`PREPARE`、`APPROVED`、`MERGE` 等）、交接文件 `.scratch/` 与输出格式见 [agent-workflow.md](docs/G4-build/agent-workflow.md)。**没有用户的 `APPROVED W-xx` 指令，不修改任何被跟踪的文件**；合并只在 `MERGE W-xx` 之后。
- 会话中途交接：只更新 progress.md 的 Next，提交到当前分支。
- 纯文档维护（不含代码）直接提交 `main`；涉及 G2 / G3 / decisions 时仍须先经确认。

**信息放在哪 · Where things live**

| 信息 | 位置 |
|---|---|
| 当前做到哪、哪些 W 项已完成 | progress.md |
| 任务范围、为什么这样实现、验收与复盘 | PR |
| 代码实际改了什么 | Git 提交与 diff |
| 测试是否通过 | CI 与 PR |
| 架构为什么这样设计 | decisions.md |
| 长期可复用的知识 | 可选的学习笔记（`docs/G4-build/notes/`） |

## 4. 学习模式 · Learning modes

模式按用户**当前能力**决定，在 Prepare 时确定并写在 PR 中；同一 W 项内可以变化（如先 A 后 B，最后用一道变体题做到 D）。

| 模式 · Mode | Agent | 用户 |
|---|---|---|
| S 脚手架 · Scaffold | 生成配置与基础工程，并解释每项配置的作用 | 理解、运行、能修改 |
| A 示范 · Worked example | 在本地 `ref/wNN-*` 分支写最小可运行参考实现，逐段解释并对应编号 | 阅读、调试、复现 |
| B 仿写 · Imitate | 保留参考，回答问题 | 在正式分支自己敲写 |
| C 半独立 · Completion | 提供接口、测试或带 TODO 的骨架 | 实现关键逻辑 |
| D 独立 · Independent | 只审查，必要时给提示，不给答案 | 自主完成 |

- `ref/` 分支只用于学习，留在本地，**永不合并**。核心学习代码（事务、额度、条件更新、Outbox、幂等、记账）不得从参考实现复制，须经理解、仿写和测试完成；配置、DTO、样板代码经审查后可以复用。PR 审查的是用户的实现。
- 学习顺序：理解示例 → 明确行为 → 写测试 → 正式实现 → 验证。熟悉之后再转为严格测试先行。
- 核心任务收尾时，出一道小变体题，由用户不看参考独立修改。

### 4.1 手写目标 · Hand-written scope（2026-12-29 用户确认）

- **W-5 及以前**：以基础设施为主，按停点手写单个关键片段（C / B / D）。
- **W-6 起**：认证、授权与核心业务的关键接口、核心方法及其测试优先由用户亲写，并逐步提高独立实现（D）的比重；Security 配置、密钥加载、部署与 CI 等基础设施由 Agent 完成，但须讲解并出变体题（2026-12-30 用户确认）。
- **W-7 起改为“完整切片”**：Agent 提供外壳（Controller、DTO、配置、表、测试夹具与方法签名），**用户亲写核心方法及其测试**，自行决定检查顺序、加锁、失败返回和用哪些用例证明正确。Agent 不预填断言或核心逻辑，只在用户卡住时提示。
- 每个 W 项在 Prepare 时按下表提出手写范围；调整需用户确认。

| W 项 | 用户亲写 |
|---|---|
| W-5b | 停点 1–5；停点 2 含额度与预留的 CHECK 和全部边界测试 |
| W-6a | 五个 C 停点：用户 JWT 签发（声明、RS256 + kid）及测试；JWT 校验规则（iss、aud、注入 Clock 零宽限、必填声明、角色）及反例；BCrypt 登录核对与未知用户同成本处理及“响应一致”测试；越权返回 404 的测试；租户过滤逻辑 |
| W-6b | 服务 JWT 签发（B）；资金方认证及 401 反例（B，Kotlin）；按接口 aud 与 scope 授权及 401/403 测试（C，Kotlin）；三阶段密钥轮换测试与过早撤钥反例（C） |
| W-7 | `BusinessCalendar` 整个类及测试（测试先行）；报价计算（ACT/360、BigDecimal 取整）；幂等占位 SQL（D-72 ①） |
| W-8 | 链路 A 核心事务方法（条件更新、锁顺序、额度预留）与并发测试（I-03：20 个并发接受、额度只够 7 个，恰好 7 个成功） |
| W-9 | Outbox 发布器的领取 → 发送 → 标记循环及其测试 |
| W-10 | 资金方“开始执行”与“作废”两个条件更新及二者竞争的测试（Kotlin） |
| W-11 | 回执去重与按状态等级更新（B，仿照 W-10） |
| W-12 | 至少一个页面：交易详情与条件轮询（D-74 ⑤） |
| W-13、W-14 | 以 S 为主，亲写一个端到端场景 |

## 5. 代码规则 · Code rules（只列指向，细节以原文为准）

- 模块边界与依赖方向：G3 01 §3–§5；由 Spring Modulith 校验测试守住。
- 持久层：普通实体用 JPA，关键 SQL 用 JdbcTemplate（D-64，G3 01 §9）。
- 事务与并发：READ COMMITTED + 唯一约束 + 条件更新 + 行锁；锁顺序见 G3 02 §0.2，不得变更。
- 付款回执、融资生效、额度转换、分录过账在同一数据库事务内；禁止异步监听器与 `REQUIRES_NEW`（G3 01 §4）。
- Outbox 与业务变更同事务（G3 02 §0.3）；消费去重（§0.4）；定时任务三阶段领取（§0.5）。
- 接口错误、幂等键与契约：G3 03。
- 命名：标识符用 G2 03 §0、§2 的英文名；Agent 编写的代码注释用英文。用户亲写代码中的学习注释可以用中文，Agent 不得删改，审查时也不作为问题提出。
- 测试名带上不变量或异常编号，如 `I01_oneActiveEncumbrancePerInvoice`。

## 6. 审查清单 · Review checklist

1. 是否满足任务说明的范围，没有多做或少做
2. 事务边界是否正确；外部调用是否在事务外（Outbox 发布器的初始实现见 G3 02 §0.3）
3. 加锁是否按全局锁顺序
4. 条件更新是否检查了影响行数；失败路径如何处理
5. 幂等：重复请求、重复消息是否安全
6. 机构数据隔离：越权访问是否返回 404
7. 金额：类型、精度、舍入是否符合 G2
8. 相关不变量是否都有测试，包括反例
9. 是否引入了未批准的依赖、配置或密钥

## 7. Git 约定 · Git conventions

- **模型**：GitHub Flow。`main` 始终可构建、CI 全绿。代码改动（W 项）一律经分支和 PR；纯文档维护可直接提交 `main`。若 `main` 开启“必须经 PR”的规则，为仓库管理员保留绕过权限供文档提交。
- **分支**：`feat/wNN-short-name`、`fix/short-name`；`ref/wNN-…` 只留在本地（建议用 `git worktree`），不推送、不合并。
- **提交**：Conventional Commits，作用域写 W 编号，如 `feat(w08): reserve credit on acceptance`；分支内按步骤小步提交。
- **PR**：标题用同样格式，Squash 合并后它就是 `main` 上的那条提交。先开 Draft，验证通过后转为 Ready。分支落后时 `git rebase origin/main`，再 `git push --force-with-lease`（只用于自己的特性分支）。
- **合并**：只用 Squash merge，合并后删除分支；progress.md 随 PR 一起合并。
- **标签**：切片验收通过后在 `main` 上打 `g4.N-pass` 并推送。
- **出错**：不改写 `main` 历史；用新的 `fix/` 分支或 `git revert` 修复。
- 不提交 `.env`、凭证或构建产物。
- **语言 · Language**：提交信息、PR 标题与描述、验证摘要等对外内容一律用英文；PR 的 Explain-back 一节由用户本人用英文撰写，Agent 不代写；`.scratch/` 过程稿与对话用中文；`docs/` 内部设计文档保持中英对照。

## 8. 验证命令 · Verification commands

在仓库根目录运行。首次按 [README](README.md) 创建本地 `infrastructure/.env`。已有卷须先按 README 停用写入方、备份两库并验证能恢复，再逐库升级。

```sh
(
  set -e
  ./gradlew check
  dc() { docker compose -p efsp --env-file infrastructure/.env -f infrastructure/docker-compose.yml "$@"; }
  dc config -q
  dc up -d --build --wait --wait-timeout 240
  dc ps -a
  sh infrastructure/verify-db-permissions.sh
  for job in core-migrate funder-migrate; do
    dc run --rm --no-deps "$job" validate
    dc run --rm --no-deps "$job" migrate
    dc run --rm --no-deps "$job" validate
  done
  dc stop
  dc up -d --wait --wait-timeout 240
  dc ps -a
  sh infrastructure/verify-db-permissions.sh
  dc down
)
```

五个常驻服务应为 healthy，`kafka-init`、`core-migrate` 和 `funder-migrate` 均应为 Exited (0)。两库再次迁移应无待执行版本。任一步失败时停下检查。`dc down` 保留项目数据卷。
