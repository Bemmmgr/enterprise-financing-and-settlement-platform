# 项目章程 · Project Charter

> 一页说清：为什么做、做成什么、哪些已经定了。细节决策见 [decisions.md](mess/decisions.md)。
> One page: why, what, and what is already decided. Detailed decisions live in [decisions.md](mess/decisions.md).
>
> **状态 · Status**：生效 · Active ｜ **更新 · Updated**：2026-11-24

---

## 1. 目的 · Purpose

补上作品集中 Java 后端能力的证据：一个 **Java 全栈、后端有企业级深度** 的 B2B 系统，命中常见 JD 中的 Kotlin、微服务、消息队列，并经得起技术面试追问。

Fill the Java gap in the portfolio with a **Java full-stack system with enterprise-grade backend depth**, covering Kotlin, service boundaries and messaging in a way that survives technical interviews.

| 作品集分工 · Portfolio role | 项目 · Project | 证明什么 · Proves |
|---|---|---|
| 产品型全栈 · Product full-stack | eStore（Next.js / TypeScript） | 面向消费者的完整产品交付 |
| **企业型全栈 · Enterprise full-stack** | **EFSP（Java / Kotlin / React）** | **多方业务、交易正确性、跨服务可靠性** |
| AI 应用工程 · AI application engineering | AI4MDE Studio | LLM 集成到应用框架 |

## 2. 一句话 · One-liner

> **EFSP** 是一个欧洲 B2B 融资与结算平台：大买方批准发票后，供应商可以把发票提前卖给资金方、立即收款；平台负责协调各方、发出付款指令、记录每一欧元并与银行流水对账，**但不经手资金**。
>
> **EFSP** is a European B2B financing and settlement platform. Once a large buyer approves an invoice, the supplier can sell it early to a funder and get paid now. The platform coordinates the parties, issues payment instructions, records every euro and reconciles it against bank data — **without ever holding the money**.

## 3. 原则 · Principles

| # | 原则 · Principle | 含义 · Meaning |
|---|---|---|
| P1 | 业务有据，工程优先 · Business-grounded, engineering-first | 真实业务提供复杂度；工程问题决定深度；不为技术制造需求 |
| P2 | 业务做窄，技术做宽，关键点做深 · Narrow business, broad tech, deep at the core | 一条完整融资主线覆盖多类工程问题，而不是多种浅层产品 |
| P3 | 完整产品 · Complete product | 可操作、可演示的四方操作台，不是包了一层 React 的 API |
| P4 | 证据驱动 · Evidence-driven | 每个关键机制都有设计理由、代码和测试；去掉机制测试会失败 |
| P5 | 每个缺口都是有意识的取舍 · Every gap is deliberate | 不做的功能写入排除清单并说明理由 |

## 4. 基线决定 · Baseline decisions

见 [mess/decisions.md](mess/decisions.md) 第 1、2 节（D-01–D-18），业务规则见第 3 节（D-20–D-46）；待定事项见第 4 节。
See [mess/decisions.md](mess/decisions.md) §1–2 for baseline decisions and §4 for open items.

## 5. 交付层级 · Delivery tiers

| 层级 · Tier | 定义 · Definition |
|---|---|
| P0 最小完整系统 · Minimum complete system | 一笔融资能正常完成，也能安全处理关键失败 |
| P1 作品级 V1 · Portfolio-quality V1 | 能展示真实企业工作流和主要工程难点 |
| P2 进阶工程 · Advanced engineering | 有验证结果的深度增强 |
| 路线图 · Roadmap | 只记录，不承诺 |

**V1 完成线 · V1 done = P0 + P1。** 达到后开始投递；P2 只做能增加可证明深度的项。功能清单见 [G2-spec/01-scope.md](G2-spec/01-scope.md)。

## 6. 完成定义 · Definition of Done（每个功能 · per feature）

1. 正常路径可运行 · Happy path runs end to end
2. 输入、权限、非法状态有明确处理 · Invalid input, authorization and illegal states are handled
3. 关键失败可恢复或有人工处理路径 · Key failures recover or route to manual handling
4. 业务不变量有自动化测试 · Invariants have automated tests
5. 关键操作留下可追溯记录 · Key actions leave a traceable record
