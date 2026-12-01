# 本地开发环境（Docker 只跑依赖）

本机开发用 `dev` profile；评测接口仅在该 profile 且 `data-agent.eval.enabled=true` 时注册。`application-dev.yml` 将服务绑定到 `127.0.0.1:8889`。本地启动脚本会设置 profile；IDE 启动时请显式设置 `SPRING_PROFILES_ACTIVE=dev`。本地 `application.yml` 不会被 Maven 打入 JAR。

目标：**Java 应用在 IDE / 本机 JVM 里跑，Docker 只负责 MySQL、Redis、PgVector、MinIO、mcp-echarts。** 个人网站本身不容器化，也不需要每次部署才能看效果。

改完代码后重启 `DataAgentApplication`，刷新 `http://127.0.0.1:8889/` 即可。

## 端口

| 服务 | 地址 | 说明 |
|---|---|---|
| MySQL | `127.0.0.1:3306` | `data_agent` 库；`data_agent` / `data_agent` |
| Redis | `127.0.0.1:6379` | 密码在 `infra/.env`，默认 `redis-local` |
| PgVector | `127.0.0.1:5433` | 库 `vector_store`；开发用 pg16 独立卷 |
| MinIO | `http://127.0.0.1:19000` | 控制台 `http://127.0.0.1:19001` |
| mcp-echarts | `http://127.0.0.1:3033/mcp` | 与 MinIO 共用网络命名空间 |
| Java 应用 | `http://127.0.0.1:8889` | `dev` profile |

## 首次启动

1. 启动 Docker Desktop，确认是 Linux 容器。
2. 准备 `infra/.env`：

```powershell
Copy-Item infra/.env.example infra/.env
notepad infra/.env
```

3. 一键启动依赖：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/dev/up.ps1
```

脚本会先检查本机镜像，能复用就复用：

- `mysql:8.0`：已有 `dataagent-mysql-1`，不会清数据。
- `redis:7.4-alpine`：本机缺这个镜像，只拉它。
- `pgvector/pgvector:pg16`：复用本机已有 pg16，使用独立的 `dataagent_pgvector-dev-data` 卷，避免和生产的 pg17 数据目录冲突。
- `minio/minio:latest`：复用本机镜像，直接用官方服务端（自带 `mc` 和 `curl`），不再从 Go 源码构建。
- `node:24-alpine`：复用本机镜像构建 `mcp-echarts`，不额外拉 `node:22`。

启动后脚本会等所有健康检查通过，并校验 `minio-init` 的退出码为 0、两个 bucket 存在。

## Java 配置

配置分两层：

- `app/src/main/resources/application.yml`（本地文件，已被 `.gitignore` 忽略）只做一件事：激活 `dev` profile。
- `app/src/main/resources/application-dev.yml`（提交到仓库）是本地 Docker 的默认连接配置，敏感值优先读环境变量。

模型密钥不写进仓库。任选一种方式：

```powershell
$env:DEEPSEEK_API_KEY = "sk-..."
$env:DASHSCOPE_API_KEY = "sk-..."
```

或在 IDE 的 Run Configuration 里配环境变量。`application-dev.yml` 里的占位值只保证应用能启动；聊天调用需要真实 key，否则会返回 401。

MySQL 使用 Compose 创建的 `data_agent` 用户，不是 root：

```text
jdbc:mysql://127.0.0.1:3306/data_agent
username: data_agent
password: <infra/.env 的 MYSQL_PASSWORD>
```

## 启动应用

IDE 运行：

```text
cn.cgy.data.agent.DataAgentApplication
```

把 Run Configuration 的 **Working directory** 设为项目根目录 `DataAgent/`，这样 `./skills` 和 `./data/agentscope-state` 才能找到；如果工作目录改不了，就设置环境变量 `SKILLS_DIR` 指向绝对路径。

或命令行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/dev/run-app.ps1
```

打开 `http://127.0.0.1:8889/`，用 `admin / 123456` 或 `olist_admin / 123456` 登录。

应用同时把日志写到项目根目录的 `logs/dataagent.log`；按日期和 20MB 文件大小轮转，
保留 14 天，历史文件总量上限 1GB。可通过 `DATA_AGENT_LOG_FILE` 指定其他路径。
`logs/` 已排除在 Git 之外。BIRD 请求、`verifySql` 开始与结束、生成失败都会带
`questionId`；当最终输出不是 SQL 时，只记录前 400 个字符供排查，不记录完整模型回复。

## 日常命令

```powershell
# 看容器和连通性
powershell -ExecutionPolicy Bypass -File scripts/dev/status.ps1

# 停依赖（MySQL 保留）
powershell -ExecutionPolicy Bypass -File scripts/dev/down.ps1

# 连 MySQL 一起停
powershell -ExecutionPolicy Bypass -File scripts/dev/down.ps1 -All
```

`down.ps1` 只 `stop`，不 `down`，所以不会删容器和卷；Olist 数据、Redis 会话、MinIO 文件都会保留。不要随手 `docker compose down -v`，那会删数据卷。

## 如果数据库是空的

已有 `dataagent_mysql-data` 卷里包含 Olist 数据时，跳过这一节。换机器或清空卷后，按顺序执行：

```bash
mysql -u root -p data_agent < infra/sql/olist/01_schema.sql
mysql -u root -p data_agent < infra/sql/olist/02_permission_seed.sql
python scripts/olist/load_olist.py --data-dir data/olist
python scripts/olist/check_catalog.py
mysql -u root -p data_agent < infra/sql/olist/03_switch_to_olist.sql
```

`03_switch_to_olist.sql` 会重挂原演示账号并删除 Sakila 业务表；执行前先备份。

Docker 里执行时用：

```powershell
docker cp infra/sql/olist/01_schema.sql dataagent-mysql-1:/tmp/
docker cp infra/sql/olist/02_permission_seed.sql dataagent-mysql-1:/tmp/
docker exec dataagent-mysql-1 sh -c "mysql -uroot -p data_agent < /tmp/01_schema.sql"
docker exec dataagent-mysql-1 sh -c "mysql -uroot -p data_agent < /tmp/02_permission_seed.sql"
```

原始 CSV 放在 `data/olist/`，已加入 `.gitignore`。

## 清理缓存

镜像和构建缓存只在确认没有其他项目使用时清理：

```powershell
docker system df                 # 先看占用
docker builder prune -f          # 清 BuildKit 构建缓存
docker image prune -f            # 只清 dangling 镜像，不动有 tag 的镜像
```

不要用 `docker system prune -a --volumes`，它会删掉其他项目的镜像、容器和卷。

## 常见问题

- **Docker API 连不上**：Docker Desktop 没启动，先启动再重试。
- **3306/6379/5433 被占用**：改 `infra/.env` 的 `*_HOST_PORT`，同时改 `application-dev.yml` 的端口。
- **MySQL 密码不对**：`dataagent_mysql-data` 卷是首次初始化时写入密码的，改 `.env` 不会改旧卷密码；要么用旧密码，要么确认不要数据后重建卷。
- **mcp-echarts 不健康**：看 `docker logs dataagent-mcp-echarts-1`，多半是 npm registry 网络问题；重跑 `up.ps1` 会重新构建。
- **页面能开但聊天 401**：没有配 `DEEPSEEK_API_KEY`，填真实 key 后重启应用。
