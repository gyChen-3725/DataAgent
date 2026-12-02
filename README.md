# DataAgent

`DataAgent` 是基于 AgentScope Java 构建的 Java Web 智能体项目，当前最核心的能力是 **data-agent 数据分析智能体**。

用户可以用自然语言查询业务数据库，系统会自动理解问题、查看表结构、生成 SQL、校验 SQL、执行查询，并结合数据权限、敏感字段脱敏、复杂计算和图表生成，最终输出一份数据分析报告。

除了 data-agent，项目还内置了用户管理、Skills、文件问答和联网查询等能力，用来展示一个完整业务智能体在真实 Web 项目中的落地方式。

## 当前功能

### data-agent 数据分析

这是 DataAgent 当前最核心的功能。

- 自然语言查询示例业务库。
- 自动查看表结构、生成 SQL、校验 SQL、执行 SQL。
- SQL 安全校验：只允许只读查询，拦截危险语句，强制 LIMIT。
- 数据权限：根据当前登录用户的角色和部门自动改写 SQL，限制可见数据范围。
- 敏感字段脱敏：密码、身份证号、家庭住址等字段返回 `********`。
- 复杂计算：通过 `CalculateTool` 计算环比、占比、贡献度等指标。
- 图表生成：通过 `mcp-echarts` 生成图表，并上传到 MinIO 返回图片 URL。

### 业务数据集（Olist）

主场景默认使用 **Olist 巴西电商公开数据集**（2016-09 ~ 2018-10），替代原来的 Sakila 教学库：

- 9 张业务表：订单、订单项、支付、评价、客户、卖家、商品、地理、品类翻译。
- 数据权限：客户所在大区（`dept_id` 401~405，挂在 `sys_dept` 的 Olist 事业部下）+ 业绩归属销售（`user_id` 20~23，原销售账号接管）。
- 敏感字段：`customer_unique_id`、邮编前缀、评价正文默认脱敏。
- 明确边界：Olist 用于业务分析与 agent eval，**不做 text2sql 准确率 benchmark**；text2sql 评测继续用独立的 BIRD SQLite 数据。

导入方法见「初始化 Olist 数据」。

### 用户管理

- 基于 Sa-Token 实现登录、退出、当前用户查询。
- 支持用户、角色、部门管理。
- 内置 `sys_user`、`sys_role`、`sys_dept`、`sys_user_role`、`sys_user_dept` 等系统表。
- 支持 `ALL`、`DEPT_AND_SUB`、`DEPT`、`SELF` 四种数据范围。

### Skills

- 支持 Skills 列表展示、启用、停用、上传、删除。
- 支持本地 `skills/` 目录和数据库记录同步。
- 内置示例 Skill：`data-analysis`、`skill-creator`、`域名创意生成器`。

### 文件问答

- 支持文件上传、解析、预览和多轮追问。
- 支持 PDF、Office、Markdown、HTML、纯文本等格式。
- 小文件直接读取，大文件自动切分并走向量检索。
- 支持图片多模态理解。

### 联网查询

- 通过 Tavily MCP 做实时联网搜索。
- 前端提供联网开关。
- 关闭联网时不注入搜索工具，开启后 Agent 按需调用 Tavily。

## AgentScope 运行时

主聊天、评测判分、BIRD 评测和问题诊断使用 AgentScope Java。数据库尚未创建，首次部署时直接使用 `data_agent` 库和 `data_agent_*` 表；无需迁移已有数据。具体迁移状态和验收范围见 [AgentScope 迁移清单](docs/agentscope-migration.md)。

## 环境要求

| 组件 | 用途 |
|---|---|
| JDK 21 | 编译和运行项目 |
| Maven 3.9+ | 构建项目 |
| MySQL 8.0+ | 主数据库、示例业务数据、用户权限数据 |
| Redis | Sa-Token 会话、Schema 缓存 |
| PostgreSQL + pgvector | 大文件 RAG 和语义记忆 |
| MinIO | 文件存储、图表图片存储 |
| Node.js 18+ | 运行 `mcp-echarts` 图表服务 |

## 本地开发（Docker 只跑依赖）

不需要每次部署才能看效果：Docker 只启动 MySQL、Redis、PgVector、MinIO、mcp-echarts，Java 应用在 IDE 或本机 JVM 里跑，个人网站本身不容器化。

```powershell
# 首次：准备 infra/.env 后一键启动依赖（自动复用本机已有镜像）
powershell -ExecutionPolicy Bypass -File scripts/dev/up.ps1

# 查看依赖和应用连通性
powershell -ExecutionPolicy Bypass -File scripts/dev/status.ps1
```

本地配置在 `app/src/main/resources/application-dev.yml`；启动脚本会激活 `dev` profile，IDE 中需设置 `SPRING_PROFILES_ACTIVE=dev`。模型密钥通过 `DEEPSEEK_API_KEY` / `DASHSCOPE_API_KEY` 环境变量注入。完整说明（端口、镜像复用、清理、排错）见 [本地开发环境](docs/local-dev.md)。

`/agent/eval/**` 和 `/bird/eval/**` 只在本机 `dev` profile 且 `data-agent.eval.enabled=true` 时注册。打包时排除私有 `application.yml`；IDE 启动请显式激活 `dev` profile，生产环境使用外部配置且不要激活 `dev`。

BIRD 已区分 2026 Mini-Dev 官方对标、DataAgent agentic 评测和旧 1,534 题迁移回归；数据版本、EX 协议、运行约束及重测顺序见 [BIRD 评测协议与重测方案](docs/bird-evaluation.md)。

登录失败次数保存在 Redis：同一来源对同一账号 5 分钟内失败 5 次，或同一来源累计失败 20 次，会暂时返回 HTTP 429。

## 快速启动

以下命令默认在独立项目根目录 `DataAgent/` 下执行。

Docker Compose 的文件统一放在 `infra/`，只负责 MySQL、Redis、pgvector、MinIO 和图表服务。启动方法见 [本地 Compose 部署教程](docs/docker-compose.md)；下面保留逐项手动部署步骤。

在 Ubuntu 服务器上用 Compose 启动依赖服务、用 systemd 单独运行 Java 后端，请阅读 [Ubuntu 部署教程](docs/ubuntu-deploy.md)。

### 初始化数据库

创建数据库：

```sql
CREATE DATABASE data_agent DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

导入初始化脚本：

```bash
mysql -u root -p data_agent < infra/sql/init.sql
```

`init.sql` 包含项目运行需要的表、示例业务数据、用户角色部门数据。

### 初始化 Olist 数据（主场景）

1. 从 Kaggle 下载 [Brazilian E-Commerce Public Dataset by Olist](https://www.kaggle.com/datasets/olistbr/brazilian-ecommerce)，解压到 `data/olist/`（应包含 9 个 CSV）。
2. 建表 + 权限种子：

```bash
mysql -u root -p data_agent < infra/sql/olist/01_schema.sql
mysql -u root -p data_agent < infra/sql/olist/02_permission_seed.sql
```

3. 导入（需要 Python 3.10+、pandas、pymysql）：

```bash
python scripts/olist/load_olist.py --data-dir data/olist
```

4. 校验：

```bash
python scripts/olist/check_catalog.py
python scripts/olist/smoke_queries.py
```

5. 切换到 Olist 主场景（重挂原演示账号 + 删除 Sakila 业务表）：

```bash
# 执行前先备份 data_agent
mysqldump -u root -p data_agent > data_agent_before_cleanup.sql
mysql -u root -p data_agent < infra/sql/olist/03_switch_to_olist.sql
```

`03_switch_to_olist.sql` 会把 `mgr_test` / `analyst_test` / `sh_sales` 等账号重挂到 Olist 大区，删除 `olist_rep1~4`，并删除 `actor`、`film`、`rental` 等 Sakila 表；`sys_*`、`data_agent_*`、`olist_*` 全部保留。

Docker Compose 部署时，把第 2 步换成：

```bash
docker cp infra/sql/olist/01_schema.sql dataagent-mysql-1:/tmp/
docker cp infra/sql/olist/02_permission_seed.sql dataagent-mysql-1:/tmp/
docker cp infra/sql/olist/03_switch_to_olist.sql dataagent-mysql-1:/tmp/
docker exec dataagent-mysql-1 sh -c "mysql -uroot -p data_agent < /tmp/01_schema.sql"
docker exec dataagent-mysql-1 sh -c "mysql -uroot -p data_agent < /tmp/02_permission_seed.sql"
```

第 5 步同样用 `docker cp` + `docker exec` 执行 `03_switch_to_olist.sql`。

导入脚本会校验 9 张表的行数、孤儿记录，并按 `customer_unique_id` 哈希分配销售归属（`user_id` 20~23）。原始 CSV 已加入 `.gitignore`，不要提交。

### 准备配置文件

复制配置模板：

```bash
cp app/src/main/resources/application-example.yml app/src/main/resources/application.yml
```

修改 `application.yml` 中的占位符：

| 配置项 | 说明 |
|---|---|
| `spring.datasource.*` | MySQL 配置 |
| `spring.data.redis.*` | Redis 配置 |
| `spring.ai.deepseek.api-key` | DeepSeek API Key，主模型使用 |
| `spring.ai.openai.api-key` | DashScope API Key，多模态和 Embedding 使用 |
| `skills.directory` | 本地 `skills` 目录绝对路径 |
| `minio.*` | MinIO 配置 |
| `embeddings.store.*` | PgVector 配置 |
| `tavily.api-key` | Tavily API Key，不使用联网可保持占位 |
| `data-agent.chart.mcp-url` | mcp-echarts 地址，默认 `http://localhost:3033/mcp` |
| `data-agent.schema.provider` | `yml`（静态字典，推荐）或 `mschema`（实时自省） |
| `data-agent.schema.file` | 主场景用 `schema/data_agent-olist.yml` |

### 启动 MinIO

按你的环境启动 MinIO，并保证 `application.yml` 中的 `minio.*` 配置正确。

MinIO 主要用于存储上传文件和图表图片。手动部署时请分别创建私有的 `data-agent-files` 存储桶和允许浏览器读取的 `data-agent-charts` 存储桶。

### 启动 mcp-echarts

安装：

```bash
npm install -g mcp-echarts
```

Windows 示例：

```bash
cmd /c "set MINIO_ENDPOINT=<your-minio-host>&& set MINIO_PORT=19000&& set MINIO_USE_SSL=false&& set MINIO_ACCESS_KEY=<your-minio-access-key>&& set MINIO_SECRET_KEY=<your-minio-secret-key>&& set MINIO_BUCKET_NAME=data-agent-charts&& mcp-echarts -t streamable"
```

启动后默认监听：

```text
http://localhost:3033/mcp
```

建议使用 `streamable` 模式。不要让图表直接返回 base64，否则会占用大量大模型上下文。

### 编译并启动 DataAgent

主聊天已使用 AgentScope。先按 `app/src/main/resources/application-example.yml`
准备本地 `application.yml`。`deploy.mode: standalone` 使用本地状态目录，
`deploy.mode: cluster` 使用 Redis 保存 AgentScope 状态。

在项目根目录编译应用：

```bash
mvn clean package
```

编译成功后，直接在 IDE 中运行 DataAgent 的启动类：

```text
cn.cgy.data.agent.DataAgentApplication
```

启动成功后访问：

```text
http://localhost:8889/
```

也可以在项目根目录直接运行打包后的应用：

```bash
SPRING_PROFILES_ACTIVE=dev java -jar app/target/DataAgent-1.0.1.jar
```

## 本机开发默认账号

本机开发的初始化脚本内置了示例账号。部署仓库的首次迁移脚本会在服务器上轮换这些默认密码，发布脚本会拒绝仍有活动账号使用 `123456` 的数据库。

| 账号 | 密码        | 说明 |
|---|-----------|---|
| `admin` | `123456`  | 管理员，数据范围为 `ALL` |
| `olist_admin` | `123456`  | Olist 管理员，`ALL`（看全国） |
| `mgr_test` | `123456`  | 原主管账号，已重挂 400，`DEPT_AND_SUB`（400 及 401~405） |
| `analyst_test` | `123456`  | 原分析账号，已重挂 404，`DEPT`（只看东南部） |
| `olist_mgr` / `olist_se` / `olist_sul` | `123456`  | Olist 专用同范围账号，方便对比 |
| `sh_sales` / `hz_sales` / `nj_sales` / `gz_sales` | `123456`  | 原销售账号，`SELF`（`user_id` 20~23，各看自己名下订单） |

其他用户管理中的内置用户，密码均为：123456
可以用两个账号问同一个 data-agent 问题，对比数据权限和敏感字段脱敏效果：`olist_admin` 与 `olist_se` 问“各州 GMV”，一个看全国、一个只看东南部；用 `olist_se` 查客户唯一标识或评价正文，可以看到脱敏效果。

## 延伸阅读

- [DataAgent 工作流架构升级设计](docs/data-agent-workflow.md) 说明业务聊天与 BIRD 如何复用元数据检索、SQL 生成和执行修复，以及如何接入计算、图表和报告节点。
- [从 Sakila 到 Olist：给 Data Agent 换一套真实电商业务场景](docs/blog/olist-data-agent.md)：数据建模、权限/脱敏、口径治理与评测设计的完整记录。

## 常见问题

### 图表生成失败

优先检查：

- `mcp-echarts` 是否已启动。
- `data-agent.chart.mcp-url` 是否为 `http://localhost:3033/mcp`。
- MinIO 环境变量是否和 `application.yml` 中配置一致。
- `mcp-echarts` 是否使用 `-t streamable` 启动。

### 不想启用联网搜索

可以不配置 Tavily API Key，并在前端关闭联网开关。关闭后不会注入 Tavily 工具。
