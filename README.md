# EFSP — Enterprise Financing & Settlement Platform

> 内部状态页。对外英文 README 在系统完备后（G5）编写。
> Internal status page. The public English README is written at G5.

欧洲 B2B 融资与结算平台：买方批准发票后，供应商可将发票提前卖给资金方并立即收款；平台协调各方、发出付款指令、记录资金并对账，不经手资金。
A European B2B financing and settlement platform for approved payables finance. Non-custodial.

**技术栈 · Stack**：Java / Spring Boot（核心）· Kotlin（Funder Simulator）· Kafka · PostgreSQL（待 G3 确认）· React + TypeScript

**当前阶段 · Stage**：G2、G3 已通过，进入 G4.1 可运行骨架 · G2 and G3 passed, G4.1 next ｜ 尚无应用代码 · No application code yet

## 目录 · Layout

| 路径 · Path | 用途 · Purpose | 状态 · Status |
|---|---|---|
| `internal/` | 内部章程、决策、规格与研究 · Charter, decisions, spec, research | 见 [internal/README.md](internal/README.md) |
| `backend/` | Java / Spring Boot 核心 | 待 G4 |
| `frontend/` | React / TypeScript 操作台 | 待 G4 |
| `services/` | Kotlin Funder Simulator 等独立服务 | 待 G4 创建 |
| `infrastructure/` | Docker Compose、部署配置 | 待 G4 创建 |
| `docs/` | 对外英文文档 | 待 G5 |
