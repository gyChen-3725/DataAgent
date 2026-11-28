# AgentScope 迁移清单

目标：将运行时切换为 AgentScope Java 2.0.5，保持当前 HTTP API、前端 SSE 消息和数据权限。数据库尚未创建，首次部署直接使用 `data_agent` 库和 `data_agent_*` 表，无需迁移已有数据。

当前进度：主聊天控制器和集群中断回调已直接使用 AgentScope `HarnessAgent` 运行时；评测判分、BIRD 评测和问题诊断也已改用 AgentScope。旧 `DodoAgent`、`LegacyAgentEventAdapter`、`spring-ai-agentx-core` 模块及 Maven 依赖已移除。Harness 保留上下文压缩，关闭了宿主机 Shell、通用文件、内置网络、长期记忆等当前产品不需要的能力；业务联网工具仍受用户开关控制。应用自有 `ChatStreamEvent` 保持 HTTP/SSE 格式；AgentScope 状态按部署模式写入本机文件或 Redis，新轮次写入现有会话表并可回放；旧记录由应用内 `LegacyMessageReader` 读取。首次切换旧会话时，最多 4 轮当前用户的旧问答会传给配置的模型服务，每轮问题和回答分别限制为 800 和 1600 字符。成功结束事件在会话记录写入后才发送给前端。`executeSql` 的用户身份由运行时注入，模型不能指定。文件问答保留本次上传与历史轮次分组；AgentScope 自带的 `todo_write` 映射到前端任务面板。当前已通过本地干净构建与单元测试，尚未完成真实服务和多节点验收。

## 当前实现

| 位置 | 迁移状态 | 保留的兼容行为 |
| --- | --- | --- |
| `AgentController`、`ConversationCoordinator` | 直接调用 `AgentScopeChatRuntime` | 流式响应、重连和跨节点中断仍使用应用接口 |
| `SessionService`、`TraceQueryService` | 保留应用内 `LegacyMessageReader` 兼容解析逻辑 | 新轮次写入 `data_agent_session`，其 `state_key` 为 `chat_timeline`；当前没有需要迁移的旧数据库记录 |
| BIRD、判分、诊断 | AgentScope 模型与 Agent | 原有 API 和报告格式 |
| 业务工具 | Spring AI `ToolCallback` 经 `AgentScopeToolAdapter` 注册 | SQL 权限和只读校验保留 |

## 部署和验收

项目当前只提供 `application-example.yml`，没有可直接启动的真实服务配置。`deploy.mode: standalone` 使用 `./data/agentscope-state` 文件状态目录（相对于进程工作目录）；`deploy.mode: cluster` 使用 Redis 保存 AgentScope 状态，按用户和会话隔离，仍需真实多节点验证。当前没有旧数据库会话或中断快照需要迁移。

## 运行时迁移前的准备结论

| 项目 | 已确认的现状 | 下一步处理 |
| --- | --- | --- |
| 前端和存储契约 | 应用自有 `ChatStreamEvent` 已覆盖旧事件；新轮次写入 `data_agent_session`；终止事件持久化顺序有回归测试 | 保留现有 HTTP/SSE 格式，真实服务验证错误、暂停、重连和历史回放 |
| 工具身份和权限 | `executeSql` 的 `userId` 由运行时注入，模型 schema 中不包含该字段；会话 ID 属于其他用户时拒绝使用；已有单元测试 | 用真实账号分别验证允许和拒绝的 SQL 数据范围 |
| 旧文件与搜索工具 | 旧 `FileSystemTools` 和 `GrepTool` 随框架模块移除；`data-analysis` Skill 不使用这些通用工具 | 不直接复制旧实现。若产品需要通用文件能力，应配置每用户隔离工作目录；上传文件问答继续使用现有 `analyzeFile` |
| 工具发现与上下文 | 当前主聊天使用 AgentScope `HarnessAgent`，默认启用上下文压缩；数据、术语和图表工具按 `META` 组注册，模型经 `reset_equipped_tools` 启用；有工具可见性测试 | 真实模型下覆盖长对话、多轮、多工具场景，确认压缩后的回答质量 |
| Skill 脚本 | `skill-creator` 带 Python 脚本；当前 AgentScope 路径只读取 Skill 文档和资源，不执行脚本；旧主聊天中的 Bash 也被注释停用 | 脚本执行若进入产品范围，必须先提供隔离执行环境；不得直接启用宿主机 Shell |
| 状态与部署 | AgentScope 状态可选本地文件或 Redis；当前没有旧中断快照 | 真实集群验证跨节点重连及重启恢复 |
| 真实服务验收 | 仓库只有 `application-example.yml`，没有可用的私有服务配置 | 在可用环境验证登录、SSE、文件、联网 MCP、停止恢复、历史与评测 |

下一步：根据实际产品需求决定是否提供隔离的通用文件工具；用真实服务和多节点环境完成上表验收。旧框架源代码和依赖已移除。

完成标准：从独立项目根目录执行 `mvn clean package` 成功；`app` 不依赖 `spring-ai-agentx-core`；登录、流式聊天、数据分析权限、文件问答、联网、停止与恢复、历史记录和评测入口均可运行。

参考：[AgentScope Java 2.x quickstart](https://github.com/agentscope-ai/agentscope-java/blob/main/docs/v2/en/docs/quickstart.md)、[OpenAI 兼容模型扩展](https://github.com/agentscope-ai/agentscope-java/blob/main/docs/v2/en/integration/model/openai.md)。
