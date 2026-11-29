# DataAgent 部署配置与网站嵌入指南

给“把 DataAgent 接进个人网站”这个场景用：当前采用同一公网 IP 的路径分流，个人网站位于 `/`，
DataAgent 位于 `/dataagent/`，不要求额外域名。
发布流程见运维仓 `ops/docs/deployment.md`，本文只讲应用侧的配置与集成。

---

## 1. 它是什么形态

DataAgent 是一个**自带前端的单体 Spring Boot 应用**：

- 静态页面打包在 JAR 里（`/login.html`、`/index.html`、`/skills.html`、`/users.html`），由同一个进程在 8889 端口提供；
- 后端接口是 REST + 一个 SSE 流式接口（`POST /agent/stream`）；
- 鉴权用 Sa-Token，token 存在浏览器 `localStorage` 的 `da-token`，请求时放在 `satoken` 请求头；
- 会话状态在 Redis 里，所以重启进程不会让已登录用户掉线。

没有使用 Spring Security，因此**不会输出 `X-Frame-Options`**，这为 iframe 嵌入留了空间（见第 5 节）。

## 2. 运行时组成与端口

| 组件 | 监听 | 容器/宿主 | 对外 |
| --- | --- | --- | --- |
| DataAgent 应用 | `127.0.0.1:8889` | 宿主 systemd | 经 nginx |
| nginx | `0.0.0.0:80`（以后 443） | 宿主 | ✅ |
| MySQL 8.0 | `127.0.0.1:3306` | 容器 | ❌ |
| Redis 7.4 | `127.0.0.1:6379` | 容器 | ❌ |
| pgvector | `127.0.0.1:5433` | 容器 | ❌ |
| MinIO | `127.0.0.1:19000` / 控制台 `19001` | 容器 | ❌ |
| mcp-echarts | `127.0.0.1:3033` | 容器（与 MinIO 共用网络） | ❌ |

对外始终只有 nginx 一个入口，这样 SSE、静态资源、图片都在同一个源下，换域名或加 HTTPS 时应用不用动。

## 3. 应用配置：`/etc/dataagent/application.yml`

生效方式是 systemd 里的 `--spring.config.location=file:/etc/dataagent/application.yml`。注意它是**替换**默认位置，JAR 内的配置完全不参与，所有项都必须写在这一个文件里。改完必须重启：

```bash
sudo systemctl restart dataagent
sudo journalctl -u dataagent -n 30 --no-pager
```

关键配置项及其含义：

| 配置 | 生产值 | 说明 |
| --- | --- | --- |
| `server.port` | `8889` | 端口，改动要同步 nginx `proxy_pass` |
| `server.address` | `127.0.0.1` | 只监听本机，外部访问交给 nginx |
| `spring.datasource.*` | `127.0.0.1:3306/data_agent`，用户 `data_agent` | 密码与 `infra/.env` 的 `MYSQL_PASSWORD` 一致 |
| `spring.data.redis.*` | `127.0.0.1:6379` | 会话存这里，密码用 `REDIS_PASSWORD` |
| `embeddings.store.*` | `127.0.0.1:5433/vector_store` | 向量库，密码用 `POSTGRES_PASSWORD` |
| `minio.*` | `http://127.0.0.1:19000/`，桶 `data-agent-files` | 文件与图表存储 |
| `data-agent.chart.mcp-url` | `http://127.0.0.1:3033/mcp` | 图表服务地址 |
| `skills.directory` | `/var/lib/dataagent/skills` | 运行时以 `dataagent` 用户读取 |
| `agentscope.state-directory` | `/var/lib/dataagent/agentscope-state` | 单机会话状态落盘 |
| `deploy.mode` | `standalone` | 多实例负载均衡时才改 `cluster` |
| `spring.ai.deepseek.api-key` | 真实 Key | 主模型 |
| `spring.ai.openai.api-key` | DashScope Key | **embedding 必需**，否则文件检索不可用 |
| `tavily.api-key` | 留空 | 不用联网搜索就保持空 |

两个容易踩的点：

1. **地址一律写 `127.0.0.1`，不要写 `localhost`**。宿主机同时有 IPv4/IPv6 时，`localhost` 可能先解析到 `::1`，而容器只发布了 IPv4 回环，结果连接被拒。
2. **密码只在首次初始化数据卷时生效**。事后改 `.env` 不会改数据库里的账号密码，应用侧改了反而连不上。

## 4. 接入方式

| 方式 | 做法 | 适合 | 代价 |
| --- | --- | --- | --- |
| **A. 同源路径直接跳转（当前方案）** | 项目卡片跳到 `/dataagent/` | 作品集入口，简单稳定 | 离开个人网站页面 |
| **B. 同源路径 + iframe** | 网站内嵌 `/dataagent/` | 希望保留完整 UI | 高度需要处理 |
| **C. 只调 API 自绘 UI** | 自己写前端，调 `/auth/login` 与 `/agent/stream` | 想和网站视觉完全统一 | 要自己实现流式渲染，工作量最大 |

前端共享脚本会根据当前页面位置自动推导应用前缀：开发环境直连 `http://localhost:8889/`
时前缀为空；生产环境访问 `/dataagent/login.html` 时前缀为 `/dataagent`。nginx 再把前缀剥离后
转发给 Spring Boot，因此不需要设置 `server.servlet.context-path`。

## 5. 可选：iframe 嵌入

### 5.1 为什么能直接嵌

- 没有 Spring Security，也就没有默认的 `X-Frame-Options: DENY`；
- 登录态是 token（`localStorage` + `satoken` 头），**不依赖 Cookie**；
- iframe、个人网站与接口同源，SSE、静态资源、登录跳转都在同一 IP 下。

### 5.2 nginx 侧

运维仓的 `ops/apps/dataagent/nginx-site.conf` 已同时处理 `/`、`/dataagent/` 和
`/dataagent/charts/`。如果以后希望禁止其他网站套壳，可在 DataAgent location 中显式声明：

```nginx
add_header Content-Security-Policy "frame-ancestors 'self'";
```

不写也能用，但写上是明确的白名单，避免被别的站套壳。

### 5.3 网站侧

```html
<iframe
  src="/dataagent/"
  title="DataAgent"
  style="width:100%;height:760px;border:0;border-radius:12px"
  loading="lazy"
  referrerpolicy="same-origin"
  sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-downloads"
></iframe>
```

`sandbox` 里的 `allow-same-origin` 不能省，否则 iframe 内部的 `localStorage` 不可用，登录会失败。

### 5.4 高度与登录态的两个现实问题

- **高度**：应用是全屏聊天布局，靠 iframe 自动撑高需要内部页面主动 `postMessage` 上报高度。当前前端没有这段逻辑，先用固定高度（720～800px）最省事；确实要自适应，属于一次前端小改动。
- **登录态**：当前个人网站没有账号系统，DataAgent 仍需单独登录。以后即使两者同源，要实现统一登录也应增加服务端授权流程，不要让父页面直接读写 token。

## 6. 方式 C：只调 API

### 6.1 登录

```http
POST /auth/login
Content-Type: application/json

{"username":"admin","password":"***"}
```

返回 `{"code":200,"msg":"登录成功","data":{ ..., "token":"..." }}`。后续所有请求带：

```http
satoken: <token>
```

校验当前登录态用 `GET /auth/me`，未登录返回 401。

### 6.2 流式对话

```http
POST /agent/stream
Content-Type: application/json
satoken: <token>
Accept: text/event-stream

{
  "query": "分析本季度各区域销售趋势",
  "conversationId": "可选，不传则新建",
  "online": false,
  "fileIds": ["可选，先通过 /api/files/upload 上传"]
}
```

响应是 SSE，每条事件的 `id` 是序号，`data` 是 JSON（含 `type`、`content`、`toolName` 等字段）。
断线重连时带上 `{"recovery": true, "startSeq": <最后收到的序号>}` 即可续传。

服务端把执行和连接解耦：浏览器关掉页面不会中断任务，重连能接回。

### 6.3 CORS 现状

应用**没有开启 CORS**。当前方案是同源路径，不需要 CORS；个人网站自绘前端可以请求
`/dataagent/auth/login` 与 `/dataagent/agent/stream`，由 nginx 转发。

如果将来改成不同域名，才需要在应用侧增加指定来源的 CORS，或继续通过同源反代调用。

## 7. 图表图片：一个必须处理的坑

`mcp-echarts` 生成的图片地址写死为 `http://localhost:19000/data-agent-charts/xxx.png`。这个 URL 是给浏览器用的，直接暴露到公网就会指向访问者自己的电脑，图片必然裂开。

现有方案是在 nginx 的 `location ^~ /dataagent/` 里把它改写成同域路径：

```nginx
sub_filter 'http://localhost:19000' '$scheme://$host/dataagent/charts';
sub_filter_types text/event-stream text/html application/json text/plain;
sub_filter_once off;
```

因此：

- 通过 `/dataagent/` 访问时，图片会变成 `http://<IP>/dataagent/charts/...`，由同一个 server 的图表 location 反代到 MinIO；
- 如果改成直连 19000 端口，需要同时改 compose 里的 `MINIO_ENDPOINT`，还要处理容器回环问题，不推荐；
- 自定义前端接入 API 时，图片 URL 仍然是 `localhost:19000`，需要在自己的反代里做同样的替换。

## 8. 资源与性能

| 项 | 现状 | 说明 |
| --- | --- | --- |
| JVM 堆 | 默认物理内存的 1/4（4G 机器约 1G） | 需要固定可加 `-Xmx` 到 `ExecStart` |
| SSE 连接 | 长连接，`proxy_read_timeout 86400s` | nginx 必须关缓冲，否则回答会攒着一次性吐出 |
| 并发 | 单实例；同一会话串行执行 | 多实例需要 `deploy.mode: cluster` + Redis + MinIO |
| 上传 | 单文件 100MB，单请求 300MB | 见 `spring.servlet.multipart` |
| 首次回答延迟 | 取决于模型与检索 | 前端有流式输出，等待感可接受 |

## 9. 对外之前的检查清单

- [ ] 改掉 `admin/123456`，删除 `mgr_test`、`*_sales`、`*_analyst` 等示例账号
- [ ] 没有域名时使用公网 IP + HTTP；取得域名后再配置 HTTPS
- [ ] 当前安全组只放 22/80；以后启用 HTTPS 再放 443。确认 8889/3306/6379/5433/19000 都只监听 `127.0.0.1`
- [ ] `/etc/dataagent/application.yml` 权限 `640 root:dataagent`，`infra/.env` 权限 `600`
- [ ] 数据库加 `mysqldump` 定时备份并异地保存
- [ ] 确认 `sub_filter` 生效：问一个会出图的问题，`F12` 里图片地址是 `/dataagent/charts/...`
- [ ] 确认日志轮转（`journalctl --vacuum-time=14d` 或 `logrotate`）

## 10. 与发布流程的关系

改完代码后的上线路径固定为：

```
本地提交 → git push（应用仓）
  → 服务器：cd ~/ops && git pull && bash apps/dataagent/deploy.sh
  → 构建、备份、重启、健康检查，失败自动回滚
```

首次把入口从根路径切换到 `/dataagent/` 时，必须先发布包含路径前缀兼容逻辑的新 JAR，再部署
PersonalWeb，最后安装并 reload ops 仓的统一 nginx 配置。日常发版不需要重复调整 nginx。

配置类改动（`/etc/dataagent/application.yml`、`infra/.env`、nginx）不走这条流水线，各自按
`systemctl restart dataagent` / `docker compose up -d` / `nginx -t && systemctl reload nginx` 生效。
