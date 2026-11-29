# EFSP 内部文档索引 · Internal Docs Index

> 内部设计、研究与决策材料，不直接对外。对外的英文 README 与 `docs/` 在系统完备后再写。
> Internal design, research and decision records. Not public-facing; the English README and `docs/` come once the system is complete.
>
> **当前阶段 · Current stage**：G4 构建与验证（G3 已通过）· G4 Build & Verify (G3 passed)
> **更新 · Updated**：2026-11-24

---

## 1. 阅读顺序 · Reading order

| # | 文档 · Document | 回答什么 · Answers | 状态 · Status |
|---|---|---|---|
| 1 | [00-charter.md](00-charter.md) | 为什么做、做成什么 · Why and what | 生效 · Active |
| 2 | [mess/decisions.md](mess/decisions.md) | 所有已定与待定决策 · All decisions, open and closed | 持续更新 · Living |
| 3 | [G2-spec/](G2-spec/README.md) | 系统要做什么、必须保证什么；术语见 [03 §0](G2-spec/03-domain-model.md) · What the system does and must guarantee | PASS v1.0.3 |
| 4 | [G3-architecture/](G3-architecture/README.md) | 由谁负责、怎样通信、故障时靠什么保证正确 · Ownership, communication, failure handling | PASS |
| 5 | [G1-research/](G1-research/business-research.md) | 业务为什么真实（证据）· Why the business is real (evidence) | 已归档 · Archived |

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
| G2 Business Spec | 范围、角色、领域模型、生命周期、资金记录、不变量、异常 | 见 [G2-spec/README.md](G2-spec/README.md) §9 | PASS（v1.0.3，2026-11-29） |
| G3 Architecture | 01 架构、02 关键链路、03 接口契约、04 验证与切片 | 见 [G3-architecture/README.md](G3-architecture/README.md) §3（E1–E7） | PASS（2026-11-29） |
| G4 Build & Verify | G4.1–G4.5 纵向切片 | G4.1 验收见 [G3 04 §6](G3-architecture/04-verification.md)；各切片应通过的不变量见 04 §5 | 下一步 · Next |
| G5 Showcase | 英文 README、`docs/` 三篇、5 分钟演示脚本、面试材料、简历描述 | 对照真实产品功能清单确认取舍；预期面试问题逐条能答；只写已实现并验证的能力 | 未开始 · Not started |

G3 的步骤与待定项进度见 [G3-architecture/README.md](G3-architecture/README.md) §2。
各阶段目录在开始时再建立。Stage folders are created when the stage starts.

## 3. 文档规则 · Conventions

1. **中英对照 · Bilingual**：标题、表头、关键术语用中英双语；正文以中文为主，关键结论附英文一句。术语以 [G2-spec/03-domain-model.md](G2-spec/03-domain-model.md) §0 与 §2 为准，代码命名使用其中的英文名。
2. **单一事实来源 · Single source of truth**：决策只写在 [mess/decisions.md](mess/decisions.md)，其他文档引用决策编号（如 `D-12`），不重复论证。
3. **证据标签 · Evidence tags**：【事实 Fact】行业事实；【产品 Product】某真实产品的做法；【假设 Assumption】EFSP 自己的选择。
4. **状态标签 · Status tags**：`已定 Decided` / `提议 Proposed`（待确认）/ `待定 Open`。
5. **冲突处理 · Precedence**：decisions.md > G2 > G1。后一阶段发现前一阶段有误时，回到 decisions.md 修改并注明原因。
6. **不留空文件 · No empty files**：没有实际内容的阶段不建目录。
8. **阶段分工 · Stage separation**：G2 只定义业务规格；G3 决定技术机制；G4 用代码和测试证明；G5 提炼对外资料。
7. **存档 · Archive**：`mess/glossary.md` 为已融合进 03 的旧术语表，仅保留参考，不再维护。
