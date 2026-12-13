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

## 运行本地环境 · W-2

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
dc up -d --build --wait --wait-timeout 240
dc ps -a
sh infrastructure/verify-db-permissions.sh
```

| 服务 | 宿主机入口 | 就绪条件 |
|---|---|---|
| postgres | `127.0.0.1:5432` | 两个应用账号经 TCP 各自登录本库并查询成功 |
| kafka | `localhost:9094` | 单节点 KRaft broker 响应元数据查询；容器内用 `kafka:9092` |
| kafka-init | 一次性作业 | 建立两个 3 分区业务主题及对应的单分区 `.dlt`，核对副本数与分区数后退出 0 |
| efsp-core | `127.0.0.1:8080/actuator/health` | 非 root JVM 的 HTTP 和核心库数据源均正常 |
| funder-simulator | `127.0.0.1:8081/actuator/health` | 非 root JVM 的 HTTP 和资金方库数据源均正常 |
| frontend | `dc port frontend 80` 显示动态地址 | HTTP 返回 W-2 占位页；W-12a 接入 React |

各宿主端口可在 `.env` 中覆盖。用 IntelliJ 本地运行服务时，可另选 HTTP 端口或用 `dc stop efsp-core` 等命令停掉相应容器。Kafka 的外部广播端口随 `KAFKA_HOST_PORT` 一起改变。

两个服务分别用 Wrapper 构建 Boot JAR，共享 EFSP 的 Gradle 下载缓存。运行镜像只复制各自的 JAR。Web MVC 提供 HTTP 服务，Actuator 提供健康端点，JDBC starter 和 PostgreSQL 驱动让端点实际检查数据源，容器中的 curl 负责请求该端点。Compose 等待数据库健康和主题初始化成功，再启动应用。

### 用 IntelliJ 比较数据库权限

数据库卷首次初始化时，`efsp_core_migrate` 和 `funder_sim_migrate` 分别成为对应库的所有者。两个 `_app` 账号各自仅获本库的 CONNECT。W-5 将由迁移账号创建并拥有业务表，按需授予表和序列权限。已有数据卷上的角色保留原密码，单独编辑 `.env` 不会轮换数据库密码。

先预测应用账号能否连接本库、创建临时表、读取迁移账号新建的表，再在 IntelliJ 的 PostgreSQL 数据源中选择 `efsp_core`，分别用 `efsp_core_app` 和 `efsp_core_migrate` 登录。密码取自本地 `.env` 对应变量。分别执行 `SELECT current_user, current_database()`；用 `BEGIN`、`CREATE TEMP TABLE w02_learn(i int)`、`ROLLBACK` 比较权限。上述权限脚本还会用真实登录验证跨库拒绝及对象级读写拒绝，清理它建立的探针表。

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
