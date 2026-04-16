# Job Recommendation Lite — 技术交付说明

本文档面向**交付验收、运维部署与二次开发**，说明系统组成、运行依赖、配置要点与排障入口。表结构、全量 API 以 **Flyway 迁移**与 **OpenAPI（Swagger）** 为准；推荐缓存细节见专项文档链接。

---

## 1. 项目概述

- **业务域**：招聘场景下的职位发布、投递、消息、AI 辅助对话，以及基于**向量嵌入**的职位相似度与候选人/职位匹配推荐（候选人侧、企业侧）。
- **形态**：前后端分离 + 独立算法服务。
  - **前端**：Vue 3 SPA（Vite），默认开发端口 **5173**。
  - **后端**：Spring Boot 单体 API，默认 **8080**。
  - **算法服务**：Flask（`algorithm-python`），默认 **5000**，提供嵌入、推荐打分、LLM 聊天代理等。
  - **数据库**：PostgreSQL（生产/本地持久化）；单元测试使用 H2 内存库。

---

## 2. 仓库结构

| 路径 | 说明 |
|------|------|
| [`frontend-vue/`](../frontend-vue/) | 前端：Vue 3、TypeScript、Pinia、vue-i18n、axios；构建工具 Vite。 |
| [`backend-java/`](../backend-java/) | 后端：Spring Boot 3.4、Java 21、JPA、Flyway、Spring Security（JWT）、Springdoc OpenAPI。 |
| [`algorithm-python/`](../algorithm-python/) | 算法：Flask、`sentence-transformers` 嵌入；`embedding_config` 与 Java 共用向量 JSON 约定。 |
| [`docker-compose.yml`](../docker-compose.yml) | 可选编排：`postgres`、`algorithm`、`java` 三服务。 |
| [`scripts/`](../scripts/) | 如 `start-all-dev.ps1` 本机多窗口启动脚本。 |

---

## 3. 逻辑架构

下图描述**主要运行时依赖**与数据流（端口为默认本地开发值）。

```mermaid
flowchart LR
  subgraph client [浏览器]
    FE[Vue_SPA]
  end
  subgraph java [Spring_Boot]
    API[REST_API]
    SEC[JWT_and_AdminKey]
  end
  subgraph py [algorithm-python]
    FL[Flask]
    EMB[Embed_and_Recommend_LLM]
  end
  DB[(PostgreSQL)]
  FE -->|HTTP_/api| API
  API --> SEC
  API --> DB
  API -->|embed_recommend_llm| FL
  FL --> EMB
```

**边界说明**：

- **浏览器只访问 Java**：前端 axios 基址为 `/api`（由 Vite 代理到 Java），见 [`frontend-vue/src/api/client.ts`](../frontend-vue/src/api/client.ts)。
- **Java 调用 Python**：嵌入、候选人推荐、LLM 等通过 `app.python.base-url` 访问 `POST /api/py/*`；**健康检查**可用匿名 `GET /api/py/health`、`GET /api/py/ready`。
- **预计算表 vs 实时 Python**：职位相似、候选人职位推荐、雇主侧候选人 Top-K 等**缓存表**的写入策略、管理员重建接口，见 [`backend-java/RECOMMENDATION_CACHE.md`](../backend-java/RECOMMENDATION_CACHE.md)。

---

## 4. 技术栈与版本（摘要）

| 组件 | 技术 | 参考 |
|------|------|------|
| 前端 | Vue 3.5、Vite 5、TypeScript 5.6 | [`frontend-vue/package.json`](../frontend-vue/package.json) |
| 后端 | Spring Boot 3.4、Java 21、Flyway、JJWT | [`backend-java/pom.xml`](../backend-java/pom.xml) |
| 算法 | Python 3、Flask、sentence-transformers | [`algorithm-python/requirements.txt`](../algorithm-python/requirements.txt) |
| DB | PostgreSQL 16（Docker 镜像 `pgvector/pgvector:pg16`） | [`docker-compose.yml`](../docker-compose.yml) |

---

## 5. 数据与迁移

- **迁移脚本**：[`backend-java/src/main/resources/db/migration/`](../backend-java/src/main/resources/db/migration/)（`V1__init.sql` … `V10__*` 等）。
- **权威来源**：表结构、索引与约束以 Flyway 迁移为准；**勿**以本文档为 DDL 依据。
- **向量相关**（概念）：`jobs.embedding_vector`、`candidate_profiles.embedding_vector` 存 JSON（`model`、`dim`、`embedding` 数组）；推荐缓存表见 [`RECOMMENDATION_CACHE.md`](../backend-java/RECOMMENDATION_CACHE.md)。

---

## 6. 关键业务链路（实现索引）

| 主题 | 说明 | 代码入口（示例） |
|------|------|------------------|
| 认证 | JWT；角色含候选人 / 雇主 | `com.example.job.common.config.SecurityConfig`、`com.example.job.auth.JwtAuthenticationFilter`、各 Controller |
| 职位发布 | 发布后异步 `recomputeForJob`；嵌入职位向量 | [`JobService`](../backend-java/src/main/java/com/example/job/job/JobService.java)、[`JobEmbeddingService`](../backend-java/src/main/java/com/example/job/embedding/JobEmbeddingService.java)、[`RecommendationMutationService`](../backend-java/src/main/java/com/example/job/recommendation/RecommendationMutationService.java) |
| 候选人嵌入 | 简历/资料变更后 `embedAndSave` | [`CandidateEmbeddingService`](../backend-java/src/main/java/com/example/job/recommendation/CandidateEmbeddingService.java) |
| 雇主「推荐候选人」 | 读/写 `employer_job_candidate_recommendation`；空缓存时按需重建、Python READY 时职位/候选人补嵌与 Top-K | [`EmployerCandidateRecommendationService`](../backend-java/src/main/java/com/example/job/recommendation/EmployerCandidateRecommendationService.java) |
| 前端雇主页 | 选择职位加载推荐 | [`frontend-vue/src/views/EmployerHome.vue`](../frontend-vue/src/views/EmployerHome.vue) |

---

## 7. 配置清单（交付）

**请勿将生产密钥写入文档或提交到 Git；** 示例值仅作占位。

### 7.1 Java（`backend-java`）

| 配置项 | 含义（摘要） |
|--------|----------------|
| `server.port` | HTTP 端口，默认 `8080` |
| `spring.profiles.active` | 默认 `localpg`（PostgreSQL 本地）；测试为 `test`；Docker 见 `docker`/`prod` |
| `spring.datasource.*` | 见 `application-localpg.properties` / `application-docker.properties` |
| `app.python.base-url` | 算法服务根 URL，如 `http://127.0.0.1:5000`（建议用 IPv4 字面量避免 IPv6 问题） |
| `app.python.connect-timeout-ms` / `read-timeout-ms` | 调用 Python 的超时 |
| `app.security.api-key` | 与算法服务 `SERVICE_API_KEY` / `APP_SECURITY_API_KEY` 对齐；管理端 `X-API-Key` |
| `app.jwt.secret` / `app.jwt.expiration-ms` | JWT 签发 |
| `app.cors.allowed-origins` | 浏览器 Origin 白名单，需与前端访问地址一致 |
| `app.recommend.*` | 推荐 Top-K、全量重建分块、雇主缓存条数等 | 

完整默认项见 [`backend-java/src/main/resources/application.properties`](../backend-java/src/main/resources/application.properties)。

### 7.2 algorithm-python

| 变量 | 含义（摘要） |
|------|----------------|
| `FLASK_PORT` / 进程监听 | 默认 `5000` |
| `EMBEDDING_MODEL` | HuggingFace ID 或本地目录；相对路径相对 `algorithm-python` 根目录，见 [`embedding_config.py`](../algorithm-python/embedding_config.py) |
| `SERVICE_API_KEY` / `APP_SECURITY_API_KEY` | 与 Java `app.security.api-key` 一致时，`POST /api/py/*`（除 health/ready）需 Header `X-API-Key` |
| `OPENAI_API_BASE` / `OPENAI_API_KEY` / `MODEL_NAME` | LLM 聊天（`POST /api/py/llm/chat`），与嵌入模型无关 |

示例见 [`algorithm-python/.env.example`](../algorithm-python/.env.example)；详细端点表见 [`algorithm-python/README.md`](../algorithm-python/README.md)。

### 7.3 前端（`frontend-vue`）

| 变量 / 行为 | 含义 |
|-------------|------|
| `VITE_API_BASE_URL` | 未设时 axios 使用相对路径 `/api`，由 Vite 代理到 Java |
| `VITE_API_TARGET` | Vite dev 代理目标，默认 `http://localhost:8080` |

见 [`frontend-vue/vite.config.ts`](../frontend-vue/vite.config.ts)、[`frontend-vue/src/api/client.ts`](../frontend-vue/src/api/client.ts)。

---

## 8. 部署方式

### 8.1 Docker Compose（全栈）

- 文件：[`docker-compose.yml`](../docker-compose.yml)。
- 服务：`postgres`（健康检查）→ `algorithm` → `java`；`java` 环境变量示例：`SPRING_DATASOURCE_URL`、`APP_PYTHON_BASE_URL=http://algorithm:5000`、`APP_SECURITY_API_KEY` 与算法侧 `SERVICE_API_KEY` 对齐。
- 前端**不在** compose 内，需单独 `npm run dev` 或 `npm run build` + 静态托管。

### 8.2 本机开发（多进程）

- 一键步骤与 Conda 说明：[`LOCAL_DEV_START.md`](../LOCAL_DEV_START.md)。
- PostgreSQL 持久化与 `localpg`：[`backend-java/LOCAL_PERSIST.md`](../backend-java/LOCAL_PERSIST.md)。

---

## 9. 运维与排障

| 现象 | 建议 |
|------|------|
| 嵌入/推荐失败 | 确认 `GET {app.python.base-url}/api/py/ready` 返回 `READY`（503 表示模型未加载完） |
| Java 连不上 Python | 检查防火墙、端口、`127.0.0.1` vs `localhost`、以及 `app.python.base-url` |
| 401 on Python | 核对 `X-API-Key` 与 Java `app.security.api-key`、算法 `.env` |
| 推荐列表为空 | 确认职位/候选人 `embedding_vector` 已写入且维度一致；雇主侧逻辑与自愈见 [`EmployerCandidateRecommendationService`](../backend-java/src/main/java/com/example/job/recommendation/EmployerCandidateRecommendationService.java)；全量/回填见 [`RECOMMENDATION_CACHE.md`](../backend-java/RECOMMENDATION_CACHE.md) 与管理员接口 `POST /api/v1/admin/recommendations/rebuild-full`、`POST /api/v1/admin/embeddings/backfill-missing` |

---

## 10. API 文档（OpenAPI）

- 后端集成 **Springdoc OpenAPI**（`springdoc-openapi-starter-webmvc-ui`）。
- 本地启动 Java 后，在浏览器打开：**`http://localhost:8080/swagger-ui.html`**（若重定向，以实际 Swagger UI 地址为准）。
- 多数业务接口需 **Bearer JWT**；`/api/v1/admin/**` 需 **ADMIN 角色**或 **`X-API-Key`**（与 `app.security.api-key` 一致）。

---

## 11. 测试命令（摘要）

| 模块 | 命令 |
|------|------|
| 后端 | `cd backend-java && mvn test` |
| 算法 | `cd algorithm-python && pytest tests -q` |
| 前端 | `cd frontend-vue && npm test` |

---

## 12. 相关文档索引

| 文档 | 内容 |
|------|------|
| [`LOCAL_DEV_START.md`](../LOCAL_DEV_START.md) | 本地一键启动、手动命令 |
| [`backend-java/LOCAL_PERSIST.md`](../backend-java/LOCAL_PERSIST.md) | PostgreSQL 持久化、`localpg` |
| [`algorithm-python/README.md`](../algorithm-python/README.md) | HTTP 端点、嵌入模型、离线脚本 |
| [`backend-java/RECOMMENDATION_CACHE.md`](../backend-java/RECOMMENDATION_CACHE.md) | 推荐表、全量重建、管理员 scope |

---

## 13. 附录：术语

| 术语 | 说明 |
|------|------|
| embedding / 向量 | 文本经模型得到的稠密向量；存 JSON 于 `embedding_vector` 字段 |
| Top-K | 相似度排序后取前 K 条 |
| Flyway | 数据库版本迁移工具，启动时执行 `db/migration` |
| Spring Profile | 如 `localpg`、`test`、`docker`，用于切换数据源与配置 |

---

*文档版本：与仓库当前代码同步维护；若行为变更，请优先更新对应模块 README 与本节索引。*
