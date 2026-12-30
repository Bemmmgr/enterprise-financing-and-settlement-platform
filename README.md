# EFSP — Enterprise Financing & Settlement Platform

> 内部状态页。对外英文 README 在系统完备后（G5）编写。
> Internal status page. The public English README is written at G5.

欧洲 B2B 融资与结算平台：买方批准发票后，供应商可将发票提前卖给资金方并立即收款；平台协调各方、发出付款指令、记录资金并对账，不经手资金。
A European B2B financing and settlement platform for approved payables finance. Non-custodial.

**技术栈 · Stack**：Java / Spring Boot（核心）· Kotlin（Funder Simulator）· Kafka · PostgreSQL · React + TypeScript

**当前阶段 · Stage**：G4.1 进行中 · G4.1 in progress ｜ 进度见 [docs/G4-build/progress.md](docs/G4-build/progress.md)

## 目录 · Layout

| 路径 · Path | 用途 · Purpose | 状态 · Status |
|---|---|---|
| `AGENTS.md` | Agent 工作规则与开发流程 · Agent rules and workflow | 生效 |
| `docs/` | 章程、决策、规格、架构、进度与研究 · Charter, decisions, spec, architecture, progress, research | 见 [docs/README.md](docs/README.md) |
| `backend/` | Java / Spring Boot 核心 | Gradle 子项目 |
| `frontend/` | React / TypeScript 操作台 | W-12a 接入 |
| `services/` | Kotlin Funder Simulator 等独立服务 | Funder Simulator 为 Gradle 子项目 |
| `infrastructure/` | Docker Compose、部署配置 | 本地环境 |
| `contracts/` | 两个服务之间的 JSON Schema 契约 | W-13 接入 |

## 运行本地环境 · Local environment

从仓库根目录执行以下命令。首次运行需要 Docker Desktop 或带 Compose 和 BuildKit 的 Docker Engine。用 Python 3 从模板生成五个独立密码，写入权限为 `0600` 的 `infrastructure/.env`。已有该文件时保留它，直接进入启动步骤。

```sh
python3 - <<'PY'
import os
import secrets
from pathlib import Path

directory = Path("infrastructure")
lines = (directory / ".env.example").read_text().splitlines()
with os.fdopen(os.open(directory / ".env", os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as out:
    for line in lines:
        if line.endswith("_PASSWORD="):
            line += secrets.token_hex(32)
        print(line, file=out)
PY
```

```sh
dc() { docker compose -p efsp --env-file infrastructure/.env -f infrastructure/docker-compose.yml "$@"; }
dc config -q
# For an existing volume, follow the upgrade steps below first.
dc up -d --build --wait --wait-timeout 240
dc ps -a
sh infrastructure/verify-db-permissions.sh
```

| 服务 | 宿主机入口 | 就绪条件 |
|---|---|---|
| postgres | `127.0.0.1:5432` | 两个应用账号经 TCP 各自登录本库并查询成功 |
| kafka | `localhost:9094` | 单节点 KRaft broker 响应元数据查询；容器内用 `kafka:9092` |
| kafka-init | 一次性作业 | 建立两个 3 分区业务主题及对应的单分区 `.dlt`，核对副本数与分区数后退出 0 |
| core-migrate | 一次性作业 | PostgreSQL 健康后用 Flyway 13.15.0 迁移核心库，成功后退出 0 |
| funder-migrate | 一次性作业 | PostgreSQL 健康后用 Flyway 13.15.0 迁移资金方库，成功后退出 0 |
| efsp-core | `127.0.0.1:8080/actuator/health` | 非 root JVM 的 HTTP 和核心库数据源均正常 |
| funder-simulator | `127.0.0.1:8081/actuator/health` | 非 root JVM 的 HTTP 和资金方库数据源均正常 |
| frontend | `dc port frontend 80` 显示动态地址 | HTTP 返回 W-2 占位页；W-12a 接入 React |

各宿主端口可在 `.env` 中覆盖。用 IntelliJ 本地运行服务时，可另选 HTTP 端口或用 `dc stop efsp-core` 等命令停掉相应容器。Kafka 的外部广播端口随 `KAFKA_HOST_PORT` 一起改变。

两个服务分别用 Wrapper 构建 Boot JAR，共享 EFSP 的 Gradle 下载缓存。运行镜像只复制各自的 JAR。Web MVC 提供 HTTP 服务，Actuator 提供健康端点，JDBC starter 和 PostgreSQL 驱动让端点实际检查数据源，容器中的 curl 负责请求该端点。Compose 等待数据库健康、主题初始化和对应数据库迁移成功，再启动应用。

### 两库迁移与旧卷升级 · Migrations and existing volumes

首次启动后，五个常驻服务应为 healthy，`kafka-init`、`core-migrate` 和 `funder-migrate` 应分别退出 0。两个迁移任务可以并行执行。某库迁移失败时，对应的新应用容器无法启动，另一库的迁移不会回滚。已在运行的应用不会自动停止。

Expect five healthy services and three successful one-shot jobs. Each application waits for its own database migration and Kafka initialization. A failed migration blocks new instances of that application. Running instances and the other database are independent.

| 数据库 · Database | 清单 · Manifest | 迁移账号 · Owner | 运行账号 · Runtime |
|---|---|---|---|
| `efsp_core` | [核心库 V1–V7](backend/db/migrations.list) | `efsp_core_migrate` | `efsp_core_app` |
| `funder_sim` | [资金方库 V1–V3](services/funder-simulator/db/migrations.list) | `funder_sim_migrate` | `funder_sim_app` |

**已有 W-2 或 W-5a 卷**　核实项目名、数据库与挂载卷，保留原来的 `.env`。停掉两个应用及其他写入方，确认 PostgreSQL 健康。执行第一组命令后，先备份两库并确认可以恢复，再执行第二组命令。每一步失败都应停下排查。

For an existing volume, check the project and mounts and retain the original credentials. Stop all writers. After the first block, back up both databases and verify that the backups are restorable before proceeding. Stop on any failure.

```sh
dc ps -a
dc stop efsp-core funder-simulator
dc up -d --wait --wait-timeout 120 postgres
dc ps -q postgres | xargs docker inspect --format '{{range .Mounts}}{{.Name}} {{.Destination}}{{println}}{{end}}'
```

```sh
(
  set -e
  for job in core-migrate funder-migrate; do
    dc run --rm --no-deps "$job" migrate
    dc run --rm --no-deps "$job" validate
  done
  dc up -d --build --wait --wait-timeout 240
  dc ps -a
  sh infrastructure/verify-db-permissions.sh
)
```

W-5a 卷上的资金方 V1–V3 应保持原样。用 `dc logs core-migrate funder-migrate` 查看启动任务的错误，检查原密码、清单、挂载和对应的 `db/migration/` 目录。[共用入口](infrastructure/postgres/run-flyway.sh) 会核对目标库、角色和文件集合。新增迁移时只追加版本化 SQL，并将文件名按版本顺序登记在同库清单中。已执行的脚本连注释都要保留，Flyway 会检查校验和。不要用删卷、clean、baseline 或 repair 跳过错误。

The simulator history on a W-5a volume should remain unchanged. Review the job logs and check the original credentials, mounts and manifests. Append each new SQL filename to its database manifest in version order. Keep applied files intact, including comments. Never bypass a failed check by deleting data, cleaning, baselining or repairing the history.

### 用 IntelliJ 比较数据库权限 · Compare database access

数据库卷首次初始化时，各 `_migrate` 账号成为本库所有者，`_app` 账号初始仅获本库 CONNECT。每个迁移任务用自己的凭证创建私有的 `flyway_meta` 历史表、业务对象和最小授权。核心库有 10 个业务 schema、23 张表和 5 位演示用户，资金方库有 5 张业务表。核心应用可读取和追加分录、更新额度计数器，不能改删已有分录或修改授信上限。两个应用容器都只接收自己的运行凭证。单独编辑 `.env` 不会轮换已有卷中的密码。

Each migration job owns its database objects and private Flyway history. Only the matching runtime credentials reach each application. The core application can read and append postings and adjust credit counters. It cannot change existing postings or the facility limit. Changing `.env` alone does not rotate existing database passwords.

先预测应用账号能否连接本库、创建临时表、读取迁移账号新建的表，再在 IntelliJ 的 PostgreSQL 数据源中选择 `efsp_core`，分别用 `efsp_core_app` 和 `efsp_core_migrate` 登录。密码取自本地 `.env` 对应变量。分别执行 `SELECT current_user, current_database()`，用 `BEGIN`、`CREATE TEMP TABLE w02_learn(i int)`、`ROLLBACK` 比较权限。

`sh infrastructure/verify-db-permissions.sh` 只读核对实际部署的四个登录、两库 SQL 历史、所有者、演示种子和关键权限。Flyway 的校验计数还包括创建 schema 的内部记录。运行 `./gradlew check` 时，Testcontainers 用临时 PostgreSQL 执行同一份初始化脚本和两库各自的迁移 SQL，验证跨库拒绝、对象权限、列级更新和数据约束。

### 停止与保卷重启

```sh
dc stop
dc up -d --wait --wait-timeout 240
dc ps -a
sh infrastructure/verify-db-permissions.sh
dc down
```

`dc down` 移除 EFSP 容器与默认网络，同时保留 `efsp_pgdata` 和 `efsp_kafkadata`。启动和停止命令均显式指定项目名 `efsp`。

### 清理 EFSP 的 Kafka 匿名卷

broker 把主题日志与 KRaft 元数据写入 `/var/lib/kafka/data`，由具名卷 `efsp_kafkadata` 持久化。Kafka 镜像还为 `/etc/kafka/secrets` 和 `/mnt/shared/config` 创建匿名卷；W-2 的明文监听器和环境变量配置无需保留这两个目录。一次性 `kafka-init` 仅通过网络运行主题 CLI，它在上述两个目录及 `/var/lib/kafka/data` 的匿名卷都可清理。

需要清理时，在本次 `dc down` **之前**执行以下命令。`dc rm -v` 随两个已停止的 EFSP Kafka 容器移除其匿名卷。最后的 `dc down` 保留 PostgreSQL 和 broker 的具名数据卷。

```sh
dc stop
dc rm -v kafka-init kafka
dc down
```

若准备先执行普通的 `dc down`、稍后再清理，可在容器仍存在时运行以下只读命令，保存包含容器名、路径和卷名的输出。

```sh
dc ps -a -q kafka kafka-init | while IFS= read -r id; do
  docker inspect --format '{{range .Mounts}}{{if eq .Type "volume"}}{{$.Name}} {{.Destination}} {{.Name}}{{println}}{{end}}{{end}}' "$id"
done
```

对已经遗留的卷，从当次挂载记录中逐个选取上文列出的**匿名卷**：用 `docker ps -a --filter volume=卷名` 确认没有容器引用，再用 `docker volume rm 卷名` 删除该确切卷名。缺少原始挂载记录时保留该卷。全局 `docker volume prune` 无法限定到这些卷，可能影响其他项目，包括 studio。
