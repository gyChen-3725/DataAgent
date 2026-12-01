# 在 Windows 本机用 Docker Compose 启动 DataAgent 的依赖

> 本地日常开发推荐用 `scripts/dev/up.ps1` + `infra/compose.dev.yaml`：它复用本机已有的 MySQL、MinIO、pgvector、node 镜像，不构建 MinIO 源码，也不额外拉 `node:22`。本文的完整 Compose 更接近首次全量构建/部署形态。日常开发的详细说明见 [local-dev.md](local-dev.md)。

本方案让 **后端仍在 Windows/IDE 中运行**，Compose 负责启动 MySQL、Redis、PostgreSQL + pgvector、MinIO 和 mcp-echarts。模型 API（DeepSeek、DashScope）与可选的 Tavily 仍是外部服务。

## 1. 看懂这份 Compose 文件

| 服务 | 用途 | Windows 上的地址 | 数据保存位置 |
| --- | --- | --- | --- |
| `mysql` | 主库、业务示例数据、用户权限 | `127.0.0.1:3306` | `mysql-data` 卷 |
| `redis` | 登录会话、Schema 缓存；集群模式还保存流与状态 | `127.0.0.1:6379` | `redis-data` 卷 |
| `pgvector` | 文件向量检索 | `127.0.0.1:5433` | `pgvector-data` 卷 |
| `minio` | 上传文件与图表图片 | API `http://localhost:19000`；控制台 `http://localhost:19001` | `minio-data` 卷 |
| `minio-init` | 首次或重复启动时确保两个存储桶存在 | 一次性任务，无端口 | 无 |
| `mcp-echarts` | 图表 MCP 服务 | `http://localhost:3033/mcp` | 图表写入 MinIO |

`ports` 的左边是 Windows 主机端口，右边是容器端口。例如 `5433:5432` 表示后端在 Windows 上连接 `5433`，PostgreSQL 容器内部仍监听 `5432`。容器之间用服务名互相访问，例如初始化任务使用 `minio:19000`。本项目的图表服务与 MinIO 共用网络空间，所以它用 `localhost:19000` 上传图表，返回给浏览器的图片地址也能用同一个地址访问。

只有图表存储桶 `data-agent-charts` 允许匿名下载，供浏览器显示图片；上传文件存储桶 `data-agent-files` 不设置匿名访问。此方案面向单机本地开发，Compose 端口只绑定到 `127.0.0.1`。如果图表中有敏感业务数据，生产环境需要改成带权限控制的图片访问方式。

## 2. 准备环境变量

先打开 Docker Desktop，确认它运行的是 Linux 容器。然后在项目的 `infra` 目录执行 Compose 命令：

```powershell
Set-Location E:\Projects\IDEAProjects\DataAgent\infra
Copy-Item .env.example .env
notepad .env
```

把 `.env` 中五个示例密码改成自己的值。`.env` 已被 `.gitignore` 忽略；不要提交它。MySQL、Redis、PostgreSQL 的主机端口可在 `.env` 改，MinIO 的 `19000` 和图表的 `3033` 请保持原值，因为图表服务会生成包含这些端口的浏览器 URL。

先检查 Compose 会解析出什么配置：

```powershell
docker compose config --quiet
```

`config` 只校验并展开配置，不创建容器。运行 `docker compose config`（不加 `--quiet`）可以观察变量替换后的完整配置；其中会包含密码，不要把输出发到公开场合。

## 3. 启动并验证

```powershell
docker compose up -d --build
docker compose ps -a
```

首次启动会下载 MySQL、Redis、pgvector、Go 和 Alpine 基础镜像，并从固定的上游源码版本构建 MinIO 服务端与 `mc` 客户端，同时构建图表服务，再导入 `infra/sql/init.sql`。首次 Go 构建需要较长时间和较多磁盘空间。`minio-init` 退出码为 `0` 是正常的；其余服务应显示 `healthy`。`depends_on` 配合健康检查让初始化任务等 MinIO 可用后再执行。

逐项验证：

```powershell
docker compose exec mysql mysql -u data_agent -p data_agent
```

输入 `.env` 的 `MYSQL_PASSWORD` 后，在 MySQL 提示符执行 `SHOW TABLES;`，应能看到 `data_agent_conversation`、`sys_user` 等表；输入 `exit` 退出。

```powershell
docker compose exec redis redis-cli ping
docker compose exec pgvector psql -U data_agent -d vector_store -c "SELECT extversion FROM pg_extension WHERE extname = 'vector';"
Invoke-RestMethod http://localhost:3033/health
```

Redis 应返回 `PONG`；PostgreSQL 应返回 pgvector 版本；图表服务应返回 `status: healthy`。也可以打开 MinIO 控制台 `http://localhost:19001`，用 `.env` 中的 `MINIO_ROOT_USER`、`MINIO_ROOT_PASSWORD` 登录，确认两个存储桶存在。

## 4. 让本机后端连接这些容器

复制 `app/src/main/resources/application-example.yml` 为 `application.yml`，填入模型密钥，并把连接项改成下面的值。Compose 的 `.env` **不会自动注入到本机运行的 Java 进程**；这里的密码要与 `.env` 一致。

| `application.yml` 配置 | 值 |
| --- | --- |
| `spring.datasource.url` | `jdbc:mysql://127.0.0.1:3306/data_agent?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=GMT%2B8&allowPublicKeyRetrieval=true` |
| `spring.datasource.username` | `data_agent` |
| `spring.datasource.password` | `.env` 的 `MYSQL_PASSWORD` |
| `spring.data.redis.host` / `port` / `password` | `127.0.0.1` / `6379` / `.env` 的 `REDIS_PASSWORD` |
| `embeddings.store.host` / `port` / `database` | `127.0.0.1` / `5433` / `vector_store` |
| `embeddings.store.user` / `password` | `data_agent` / `.env` 的 `POSTGRES_PASSWORD` |
| `minio.endpoint` | `http://127.0.0.1:19000/` |
| `minio.access-key` / `secret-key` | `.env` 的 `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD` |
| `minio.bucket-name` | `data-agent-files` |
| `data-agent.chart.mcp-url` | `http://127.0.0.1:3033/mcp` |
| `deploy.mode` | `standalone` |
| `skills.directory` | 本机 `skills` 文件夹的绝对路径，例如 `E:/Projects/IDEAProjects/DataAgent/skills` |

如果改了 MySQL、Redis 或 PostgreSQL 的主机端口，此表也要同步修改。后端在 Windows 上运行时使用 `127.0.0.1`；只有容器内进程才用 `mysql`、`redis`、`pgvector` 等服务名。

配置完成后，在 IDE 运行 `cn.cgy.data.agent.DataAgentApplication`，访问 `http://localhost:8889/`。如果使用命令行运行 Java，先回到项目根目录，再执行 `mvn clean package` 和 `java -jar app/target/DataAgent-1.0.1.jar`。

## 5. 常用操作与数据生命周期

```powershell
docker compose ps -a
docker compose logs -f mysql
docker compose logs -f mcp-echarts
docker compose stop
docker compose start
docker compose down
```

`stop` 暂停容器；`start` 启动已创建的容器；`down` 删除容器和网络，但保留命名卷里的数据库文件。`down -v` **还会删除命名卷及其中的数据**，只在明确要清空本地数据时使用。

MySQL 的 `infra/sql/init.sql` 和 PostgreSQL 的 `infra/docker/postgres/01-vector.sql` 只在各自数据卷首次为空时执行。之后改 SQL 文件再运行 `up` 不会自动重放；请使用数据库迁移脚本，或在确认不需要旧数据后自行重建数据卷。不要把 `sql/old` 目录挂到初始化目录。

如果服务未就绪，先看 `docker compose ps -a` 和对应 `docker compose logs <服务名>`。目前 Docker Desktop 的 Engine 若未启动，所有 `up`/`ps` 命令都会报无法连接 Docker API；先启动 Docker Desktop 再重试。

参考：[Docker Compose 启动顺序与健康检查](https://docs.docker.com/compose/how-tos/startup-order/)、[MySQL 官方镜像的首次初始化规则](https://github.com/docker-library/docs/blob/master/mysql/content.md)、[PostgreSQL 官方镜像的初始化规则](https://github.com/docker-library/docs/blob/master/postgres/README.md)、[mcp-echarts 文档](https://github.com/hustcc/mcp-echarts/blob/main/README.md)。
