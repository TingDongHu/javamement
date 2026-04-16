# 推荐缓存架构（企业相似职位 + 候选人职位推荐）

本文说明两类预计算表、全量/增量链路、管理员接口与运维要点。用户端只读库，不直接调用 algorithm-python。

## 1. 数据表

| 表 | 用途 |
|----|------|
| `job_similar_job` | 职位 → 相似职位 Top-K（源为已发布职位） |
| `candidate_job_recommendation` | 候选人用户 → 推荐职位 Top-K |
| `employer_job_candidate_recommendation` | 企业某职位 → 推荐候选人 Top-K（按 `job_id` 缓存，见下节） |

## 2. 候选人侧

**向量模型**：与 `POST /api/py/embed`、职位 `embedding_vector` 回填共用 **`algorithm-python` 的 `EMBEDDING_MODEL`**（`embedding_config`，默认 Jina 中英）。Java 只传简历文本与职位列表，**相似度计算在 Python** 内完成。更换嵌入模型后请 **重启 algorithm-python**，并对 `candidate_job_recommendation` 做 **`rebuild-full?scope=candidate`**（或 `both`），否则库中仍是旧模型下的分数。

### 全量（存量用户）

[`RecommendationMutationService.performFullRebuild`](src/main/java/com/example/job/recommendation/RecommendationMutationService.java) 在 `scope` 为 `both` 或 `candidate` 时：

1. 按 scope 清空对应表（见下节「管理员」）。
2. 遍历有非空简历全文的用户，再遍历 `CandidateProfile`，对尚未处理的用户用 [`CandidateRecommendTextBuilder`](src/main/java/com/example/job/recommendation/CandidateRecommendTextBuilder.java) 组包。
3. 调用 Python `POST /api/py/recommend`（[`RecommendationService.recommend`](src/main/java/com/example/job/recommendation/RecommendationService.java)），写入 `candidate_job_recommendation`。

### 增量（新用户或资料变更）

[`ResumeService`](src/main/java/com/example/job/resume/ResumeService.java) 在简历保存等操作后：`com.example.job.common.util.AfterCommit.runAsync(() -> recommendationRefreshService.recomputeForUser(uid))`。

[`recomputeForUser`](src/main/java/com/example/job/recommendation/RecommendationMutationService.java) 在文本为空时删除该用户缓存行；否则再次调用 `recommend` 并 `replaceCandidateRows`。

### 读路径

[`RecommendationCacheService.listRecommendationsForUser`](src/main/java/com/example/job/recommendation/RecommendationCacheService.java) 只查 `candidate_job_recommendation` + 已发布职位。

### 企业侧：职位 → 候选人推荐缓存（`employer_job_candidate_recommendation`）

**租户与 API**：当前企业账号为公司 **owner**（`companies.owner_user_id`）。[`GET /api/v1/employer/jobs/{jobId}/recommended-candidates`](src/main/java/com/example/job/job/EmployerJobController.java) 仅允许 **本公司已发布职位**：服务端校验 `job.company` 与当前用户公司一致，否则 `403`。

**预计算（与 `job_similar_job` 一致）**：依赖 `jobs.embedding_vector` 与 `candidate_profiles.embedding_vector`（与职位回填相同 JSON：`embedding` 数组）。[`EmployerCandidateRecommendationService.rebuildCacheFromEmbeddings`](src/main/java/com/example/job/recommendation/EmployerCandidateRecommendationService.java) 在 Java 内对已归一化向量做点积（余弦）+ 期望城市混合分，写入 `employer_job_candidate_recommendation`。**读路径不再调用 Python `candidates-for-job`**；若某职位尚无缓存行，[`listForPublishedJob`](src/main/java/com/example/job/recommendation/EmployerCandidateRecommendationService.java) 会**当场调用一次** `rebuildCacheFromEmbeddings` 后返回结果（职位无向量等导致仍为 0 条时仍为空）。

**职位向量**：[`JobEmbeddingService`](src/main/java/com/example/job/embedding/JobEmbeddingService.java) 在 [`recomputeForJob`](src/main/java/com/example/job/recommendation/RecommendationMutationService.java) 开头调用 `POST /api/py/embed`，按 [`RecommendationService.buildJobEmbeddingText`](src/main/java/com/example/job/recommendation/RecommendationService.java)（标题 + 行业/摘要或描述）写入 `jobs.embedding_vector`。发布/已发布职位编辑后异步 `recomputeForJob`；[`JobMatchingSummaryService`](src/main/java/com/example/job/job/JobMatchingSummaryService.java) 生成 `matching_summary` 后会再触发一次 `recomputeForJob`，使嵌入与摘要一致。

**候选人向量**：[`CandidateEmbeddingService`](src/main/java/com/example/job/recommendation/CandidateEmbeddingService.java) 在简历/资料变更后由 [`recomputeForUser`](src/main/java/com/example/job/recommendation/RecommendationMutationService.java) 触发，调用 `POST /api/py/embed` 单次写入 `candidate_profiles.embedding_vector`。`recomputeForJob` 在写完 `job_similar_job` 后追加该职位的雇主侧缓存重建。

**运维与种子数据**：批量新增候选人后需回填候选人向量（可扩展脚本或逐用户触发 `embedAndSave`），再 `POST /api/v1/admin/recommendations/rebuild-full?scope=employer`（**纯 Java**，逐已发布职位重算）。清空缓存：`clear-caches?scope=employer`。

## 3. 企业侧（职位相似）

### 全量

`performFullRebuild` 在 `scope` 为 `both` 或 `similar` 时：读取所有 **已发布** 且 **`jobs.embedding_vector` 合法、同维** 的职位，在**全库**有向量的职位之间做余弦相似度，再取每个 source 的 Top-K，写入 `job_similar_job`。**不调用 Python**（纯 Java 内存计算）。  
若有效向量少于 2 条，全量相似会跳过并打 WARN，需先执行 `algorithm-python/scripts/backfill_job_embeddings.py` 等回填向量。

边按 `app.recommend.similar-rebuild-chunk-size` 控制：**每积累多少条 source 的边**后做一次 `REQUIRES_NEW` 落库（避免长事务），与旧版「HTTP 每批条数」含义不同。

### 增量（发布）

[`JobService.publish`](src/main/java/com/example/job/job/JobService.java) 提交事务后异步 `recomputeForJob`：用 **embedding 向量**与**其余已发布职位**（同样有向量且维度一致）算余弦 Top-K 写库；**不调用 Python**。若当前职位无有效 embedding，会清空该 source 的相似行并打 WARN。

### 读路径

[`RecommendationCacheService.listSimilarJobs`](src/main/java/com/example/job/recommendation/RecommendationCacheService.java)。

## 4. 管理员接口

基础路径：`/api/v1/admin/recommendations` 与 **`/api/v1/admin/embeddings`**，需 `ADMIN` 角色或 `API`（如 `X-API-Key`），与现有安全配置一致。

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/embeddings/backfill-missing?includeDraftJobs=false` | **异步**回填缺失向量：已发布职位（默认）+ `candidate_profiles` 中 `embedding_vector` 为空的用户；调 Java [`EmbeddingBackfillService`](src/main/java/com/example/job/recommendation/EmbeddingBackfillService.java) → Python `POST /api/py/embed`。完成后按需再 `POST /rebuild-full`（`similar` / `candidate` / `employer`） |
| POST | `/rebuild-full?scope=both` | 异步全量重建。`scope`：`both`（默认，仅 `job_similar_job` + `candidate_job_recommendation`）、`similar`、`candidate`、`employer`（雇主侧 `employer_job_candidate_recommendation`） |
| POST | `/clear-caches?scope=both` | 仅清空表，不重算。`scope` 同上；`employer` 仅清雇主职位-候选人缓存表 |
| POST | `/recompute-job/{jobId}` | 单职位相似增量 |
| POST | `/recompute-user/{userId}` | 单用户候选人推荐增量 |
| GET | `/rebuild-status/{id}` / `/rebuild-status` | 查询重建任务状态 |

清库范围：`both` 清空 `job_similar_job` 与 `candidate_job_recommendation`（**不含**雇主表）；`similar` 仅 `job_similar_job`；`candidate` 仅 `candidate_job_recommendation`；`employer` 仅 `employer_job_candidate_recommendation`。

## 5. 运维检查（全量前）

### 为所有职位写入向量（全库回填）

在 **`algorithm-python` 环境可正常加载 PyTorch** 的前提下，仓库根目录执行：

`.\scripts\backfill-all-job-embeddings.ps1`

（内部为 `backfill_job_embeddings.py --all-status`，覆盖 **所有状态** 的 `jobs`；若只需已发布，可改用该脚本参数或仅跑默认不带 `--all-status` 的 Python 命令。`DATABASE_URL` 见 `algorithm-python/.env`。使用的 Python 由 **`algorithm-python/.env` 中 `CONDA_ENV_NAME` 或 `ALGORITHM_PYTHON`** 决定，与 `start-all-dev` 一致，优先于 `.venv`。）

### 一键触发「仅职位相似」全量（embedding 方案）

后端已监听 `8080` 且 `app.security.api-key` 与请求头 `X-API-Key` 一致时，在仓库根目录执行：

`.\scripts\rebuild-similar-full.ps1`

（会轮询 `rebuild-status/{runId}` 直至 `DONE` / `FAILED`。）环境变量可选：`JAVA_BASE_URL`、`APP_SECURITY_API_KEY`。

### 一键触发「仅候选人推荐」全量（新嵌入模型）

需 **Java :8080** 与 **algorithm-python :5000**（全量会调 `POST /api/py/recommend`）。仓库根目录：

`.\scripts\rebuild-candidate-full.ps1`

换模型后应用此脚本或 `rebuild-full?scope=candidate`，以用新向量分数覆盖 `candidate_job_recommendation`。

1. **候选人推荐**仍依赖 **algorithm-python**（`POST /api/py/recommend`）：需已启动且与 `app.python.base-url`、API 密钥一致。  
   **职位相似全量**已改为读 DB 的 `embedding_vector`，**不要求** Python 参与相似计算。
2. **向量回填**：全量相似前，**已发布**职位应有 **`embedding_vector`**（与回填脚本使用同一嵌入模型、维度一致）。否则全量相似会跳过或边数极少。
3. **规模**：全量相似在内存中对 **N 个有向量职位**做 **O(N²·d)** 级别的两两比较（d 为维度）。职位量极大时需后续演进为 pgvector / ANN 或分批索引，当前实现面向中等规模库。
4. **长事务**：全量相似仍为「每积累 `similar-rebuild-chunk-size` 条 source 的边后 `REQUIRES_NEW` 写入」，避免单事务过大。
5. 全量完成后查看 `recommendation_rebuild_run` 为 `DONE`；`job_similar_rows` 为 **边表行数**（约「有向量的 source 数 × top_k」量级），不是 distinct source 数。
6. `app.recommend.max-jobs` 仅约束 **候选人** `recommend()` 每次带多少条在招职位进向量池，与职位相似全量无关。
7. `app.recommend.similar-batch-max-jobs` 与 Python `RECOMMEND_MAX_JOBS` 仍用于 **若仍调用** `job-similar-batch` / `job-similar-one` 的脚本或调试；Java 默认全量/增量相似路径已不依赖。

## 6. 常见误解

| 误解 | 说明 |
|------|------|
| 「max-jobs=500 所以全量只算 500 个职位」 | **错误**。旧版曾用「只取第一页」导致只覆盖前 500；当前相似全量基于 **已存向量** 的全库 Top-K，不再受「每批 HTTP 500 条」限制。 |
| 「jobSimilarRows 应等于职位数」 | **错误**。该字段是 **`job_similar_job` 行数**（每条边一行），通常约为「有边的 source 数 × top_k」量级。 |
| 「草稿/关闭的职位也要算相似」 | 当前 **仅 PUBLISHED** 参与全量与读路径；若需包含其它状态，属产品变更。 |
