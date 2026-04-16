# 持久化数据：脚本跑一次，日常只跑 Java + 前端

职位、用户等数据由 **Spring Boot 从 PostgreSQL 读取**。Python 生成脚本 **只负责一次性写入**；写入完成后，平时 **不必启动 algorithm-python**，除非你需要 `/api/v1/recommend` 等嵌入服务。

## 0. 安装 Docker Desktop（Windows，一次性）

1. 以管理员 PowerShell 执行：`winget install -e --id Docker.DockerDesktop --accept-package-agreements --accept-source-agreements`（安装器可能弹出 UAC，需确认）。
2. 从开始菜单启动 **Docker Desktop**，待托盘图标就绪；在终端执行 `docker info` 应无 “daemon” 报错。
3. 若命令行找不到 `docker`，将 `C:\Program Files\Docker\Docker\resources\bin` 加入用户 PATH，或重启终端/系统。

## 1. 启动本机 PostgreSQL（一次性）

在仓库根目录（例如 `F:\Claude`）：

```bash
docker compose up -d postgres
```

首次会拉取镜像。等待健康（约数秒）。默认端口 `5432`，库名 `jobdb`，用户/密码 `job`/`job`（与 `docker-compose.yml` 一致）。数据在 Docker 卷 **`pgdata`** 中，删卷会清空库。

## 2. 用持久化配置启动 Java

```bash
cd backend-java
set APP_SECURITY_API_KEY=dev-seed-key-change-me
mvn spring-boot:run -Dspring-boot.run.arguments=--spring.profiles.active=localpg
```

或在 `backend-java` 下双击 **`run-localpg.cmd`**（已设置同上环境变量）。

`localpg` 会启用 Flyway 迁移 + 校验实体与表一致，应用数据落在 PostgreSQL 中。

### 从「内存 H2」切到 PostgreSQL 时

**不会自动迁移**原先 H2 里的数据。切换后库由 Flyway 建表，仅含迁移与启动时 **示例数据**（演示账号与少量职位）。若需要大批量种子职位，请重新执行下面第 3 节的生成脚本。

## 3. 一次性生成大量职位（可选）

在 `algorithm-python` 目录配置好 `.env`（大模型与 `JAVA_BACKEND_URL=http://localhost:8080`），并设置与后端一致的 `APP_SECURITY_API_KEY`。

然后执行（示例）：

```bash
python scripts/generate_jobs.py --total 5000 --batch 25
```

生成结束后，职位已存在数据库中。

## 4. 日常开发

- 启动 **PostgreSQL**（若已 `docker compose up -d postgres` 且未删卷，一般一直在）。
- 启动 **Java**（同上，`spring.profiles.active=localpg`）。
- 启动 **前端** `npm run dev`（Vite 代理 `/api` 到 8080）。

**不需要**每次再跑生成脚本；**不需要**为浏览职位列表启动 Python 算法服务（除非要测试推荐接口）。

## 5. 推荐缓存（job_similar_job / candidate_job_recommendation）

全量重建、清库、候选人/企业增量链路及运维参数见 **[RECOMMENDATION_CACHE.md](RECOMMENDATION_CACHE.md)**。全量前需启动 algorithm-python 并核对 `app.python.base-url` 与 `similar-rebuild-chunk-size`、`RECOMMEND_MAX_JOBS`。

## 6. 与默认「内存 H2」的区别

| 配置 | 数据 |
|------|------|
| 默认 `application.properties`（H2 mem） | 重启 Java 后清空 |
| `localpg` + Docker Postgres | 持久化，重启仍在 |

若仍用默认内存库做快速联调，脚本写入的数据在重启 Java 后会丢失，属预期行为。
