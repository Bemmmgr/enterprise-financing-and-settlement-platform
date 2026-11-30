# G4 进度 · Build Progress

> 唯一的进度记录（D-70）。每个 W 项收尾时更新对应一行和“下一步”。任务说明与复盘在 PR 里，不在这里。
> The single progress record. Update one row and “Next” when a work item closes.
>
> **更新 · Updated**：2026-11-30

## 当前 · Now

- **切片 · Slice**：G4.1 最薄端到端链路（范围与完成标志见 [G3 04 §6](../G3-architecture/04-verification.md)）
- **当前工作项 · Current**：W-1
- **下一步 · Next**：W-1 Gradle 多项目：根项目、`backend`、`services/funder-simulator`，`.gitignore` 补充 `build/`、`.gradle/`；学习模式 S。建议在本机用 Claude Code 或 Codex 进行。

## G4.1 工作项 · Work items

按执行顺序排列（D-70 ⑥：W-13 提前，W-12 拆三段；范围不变）。学习模式为计划值，开工时按当前能力调整。

状态 · Status：`待办 Todo` · `进行中 Doing` · `审查中 Review` · `完成 Done`

| 顺序 | W | 内容 · Item | 主要模块 · Modules | 学习模式（计划） | 状态 | PR |
|---|---|---|---|---|---|---|
| 0 | W-0 | 工作流基线：目录重组、AGENTS.md、PR 模板、本文件 | docs | — | 完成 | 直接提交 main |
| 1 | W-1 | Gradle 多项目 | build | S | 待办 | |
| 2 | W-2 | docker-compose：PostgreSQL ×2 库、Kafka（KRaft） | infrastructure | S | 待办 | |
| 3 | W-3 | CI（GitHub Actions + Testcontainers） | .github | S | 待办 | |
| 4 | W-4 | 11 个模块包结构 + Modulith 校验 | 全部 | S（理解模块规则） | 待办 | |
| 5 | W-5 | Flyway 建表、约束、种子数据 | 全部 | S；关键约束 B | 待办 | |
| 6 | W-6 | 登录、JWT、租户过滤、服务令牌 | identity | A → B | 待办 | |
| 7 | W-12a | 前端：登录页 | frontend | D | 待办 | |
| 8 | W-7 | 发票与报价、BusinessCalendar、Idempotency-Key | receivables, pricing | 日历与贴现：A → B → 变体 D；幂等键：A | 待办 | |
| 9 | W-12b | 前端：送入发票、报价与接受 | frontend | D | 待办 | |
| 10 | W-8 | 链路 A：接受报价、占用、额度预留 | financing, receivables, pricing, credit | A → B | 待办 | |
| 11 | W-13 | 契约：两个消息与资金方接口的 JSON Schema 及两侧契约测试 | contracts | S → B | 待办 | |
| 12 | W-9 | 链路 B：资金方决定、付款指令、Outbox 发布器 | financing, payment, shared | A → B | 待办 | |
| 13 | W-10 | Funder Simulator（Kotlin）：执行、记账、回执 | funder-simulator | Kotlin 语法 A；模式 C | 待办 | |
| 14 | W-11 | 核心消费回执 → 融资 ACTIVE | payment, financing, credit, ledger | 去重 A；生效事务 C | 待办 | |
| 15 | W-12c | 前端：交易详情（状态、付款、分录） | frontend | D | 待办 | |
| 16 | W-14 | S-01 到 ACTIVE、S-06、G4.1 不变量测试 | 全部 | B | 待办 | |

G4.1 完成：按 04 §6 的验收条件检查后打标签 `g4.1-pass`，然后拆 G4.2 的工作项（从 W-15 起编号）。

## 切片 · Slices

| 切片 | 状态 | 标签 |
|---|---|---|
| G4.1 最薄端到端链路 | 进行中 | |
| G4.2 额度并发与重复融资 | 未拆分 | |
| G4.3 超时、作废与回执乱序 | 未拆分 | |
| G4.4 子账、流水、分配与结清 | 未拆分 | |
| G4.5 通知、到期、异常、审计、完整演示 | 未拆分 | |

## 学习笔记 · Notes

只收录可以跨任务复用的知识（如 Spring 事务传播、条件更新与行锁的区别、Outbox 如何保证投递）。放在 `docs/G4-build/notes/`，需要时再建。
