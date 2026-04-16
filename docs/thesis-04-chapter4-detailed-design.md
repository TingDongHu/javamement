# 第四章 系统详细设计与实现

本章按「数据层—后端—算法—前端—安全—推荐缓存策略」展开，类名与表名与当前仓库实现一致。

## 4.1 数据库设计

### 4.1.1 概念模型

核心实体包括：**用户（users）**、**公司（companies）**、**职位（jobs）**、**简历（resumes）**、**投递（applications）**、**候选人档案（candidate_profiles）**、**会话与消息**、以及**推荐缓存**相关表。用户与角色、公司与职位、用户与简历/档案、投递连接用户—职位—简历等关系。推荐缓存表以「用户 ID / 职位 ID」为外键关联主实体，避免重复计算相似度结果。

### 4.1.2 物理表与迁移

权威定义以 Flyway 脚本为准，路径为：

`backend-java/src/main/resources/db/migration/`

**`V8__recommendation_cache.sql`** 建立 `job_similar_job`、`candidate_job_recommendation`、`recommendation_rebuild_run`；**`V9__employer_matching.sql`** 增加 `employer_job_candidate_recommendation` 与 `jobs.matching_summary`。

向量字段：**`jobs.embedding_vector`**、**`candidate_profiles.embedding_vector`** 以 JSON 文本存储模型名、维度与 `embedding` 数组，与 Python 嵌入返回格式对齐。

### 4.1.3 核心缓存表字段说明

以下字段与索引直接对应 Flyway，便于论文答辩时对照 ER 图与查询优化说明。

**表 `job_similar_job`（职位 → 相似职位 Top-K）**

| 字段 | 类型 | 说明 |
|------|------|------|
| source_job_id | BIGINT | 源职位，FK → jobs，与 target 组成复合主键 |
| target_job_id | BIGINT | 相似目标职位，FK → jobs；约束 source ≠ target |
| score | DOUBLE PRECISION | 余弦相似度等得分 |
| rank | INT | 同一 source 下的排序位次（1..K） |
| updated_at | TIMESTAMPTZ | 行更新时间 |

**索引**：`idx_job_similar_source_rank (source_job_id, rank)` — 读路径按「某职位 + 排序」拉取 Top-K，避免全表扫描。

**表 `candidate_job_recommendation`（候选人 → 推荐职位）**

| 字段 | 类型 | 说明 |
|------|------|------|
| user_id | BIGINT | 候选人用户，FK → users |
| job_id | BIGINT | 推荐职位，FK → jobs |
| score | DOUBLE PRECISION | Python `recommend` 返回的相似度分数 |
| rank | INT | 排序位次 |
| updated_at | TIMESTAMPTZ | 更新时间 |

**索引**：`idx_cjr_user_rank (user_id, rank)` — 「为我推荐职位」按用户取 Top-K。

**表 `employer_job_candidate_recommendation`（雇主职位 → 推荐候选人）**

| 字段 | 类型 | 说明 |
|------|------|------|
| job_id | BIGINT | 已发布职位，FK → jobs |
| user_id | BIGINT | 候选人用户，FK → users |
| score | DOUBLE PRECISION | Java 内向量相似度与混合项后的得分 |
| rank | INT | 排序位次 |
| updated_at | TIMESTAMPTZ | 更新时间 |

**索引**：`idx_ejcr_job_rank (job_id, rank)` — 雇主端列表按职位分页/截断读取。

**表 `recommendation_rebuild_run`（全量重建任务）**

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGSERIAL | 主键 |
| started_at / finished_at | TIMESTAMPTZ | 起止时间 |
| status | VARCHAR(32) | 如 RUNNING / DONE / FAILED |
| message | TEXT | 错误或备注 |
| job_similar_rows / candidate_rec_rows | INT | 统计写入行数（语义见 RECOMMENDATION_CACHE 运维说明） |

### 4.1.4 Flyway 与版本管理

应用启动时 Flyway 按版本号顺序执行迁移，保证开发、测试和生产结构一致。禁止在业务代码中手写 DDL 替代迁移，避免环境漂移。

## 4.2 后端服务设计

### 4.2.1 项目与包结构

后端单模块 Maven 工程，根包 `com.example.job`，入口类 `JobApplication` 位于根包。领域按功能分包，例如：

- `auth`：认证、JWT 过滤器、API Key 过滤器
- `user`、`company`、`job`、`resume`、`application`、`messaging`
- `recommendation`：`RecommendationService`、`RecommendationMutationService`、`RecommendationCacheService`、`EmployerCandidateRecommendationService`、`CandidateEmbeddingService` 等
- `embedding`：`JobEmbeddingService`、矩阵与矩阵构建等
- `ai`：AI 对话、流式接口、Python LLM 客户端
- `admin`：健康检查、Admin 推荐、Admin 嵌入、种子数据等
- `common`：配置、异常、`AfterCommit` 工具等
- `dto`：统一 DTO（方案 B，未按领域拆包）

### 4.2.2 安全与认证（概要）

详见 **§4.5**。Spring Security 配置位于 `SecurityConfig`、`SecurityBeans` 等；JWT 由 `JwtService` 签发与校验；管理员接口可凭 API Key 调用（与 `app.security.api-key` 对齐）。

### 4.2.3 职位与嵌入

- **`JobService`**：职位 CRUD、发布、关闭等；发布后在事务提交后异步触发推荐刷新（见 `AfterCommit` + `RecommendationRefreshService`）。
- **`JobEmbeddingService`**：根据职位当前文本调用 `RecommendationService.buildJobEmbeddingText` 并请求 Python `POST /api/py/embed`，将向量写入 `jobs.embedding_vector`。
- **`JobMatchingSummaryService`**：可选生成匹配摘要后再次触发职位嵌入，保证向量与摘要一致。

### 4.2.4 推荐与缓存

- **`RecommendationMutationService`**：全量重建、单职位/单用户重算、`recomputeForJob` / `recomputeForUser`；候选人全量路径调用 Python `POST /api/py/recommend`；职位相似全量在 **Java 内存** 对合法向量做相似度并写 `job_similar_job`（**不调用 Python**），详见 [RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md)。
- **`RecommendationCacheService`**：读路径查询 `candidate_job_recommendation` 与 `job_similar_job` 等并组装 DTO。
- **`EmployerCandidateRecommendationService`**：读 `employer_job_candidate_recommendation`；缓存为空时 `rebuildCacheFromEmbeddings`；**读路径不调用 Python `candidates-for-job`**。
- **`EmbeddingBackfillService`**：管理员触发批量回填缺失向量。
- **`CandidateEmbeddingService`**：候选人文本嵌入写入 `candidate_profiles.embedding_vector`。

### 4.2.5 管理员接口

基础路径 `/api/v1/admin/recommendations`、`/api/v1/admin/embeddings`：见 RECOMMENDATION_CACHE 第四节表格。

### 4.2.6 核心流程时序

**流程 A：职位发布/更新后触发嵌入与相似、雇主缓存（简化）**

```mermaid
sequenceDiagram
  participant JS as JobService
  participant AC as AfterCommit
  participant RM as RecommendationMutationService
  participant JE as JobEmbeddingService
  participant PY as algorithm_python
  participant DB as PostgreSQL
  JS->>JS: publish_or_save
  JS->>AC: runAsync_recomputeForJob
  AC->>RM: recomputeForJob
  RM->>JE: embed_job_if_needed
  JE->>PY: POST_api_py_embed
  PY-->>JE: embedding_json
  JE->>DB: UPDATE_jobs_embedding_vector
  RM->>RM: Java_similar_TopK_job_similar_job
  RM->>RM: rebuild_employer_cache_for_job
```

**流程 B：雇主查看某职位推荐候选人**

```mermaid
sequenceDiagram
  participant FE as Vue_Frontend
  participant EC as EmployerJobController
  participant SVC as EmployerCandidateRecommendationService
  participant DB as PostgreSQL
  FE->>EC: GET_employer_jobs_jobId_recommended_candidates
  EC->>SVC: listForPublishedJob
  SVC->>DB: SELECT_employer_job_candidate_recommendation
  alt cache_empty
    SVC->>SVC: rebuildCacheFromEmbeddings
    SVC->>DB: INSERT_cache_rows
  end
  SVC-->>FE: RecommendCandidateCardDto_list
```

### 4.2.7 关键代码与配置摘录

**（1）调用 Python 的 `RestTemplate` 超时**

连接超时与读超时由配置项 `app.python.connect-timeout-ms`、`app.python.read-timeout-ms` 注入，避免嵌入或推荐请求无限挂起：

```12:22:backend-java/src/main/java/com/example/job/common/config/HttpClientConfig.java
    @Bean
    public RestTemplate restTemplate(
            @Value("${app.python.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${app.python.read-timeout-ms:120000}") int readTimeoutMs,
            TraceContextInterceptor traceContextInterceptor) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        RestTemplate restTemplate = new RestTemplate(factory);
        restTemplate.getInterceptors().add(traceContextInterceptor);
        return restTemplate;
    }
```

**（2）雇主推荐「先读缓存、空则重建」**

```86:110:backend-java/src/main/java/com/example/job/recommendation/EmployerCandidateRecommendationService.java
    @Transactional(readOnly = true)
    public List<RecommendCandidateCardDto> listForPublishedJob(Long jobId, UserPrincipal principal, int top) {
        Job j = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (j.getStatus() != JobStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "job_not_published");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "no_company"));
        if (j.getCompany() == null || !j.getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        int k = Math.min(Math.max(top, 1), 50);

        List<EmployerJobCandidateRecommendation> cached =
                employerJobCacheRepository.findByJobIdOrderByRankAsc(jobId, PageRequest.of(0, k));
        if (cached.isEmpty()) {
            try {
                self.rebuildCacheFromEmbeddings(jobId);
            } catch (Exception e) {
                log.warn("listForPublishedJob: on-demand employer cache rebuild failed jobId={}", jobId, e);
            }
            cached = self.findCachedForJob(jobId, k);
        }
```

**（3）Docker Compose 中的前端与算法环境变量（节选）**

前端将宿主机 3000 映射到容器 80（Nginx）；算法服务注入 `EMBEDDING_MODEL` 与 `SERVICE_API_KEY`，与 Java 侧 `APP_PYTHON_BASE_URL`、`APP_SECURITY_API_KEY` 配对：

```22:69:docker-compose.yml
  algorithm:
    build:
      context: ./algorithm-python
      dockerfile: Dockerfile
    environment:
      JAVA_BACKEND_URL: http://java:8080
      EMBEDDING_MODEL: ${EMBEDDING_MODEL:-jinaai/jina-embeddings-v2-base-zh}
      ...
      SERVICE_API_KEY: ${SERVICE_API_KEY:-dev-shared-secret}
    ports:
      - "5000:5000"
  ...
  frontend:
    build:
      context: ./frontend-vue
      dockerfile: Dockerfile
    ports:
      - "${FRONTEND_PORT:-3000}:80"
    depends_on:
      - java
```

## 4.3 算法服务设计

Flask 应用提供：

- **`POST /api/py/embed`**：输入文本列表，返回嵌入向量 JSON（与 Java 存储格式一致）。
- **`POST /api/py/recommend`**：候选人职位推荐（Java 侧 `RecommendationService.recommend` 调用）。
- **就绪与健康**：`GET /api/py/health`、`GET /api/py/ready`。
- **LLM**：如 `POST /api/py/llm/chat`（具体路径以 `algorithm-python` 路由与交付文档为准）。

请求头 **`X-API-Key`** 与 Java `app.security.api-key` 及环境变量 `SERVICE_API_KEY` 对齐。默认嵌入模型为 **`jinaai/jina-embeddings-v2-base-zh`**（见 `docker-compose.yml` 与 `embedding_config.py`）。

## 4.4 前端设计

- **HTTP 客户端**：`frontend-vue/src/api/client.ts` 中 `baseURL` 默认为 `/api`，与 Vite 开发代理及 Nginx 生产反代一致。
- **页面**：候选人首页、职位列表与详情、雇主主页、投递与消息、管理页（受 `VITE_ENABLE_ADMIN` 等控制）等。
- **流式 AI**：`fetch` + SSE 解析，URL 基于 `streamApiBase()` 与 `/api` 同源。

## 4.5 安全性设计

### 4.5.1 JWT 流程（概念）

1. 用户通过登录接口提交凭证，服务端校验后由 **`JwtService`** 生成 JWT（内含用户标识、角色、过期时间等声明）。
2. 后续请求在 HTTP 头 `Authorization: Bearer` 后附带 JWT；**`JwtAuthenticationFilter`** 解析并建立 `SecurityContext`。
3. 令牌过期或签名无效时返回 401，前端引导重新登录。

具体密钥来自配置（如 `app.security.jwt-secret` 类配置），**不得**提交到公开仓库；生产环境应使用足够长度随机密钥并定期轮换策略（若实施需配套登出与黑名单方案，本系统以课程设计范围为准）。

### 4.5.2 API Key 与服务间调用

- **Java → Python**：算法路由可要求 **`X-API-Key`**，与 `app.security.api-key`（Compose 中 `APP_SECURITY_API_KEY`）及 algorithm 的 `SERVICE_API_KEY` 一致，防止未授权直接调用嵌入与推荐接口。
- **管理员运维接口**：部分 `/api/v1/admin/**` 支持 API Key 或管理员角色，便于脚本化重建缓存（见 `scripts/*.ps1`）。

### 4.5.3 敏感配置管理

- **数据库密码、JWT 秘钥、OpenAI Key、HF_TOKEN**：仅通过 **环境变量** 或 **本地 `.env`（不提交）** 注入；`docker-compose.yml` 中示例密码仅用于本地开发。
- **生产环境**：应使用密钥管理（如云厂商 Secret Manager）与最小权限数据库账户；本说明书不展开云厂商细节。

## 4.6 推荐缓存与性能策略

三类缓存表职责见 [RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md) 第一节表格。

- **增量**：简历保存后 `recomputeForUser`；职位发布后 `recomputeForJob`。
- **全量**：管理员 `POST /rebuild-full?scope=both|similar|candidate|employer`。
- **分块提交**：相似任务按 `similar-rebuild-chunk-size` 分批 `REQUIRES_NEW` 落库，减轻长事务压力。
- **规模注意**：全量职位相似为 **O(N²·d)** 量级内存计算，职位量极大时需演进 pgvector/ANN（文档已有说明）。

若 Python 未就绪，嵌入失败应记录日志；读推荐仍可能返回空或旧缓存，运维需依赖 `GET /api/py/ready` 做就绪检查。

---

**本章小结**：本章给出了缓存表的字段—索引说明、两条核心时序、关键代码与 Compose 摘录，并单独说明了 JWT、API Key 与密钥管理；实现细节可对照源码与 OpenAPI 复核。
