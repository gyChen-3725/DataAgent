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
java -jar app/target/DataAgent-1.0.1.jar
```

## 默认账号

初始化脚本内置了示例账号：

| 账号 | 密码        | 说明 |
|---|-----------|---|
| `admin` | `123456`  | 管理员，数据范围为 `ALL` |

其他用户管理中的内置用户，密码均为：123456
可以用两个账号问同一个 data-agent 问题，对比数据权限和敏感字段脱敏效果。

## 常见问题

### 图表生成失败

优先检查：

- `mcp-echarts` 是否已启动。
- `data-agent.chart.mcp-url` 是否为 `http://localhost:3033/mcp`。
- MinIO 环境变量是否和 `application.yml` 中配置一致。
- `mcp-echarts` 是否使用 `-t streamable` 启动。

### 不想启用联网搜索

可以不配置 Tavily API Key，并在前端关闭联网开关。关闭后不会注入 Tavily 工具。
