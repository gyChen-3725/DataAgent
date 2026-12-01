# scripts/dev

本地开发脚本：Docker 只跑依赖，Java 应用在 IDE / 本机 JVM 里跑。

| 脚本 | 作用 |
|---|---|
| `up.ps1` | 检查并复用本机镜像，启动 MySQL/Redis/PgVector/MinIO/mcp-echarts，等待健康检查 |
| `down.ps1` | 停止依赖；默认保留 MySQL，`-All` 连 MySQL 一起停 |
| `status.ps1` | 容器状态 + Redis/PgVector/MinIO/Charts/App 连通性 |
| `run-app.ps1` | 用 `dev` profile 启动已打包的 jar |

```powershell
powershell -ExecutionPolicy Bypass -File scripts/dev/up.ps1
powershell -ExecutionPolicy Bypass -File scripts/dev/status.ps1
```

完整说明见 [docs/local-dev.md](../../docs/local-dev.md)。
