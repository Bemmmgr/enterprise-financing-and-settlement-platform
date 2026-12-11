# EFSP 文档索引 · Docs Index

> 设计、研究、决策与进度材料。对外英文文档在 G5 写入 `docs/G5-showcase/`。Agent 工作规则见仓库根目录 [AGENTS.md](../AGENTS.md)。
> Design, research, decisions and progress. Public English docs go to `docs/G5-showcase/` at G5. Agent rules live in the root [AGENTS.md](../AGENTS.md).
>
> **当前阶段 · Current stage**：G4 构建与验证，G4.1 进行中 · G4 Build & Verify, G4.1 in progress（见 [G4-build/progress.md](G4-build/progress.md)）
> **更新 · Updated**：2026-11-30

---

## 1. 阅读顺序 · Reading order

| # | 文档 · Document | 回答什么 · Answers | 状态 · Status |
|---|---|---|---|
| 1 | [00-charter.md](00-charter.md) | 为什么做、做成什么 · Why and what | 生效 · Active |
| 2 | [decisions.md](decisions.md) | 所有已定与待定决策 · All decisions, open and closed | 持续更新 · Living |
| 3 | [G2-spec/](G2-spec/README.md) | 系统要做什么、必须保证什么；术语见 [03 §0](G2-spec/03-domain-model.md) · What the system does and must guarantee | PASS v1.0.5 |
| 4 | [G3-architecture/](G3-architecture/README.md) | 由谁负责、怎样通信、故障时靠什么保证正确 · Ownership, communication, failure handling | PASS |
| 5 | [G4-build/progress.md](G4-build/progress.md) | 现在做到哪、下一步是什么 · Where we are, what is next | 持续更新 · Living |
| 5a | [G4-build/agent-workflow.md](G4-build/agent-workflow.md) | 用户、Codex、Claude 怎样协作 · How user, Codex and Claude work together | 生效 · Active |
| 6 | [G1-research/](G1-research/business-research.md) | 业务为什么真实（证据）· Why the business is real (evidence) | 已归档 · Archived |

## 2. 阶段 · Stages

```
G1 业务研究 → G2 业务规格 → G3 技术架构 → G4 构建与验证 → G5 展示
Research      Business spec   Architecture    Build & verify   Showcase
                                               └─ 前端从可运行骨架起同步集成
                                                  Frontend joins from the walking skeleton
```

| 阶段 · Stage | 产出 · Output | 通过条件 · Exit criteria | 状态 · Status |
|---|---|---|---|
| G1 Business Research | 业务证据 · Evidence | 角色、合同、资金流可解释 | PASS（2026-10-19） |
| G2 Business Spec | 范围、角色、领域模型、生命周期、资金记录、不变量、异常 | 见 [G2-spec/README.md](G2-spec/README.md) §9 | PASS（v1.0.5，2026-12-11） |
| G3 Architecture | 01 架构、02 关键链路、03 接口契约、04 验证与切片 | 见 [G3-architecture/README.md](G3-architecture/README.md) §3（E1–E7） | PASS（2026-11-29，标签 `g3-pass`） |
| G4 Build & Verify | G4.1–G4.5 纵向切片 | G4.1 验收见 [G3 04 §6](G3-architecture/04-verification.md)；各切片应通过的不变量见 04 §5 | 进行中 · In progress |
| G5 Showcase | 英文 README、`docs/G5-showcase/` 三篇、5 分钟演示脚本、面试材料、简历描述 | 对照真实产品功能清单确认取舍；预期面试问题逐条能答；只写已实现并验证的能力 | 未开始 · Not started |

各阶段目录在开始时再建立。Stage folders are created when the stage starts.

## 3. 编号规则 · ID scheme

**阶段编号 · Stage IDs**：表示“做到哪一步”。

| 编号 · ID | 含义 · Meaning | 粒度与 Git 对应 · Granularity |
|---|---|---|
| G1–G5 | **Gate** 阶段门：每个阶段结束要通过检查才标记 PASS | 阶段结束打标签，如 `g3-pass` |
| G4.1–G4.5 | G4 的**切片 · Slice**：一条可端到端运行的业务链路 | 里程碑；切片结束打标签，如 `g4.1-pass` |
| W-xx | **Work item** 工作项：一个可独立验收的改动。**全局连续编号**（G4.2 从 W-15 起），所属切片记在 progress.md | 一个分支 `feat/wNN-…` + 一个 PR |

**条目编号 · Item IDs**：每条规则的固定身份。引用时写编号，不重复描述；测试名、PR 描述与提交中同样使用。

| 前缀 · Prefix | 含义 · Meaning | 所在 · Where |
|---|---|---|
| F | Feature 功能范围 | G2 01 |
| S | Scenario 演示场景 | G2 01 |
| A | Authorization 权限规则 | G2 02 |
| M | Model 领域模型规则 | G2 03 |
| I | Invariant 不变量（任何时候都必须成立） | G2 06 |
| X | Exception 异常情况 | G2 07 |
| D / O | Decision 决策 / Open 待定 | decisions.md |
| T | Test rule 测试规则 | G3 04 |
| CC / DL | Control-field check 控制字段核对 / Deadlock 死锁检查 | G3 02 §0.2a / G3 04 |
| E | Exit check 阶段退出检查 | 各阶段 README |

## 4. 文档规则 · Conventions

1. **中英对照 · Bilingual**：标题、表头、关键术语用中英双语；正文以中文为主，关键结论附英文一句。术语以 [G2-spec/03-domain-model.md](G2-spec/03-domain-model.md) §0 与 §2 为准，代码命名使用其中的英文名。
2. **单一事实来源 · Single source of truth**：决策只写在 [decisions.md](decisions.md)，其他文档引用决策编号（如 `D-12`），不重复论证。decisions.md 是结论的权威来源，但不能借它绕过审批：改变 G2 / G3 或已定决策，须经用户确认。
3. **证据标签 · Evidence tags**：【事实 Fact】行业事实；【产品 Product】某真实产品的做法；【假设 Assumption】EFSP 自己的选择。
4. **状态标签 · Status tags**：`已定 Decided` / `提议 Proposed`（待确认）/ `待定 Open`。
5. **冲突处理 · Precedence**：decisions.md > G2 > G1。后一阶段发现前一阶段有误时，回到 decisions.md 修改并注明原因。
6. **阶段分工 · Stage separation**：G2 只定义业务规格；G3 决定技术机制；G4 用代码和测试证明；G5 提炼对外资料。
7. **少写文档 · Minimal docs**：没有实际内容不建文件；任务说明与复盘写在 PR；状态只记在 progress.md；代码结构与测试结果不另写文档（D-70）。
