# DataAgent 部署配置与网站嵌入指南

给"把 DataAgent 接进个人网站"这个场景用：先说明它对外长什么样，再给出三种接法的取舍和具体配置。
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

## 4. 三种接入方式

| 方式 | 做法 | 适合 | 代价 |
| --- | --- | --- | --- |
| **A. 子域名 + iframe**（推荐起步） | `dataagent.example.com`，网站里放一个 `<iframe>` | 想保留完整 UI，最快看到效果 | 高度要处理；登录态独立 |
| **B. 子域名直接跳转** | 首页放一张卡片，点击新标签打开 | 演示、作品集入口 | 不是"嵌"进页面 |
| **C. 只调 API 自绘 UI** | 自己写前端，调 `/auth/login` 与 `/agent/stream` | 想和网站视觉完全统一 | 要自己实现流式渲染，工作量最大 |

**不推荐路径前缀**（`example.com/dataagent/`）。前端里 `BACKEND_URL = window.location.origin`，所有请求都是 `/api/...` 这样的根路径，挂在子路径下会全部 404；要支持得改前端 + 加 `server.servlet.context-path`，收益不高。

## 5. 方式 A：iframe 嵌入

### 5.1 为什么能直接嵌

- 没有 Spring Security，也就没有默认的 `X-Frame-Options: DENY`；
- 登录态是 token（`localStorage` + `satoken` 头），**不依赖第三方 Cookie**，所以不存在跨站 Cookie 被拦的问题；
- iframe 里的页面和接口同源，SSE、静态资源、登录跳转都在 iframe 内部自洽。

### 5.2 nginx 侧

子域名单独一个 server 块，和现有站点配置一致（`ops/apps/dataagent/nginx-site.conf`），把 `server_name _;` 换成 `dataagent.example.com;`，再加证书即可。如果希望**只允许自己的网站嵌入**，显式声明来源：

```nginx
add_header Content-Security-Policy "frame-ancestors 'self' https://example.com";
```

不写也能用，但写上是明确的白名单，避免被别的站套壳。

### 5.3 网站侧

```html
<iframe
  src="https://dataagent.example.com/"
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
- **登录态**：iframe 是独立 origin，用户第一次要在 iframe 里登录一次。想要"网站已登录 → 直接进 DataAgent"需要父页面把 token 传进去，跨域下只能靠 `postMessage`（不能直接写 iframe 的 `localStorage`）。当前应用未实现接收逻辑，属于二次开发；简单做法是接受独立登录。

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

应用**没有开启 CORS**。如果从 `example.com` 的页面直接 `fetch('https://dataagent.example.com/...')`，浏览器会拦截。

两条路：

1. 在个人网站的 nginx 上把 `/dataagent-api/` 反代到 `http://127.0.0.1:8889/`，让请求变成同源（注意 SSE 同样要 `proxy_buffering off`、`proxy_read_timeout 86400s`）；
2. 在应用侧加 CORS 配置（一次代码改动，允许指定来源）。

方式 A（iframe）不受这个限制，因为页面本身就来自 DataAgent 的源。

## 7. 图表图片：一个必须处理的坑

`mcp-echarts` 生成的图片地址写死为 `http://localhost:19000/data-agent-charts/xxx.png`。这个 URL 是给浏览器用的，直接暴露到公网就会指向访问者自己的电脑，图片必然裂开。

现有方案是在 nginx 的 `location /` 里把它改写成同域路径：

```nginx
sub_filter 'http://localhost:19000' '$scheme://$host/charts';
sub_filter_types text/event-stream text/html application/json text/plain;
sub_filter_once off;
```

因此：

- 走 iframe / 子域名访问时，图片会变成 `https://dataagent.example.com/charts/...`，由同一个 server 的 `location /charts/` 反代到 MinIO，正常工作；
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
- [ ] 配好 HTTPS（`certbot --nginx`），HTTP 跳转 HTTPS
- [ ] 安全组只放 80/443，确认 `ss -lptn` 里 8889/3306/6379/5433/19000 都是 `127.0.0.1`
- [ ] `/etc/dataagent/application.yml` 权限 `640 root:dataagent`，`infra/.env` 权限 `600`
- [ ] 数据库加 `mysqldump` 定时备份并异地保存
- [ ] 确认 `sub_filter` 生效：问一个会出图的问题，`F12` 里图片地址是 `/charts/...`
- [ ] 确认日志轮转（`journalctl --vacuum-time=14d` 或 `logrotate`）

## 10. 与发布流程的关系

改完代码后的上线路径固定为：

```
本地提交 → git push（应用仓）
  → 服务器：cd ~/ops && git pull && bash apps/dataagent/deploy.sh
  → 构建、备份、重启、健康检查，失败自动回滚
```

配置类改动（`/etc/dataagent/application.yml`、`infra/.env`、nginx）不走这条流水线，各自按
`systemctl restart dataagent` / `docker compose up -d` / `nginx -t && systemctl reload nginx` 生效。
