# Ubuntu 上部署 DataAgent

以下以 Ubuntu 24.04 为例：Docker Compose 管理 MySQL、Redis、pgvector、MinIO 和图表服务；Java 21 JAR 由 systemd 单独运行。两部分分别启动、查看日志和升级。首次验收通过 SSH 端口转发访问；模型 API 需要服务器能够访问。

> 发布脚本、systemd 单元、nginx 站点配置和 CI/CD 流水线不在本仓库，统一放在独立运维仓 `ops` 的 `apps/dataagent/` 下；正式发布执行 `bash ~/ops/apps/dataagent/deploy.sh`。本文只覆盖应用自身的构建、配置与启动。
>
> 当前通过同一公网 IP 的 `/dataagent/` 接入个人网站，不要求额外域名；见 [embedding.md](embedding.md)。

## 1. 安装 Docker Engine、Compose 和 Java 21

已有 Docker Engine 和 `docker compose` 插件时，可跳过 Docker 安装。新服务器按 [Docker 官方 Ubuntu 安装说明](https://docs.docker.com/engine/install/ubuntu/)执行：

```bash
sudo apt update
sudo apt install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc

sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF

sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin openjdk-21-jre-headless
sudo systemctl enable --now docker
sudo docker compose version
java -version
```

若系统已安装 `docker.io` 等冲突包，先按官方说明处理。Ubuntu 24.04 软件源提供 [OpenJDK 21 无界面运行时](https://packages.ubuntu.com/noble/openjdk-21-jre-headless)。这里使用 `sudo docker`，不用修改 Docker 用户组。

## 2. 构建 JAR 并传输项目

在开发机的 PowerShell 中，使用 JDK 21 和 Maven 构建。项目当前没有 Git 仓库，下面只打包部署所需的 `infra`、Skill、应用配置样例和 systemd 单元，JAR 单独传输。把 SSH 地址换成实际服务器：

```powershell
Set-Location E:\Projects\IDEAProjects\DataAgent
mvn -pl app -am -DskipTests clean package

Set-Location E:\Projects\IDEAProjects
tar -czf DataAgent-deploy.tar.gz --exclude=DataAgent/infra/.env DataAgent/infra DataAgent/skills DataAgent/app/src/main/resources/application-example.yml
scp .\DataAgent-deploy.tar.gz .\DataAgent\app\target\DataAgent-1.0.1.jar ubuntu@192.0.2.10:/tmp/
```

在 Ubuntu 上解包、安装 JAR，并为应用创建独立的运行用户：

```bash
sudo install -d -m 0755 /opt/dataagent
sudo tar -xzf /tmp/DataAgent-deploy.tar.gz -C /opt/dataagent --strip-components=1
sudo install -m 0644 /tmp/DataAgent-1.0.1.jar /opt/dataagent/app.jar
id -u dataagent >/dev/null 2>&1 || sudo useradd --system --home-dir /var/lib/dataagent --shell /usr/sbin/nologin dataagent
sudo install -d -o dataagent -g dataagent -m 0750 /var/lib/dataagent /var/lib/dataagent/skills
sudo cp -a /opt/dataagent/skills/. /var/lib/dataagent/skills/
sudo chown -R dataagent:dataagent /var/lib/dataagent
```

`/opt/dataagent/infra` 单独存放 Compose 及其依赖文件；`/opt/dataagent/app.jar` 是 Java 应用；`/var/lib/dataagent` 存放上传的 Skill 和 AgentScope 单机状态。以后更新代码时保留后者。

## 3. 只用 Compose 启动依赖服务

在 Ubuntu 上填写数据库和 MinIO 密码：

```bash
cd /opt/dataagent/infra
sudo cp .env.example .env
sudo chmod 600 .env
sudo nano .env
sudo docker compose config --quiet
sudo docker compose pull mysql
sudo docker compose pull redis
sudo docker compose pull pgvector
sudo docker compose up -d --build
sudo docker compose ps -a
```

把 `.env` 中 `MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`REDIS_PASSWORD`、`POSTGRES_PASSWORD`、`MINIO_ROOT_PASSWORD` 的示例值全部替换。默认端口绑定在服务器的 `127.0.0.1`。`config --quiet` 只校验配置；普通 `config` 会显示展开后的密码。

先分别拉取 MySQL、Redis 和 pgvector，可单独看清各镜像的错误。MinIO 社区版已改为[源码分发](https://github.com/minio/minio/blob/master/README.md#source-only-distribution)，这里从固定的上游版本构建 MinIO 服务端和 `mc` 客户端，不再依赖 Quay 镜像。首次 Go 构建需要较长时间和较多磁盘空间。如果 Docker Hub 基础镜像或 Go 模块也无法访问，应先排查服务器到对应站点的网络连接，不能把 `Interrupted` 当作镜像不存在。

首次启动会将 `infra/sql/init.sql` 导入全新的 MySQL 数据卷，并在 PostgreSQL 中创建 `vector` 扩展。`minio-init` 是一次性任务，显示 `Exited (0)` 正常；其余服务应逐步变成 `healthy`。数据保存在 Docker 命名卷中。

## 4. 配置并启动 Java 应用

Java 进程不会自动读取 Compose 的 `.env`。复制应用配置到 `/etc/dataagent`，然后填写与 `.env` 一致的连接密码及模型密钥：

```bash
sudo install -d -o root -g dataagent -m 0750 /etc/dataagent
sudo install -o root -g dataagent -m 0640 /opt/dataagent/app/src/main/resources/application-example.yml /etc/dataagent/application.yml
sudo nano /etc/dataagent/application.yml
```

至少检查这些配置：

| 配置项 | Ubuntu 上的值 |
| --- | --- |
| `server.port` | `8889`；在 `server` 下增加 `address: 127.0.0.1` |
| `spring.datasource.url` | `jdbc:mysql://127.0.0.1:3306/data_agent?...`，保留示例文件已有的查询参数 |
| `spring.datasource.username` / `password` | `data_agent` / `.env` 中的 `MYSQL_PASSWORD` |
| `spring.data.redis.host` / `port` / `password` | `127.0.0.1` / `6379` / `.env` 中的 `REDIS_PASSWORD` |
| `embeddings.store.host` / `port` / `database` / `user` / `password` | `127.0.0.1` / `5433` / `vector_store` / `data_agent` / `.env` 中的 `POSTGRES_PASSWORD` |
| `minio.endpoint` / `access-key` / `secret-key` | `http://127.0.0.1:19000/` / `.env` 中的 `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD` |
| `data-agent.chart.mcp-url` | `http://127.0.0.1:3033/mcp` |
| `skills.directory` / `agentscope.state-directory` | `/var/lib/dataagent/skills` / `/var/lib/dataagent/agentscope-state` |
| `spring.ai.deepseek.api-key` / `spring.ai.openai.api-key` | 实际 DeepSeek / DashScope API Key |
| `tavily.api-key` | 使用联网搜索时填实际 Key；否则保持空值 |

如果修改了 `.env` 中的 MySQL、Redis 或 PostgreSQL 主机端口，这里的端口也要同步修改。外部配置由 [Spring Boot 的 `spring.config.location` 机制](https://docs.spring.io/spring-boot/3.5/reference/features/external-config.html)加载，不需要把密钥写进 JAR。

安装项目附带的 systemd 单元，并启动 Java：

```bash
sudo install -m 0644 ~/ops/apps/dataagent/dataagent.service /etc/systemd/system/dataagent.service
sudo systemctl daemon-reload
sudo systemctl enable --now dataagent
sudo systemctl status dataagent --no-pager
```

服务启动时如果依赖还未就绪，systemd 会在失败后重试。`systemctl` 管理 Java 进程；`docker compose` 管理依赖容器。

## 5. 验证与查看日志

```bash
cd /opt/dataagent/infra
sudo docker compose ps -a
sudo docker compose exec mysql mysql -u data_agent -p data_agent
sudo docker compose exec redis redis-cli ping
sudo docker compose exec pgvector psql -U data_agent -d vector_store -c "SELECT extversion FROM pg_extension WHERE extname = 'vector';"
curl -fsS http://127.0.0.1:3033/health
curl -I http://127.0.0.1:8889/login.html
sudo journalctl -u dataagent -n 100 --no-pager
```

MySQL 命令输入 `.env` 中的 `MYSQL_PASSWORD`，执行 `SHOW TABLES;` 确认有 `data_agent_conversation`、`sys_user` 等表，再输入 `exit`。Redis 应返回 `PONG`；PostgreSQL 应显示 pgvector 版本；图表健康检查和登录页应返回成功响应。排查资源服务时运行 `sudo docker compose logs --tail=100 mysql` 等命令；排查 Java 时运行 `sudo journalctl -u dataagent -f`。

## 6. 从开发机访问

在开发机另开 PowerShell 窗口，并保持 SSH 会话运行：

```powershell
ssh -N -L 8889:127.0.0.1:8889 -L 19000:127.0.0.1:19000 -L 19001:127.0.0.1:19001 ubuntu@192.0.2.10
```

浏览器打开 `http://localhost:8889/`；MinIO 控制台是 `http://localhost:19001/`。图表返回的图片 URL 使用 `localhost:19000`，因此也要转发 `19000`。这个流程适合首次验收；正式对外访问由 ops 仓的 nginx 配置提供 `http://<服务器IP>/dataagent/`，并把图表地址改写到 `/dataagent/charts/`。

## 7. 分别升级和重启

只更新 Java：在开发机重新构建并将新 JAR 上传到服务器的 `/tmp/`，然后在服务器上执行：

```bash
sudo systemctl stop dataagent
sudo install -m 0644 /tmp/DataAgent-1.0.1.jar /opt/dataagent/app.jar
sudo systemctl start dataagent
sudo journalctl -u dataagent -n 100 --no-pager
```

只更新依赖服务：更新 `infra/compose.yaml` 或镜像版本后，在 `/opt/dataagent/infra` 中分别拉取 MySQL、Redis、pgvector，再运行 `sudo docker compose up -d --build`。`sudo docker compose down` 会删除容器和网络，保留命名卷；`down -v` 会删除数据库和对象存储数据，不要在保留数据的部署中执行。MySQL 和 PostgreSQL 初始化 SQL 只在数据卷首次为空时执行；修改 SQL 后重新启动容器不会更新已有数据库。参见 [MySQL 初始化说明](https://github.com/docker-library/docs/blob/master/mysql/content.md)和 [PostgreSQL 初始化说明](https://github.com/docker-library/docs/blob/master/postgres/README.md)。
