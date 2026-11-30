# EFSP — Enterprise Financing & Settlement Platform

> 内部状态页。对外英文 README 在系统完备后（G5）编写。
> Internal status page. The public English README is written at G5.

欧洲 B2B 融资与结算平台：买方批准发票后，供应商可将发票提前卖给资金方并立即收款；平台协调各方、发出付款指令、记录资金并对账，不经手资金。
A European B2B financing and settlement platform for approved payables finance. Non-custodial.

**技术栈 · Stack**：Java / Spring Boot（核心）· Kotlin（Funder Simulator）· Kafka · PostgreSQL · React + TypeScript

**当前阶段 · Stage**：G4.1 进行中，工作流基线 W-0 已完成 · G4.1 in progress, W-0 done ｜ 进度见 [docs/G4-build/progress.md](docs/G4-build/progress.md)

## 目录 · Layout

| 路径 · Path | 用途 · Purpose | 状态 · Status |
|---|---|---|
| `AGENTS.md` | Agent 工作规则与开发流程 · Agent rules and workflow | 生效 |
| `docs/` | 章程、决策、规格、架构、进度与研究 · Charter, decisions, spec, architecture, progress, research | 见 [docs/README.md](docs/README.md) |
| `backend/` | Java / Spring Boot 核心 | 待 G4 |
| `frontend/` | React / TypeScript 操作台 | 待 G4 |
| `services/` | Kotlin Funder Simulator 等独立服务 | 待 G4 创建 |
| `infrastructure/` | Docker Compose、部署配置 | 待 G4 创建 |
| `contracts/` | 两个服务之间的 JSON Schema 契约 | 待 G4 创建 |
