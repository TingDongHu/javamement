# 第六章 系统部署与运维

## 6.1 Docker Compose 一键部署（全栈）

仓库根目录 [docker-compose.yml](../docker-compose.yml) 定义四个服务：

| 服务 | 说明 | 默认宿主机端口 |
|------|------|----------------|
| **postgres** | 镜像 `pgvector/pgvector:pg16`，库名 `jobdb`，用户/密码见 compose | 5432 |
| **algorithm** | 构建 `algorithm-python/Dockerfile` | 5000 |
| **java** | 构建 `backend-java/Dockerfile`，多阶段 Maven 打包 JAR | 8080 |
| **frontend** | 构建 `frontend-vue/Dockerfile`，Nginx 托管静态资源 | **3000**（环境变量 `FRONTEND_PORT` 可改） |

启动命令（在项目根目录）：

```bash
docker compose up -d --build
```

前端访问 **http://localhost:3000**（或所映射端口）；浏览器请求 **同源 `/api`**，由 Nginx 转发至 `http://java:8080`。Java 环境变量 `APP_PYTHON_BASE_URL=http://algorithm:5000`，`APP_SECURITY_API_KEY` 与 Python 侧 `SERVICE_API_KEY` 通过同一变量注入，须保持一致。

**仅数据库开发模式**：可只启动 `postgres`，本地以 `localpg` profile 运行 Java（见 `backend-java/LOCAL_PERSIST.md`），与全栈 Compose 区分。

## 6.2 环境配置清单（对照表）

下表便于论文中区分开发、测试与生产；**具体值**以各环境 `.env` 与运维平台为准，勿将真实密钥写入论文正文。

| 配置项 | 本地开发（示例） | 全栈 Compose | 生产（建议） |
|--------|------------------|--------------|----------------|
| 数据库 URL | `jdbc:postgresql://localhost:5432/jobdb` | `jdbc:postgresql://postgres:5432/jobdb` | 托管 PG 连接串 + SSL |
| 算法服务 URL | `http://127.0.0.1:5000` | `http://algorithm:5000` | 内网服务名或 K8s Service |
| `EMBEDDING_MODEL` | `.env` 与 compose 一致 | `jinaai/jina-embeddings-v2-base-zh`（默认） | 固定版本标签，变更后需重算缓存 |
| `SERVICE_API_KEY` / `APP_SECURITY_API_KEY` | 开发共享密钥 | 与 compose 注入一致 | 强随机、轮换策略 |
| 前端 Origin / CORS | Vite 5173 等 | `localhost:3000` 等 | 实际 HTTPS 域名 |
| HF_TOKEN / OPENAI_API_KEY | 本地可选 | 可选 | 密钥管理托管 |

## 6.3 环境变量与密钥

- **切勿**将生产密钥提交到 Git。生产环境通过 `.env` 或编排平台注入 `OPENAI_API_KEY`、`HF_TOKEN`、`SERVICE_API_KEY`、`SPRING_DATASOURCE_*` 等。
- **CORS**：Java 的 `APP_CORS_ALLOWED_ORIGINS` 需包含用户访问前端的 Origin（Compose 示例已包含 `http://localhost:3000`）；公网部署时改为实际域名与 HTTPS。

## 6.4 部署与交付流程（概念图）

课程设计若未接入真实 CI/CD，可用下图说明**理想流水线**；若仅有本地构建，在正文中注明「当前为手工构建镜像与发布」。

```mermaid
flowchart LR
  subgraph dev [开发]
    GIT[git_push]
  end
  subgraph build [构建]
    MVN[mvn_package]
    NPM[npm_build]
    DK[docker_build]
  end
  subgraph ship [交付]
    REG[registry_optional]
    RUN[compose_up_or_k8s]
  end
  GIT --> MVN
  GIT --> NPM
  MVN --> DK
  NPM --> DK
  DK --> REG
  REG --> RUN
```

## 6.5 健康检查与就绪

- Java：业务健康接口 `GET /api/health`（见 `HealthController`）；若启用 Actuator，可扩展 `/actuator/health`（以 `application*.yml` 为准）。
- Python：`GET /api/py/ready` 用于模型是否加载完成；未 READY 时嵌入与推荐可能失败。

## 6.6 系统监控与告警（设想）

本仓库以单机 Compose 为主，**未**内置 Prometheus/Grafana 等监控栈。论文中可从运维角度描述**可扩展**做法：

| 观测对象 | 手段 | 告警设想 |
|----------|------|----------|
| 进程存活 | `docker compose ps`、健康检查 HTTP | 连续失败 N 次重启或告警 |
| JVM 与接口延迟 | Actuator metrics（若开启）、或 APM | P95 超阈值 |
| 数据库连接 | PG 连接数、慢查询日志 | 连接池耗尽 |
| 磁盘与内存 | 宿主机 `df`、`free` 或容器 stats | 磁盘使用率超过 85% 时扩容 |
| 算法服务 | `ready` 与嵌入错误日志 | 模型加载失败 |

**日志**：`docker compose logs -f java`、`algorithm`、`frontend` 查看各服务；PostgreSQL 日志视卷与镜像配置而定。

## 6.7 运维与排障索引

详细现象与建议见 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md) 第 9 节及 [RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md) 运维章节，常见项包括：

- 嵌入/推荐失败：检查 Python `ready`、API Key、网络与超时。
- 推荐列表为空：检查向量是否写入、缓存表是否有数据、是否需 `rebuild-full` 或 `backfill-missing`。
- 401/403：JWT 是否过期、角色是否满足、管理接口 Key 是否匹配。

---

**本章小结**：本章在四服务 Compose 基础上补充了**环境对照表**、**交付流程图**与**监控告警设想**，便于与第五章测试、第七章展望形成闭环。
