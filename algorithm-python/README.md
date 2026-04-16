# algorithm-python

在线 **算法服务**（Flask）与 **离线脚本**（数据生成、行业归类、向量回填）。

## 在线服务（P0）

进程入口：`app.py` / 生产用 `wsgi.py` + Gunicorn（见 `Dockerfile`）。

| 端点 | 说明 |
|------|------|
| `GET /api/py/health` | 存活；无需 `X-API-Key` |
| `GET /api/py/ready` | 就绪；模型未加载完返回 503 |
| `POST /api/py/embed` | 请求体 `{"texts":["..."]}` → `embeddings` + `model` |
| `POST /api/py/recommend` | 请求体 `resume`、`top_k`、`jobs`（`id`/`title`/`description`）→ `jobs`（`job_id`/`title`/`score`）；**与 embed 共用 `EMBEDDING_MODEL`**（`embedding_config`） |
| `POST /api/py/llm/chat` | 请求体 `{"messages":[{"role":"system|user|assistant","content":"..."}]}` → `content`、`model`；使用 `.env` 中 `OPENAI_API_BASE`、`OPENAI_API_KEY`、**`MODEL_NAME`（聊天模型，勿与 `EMBEDDING_MODEL` 混用）**；未配置 Key 返回 503 |

**鉴权**：若配置了 `SERVICE_API_KEY` 或 `APP_SECURITY_API_KEY`，则除 `health`/`ready` 外需在请求头携带 `X-API-Key`，与 Java `app.security.api-key` 一致。

**限制**（环境变量）：`RECOMMEND_MAX_JOBS`（默认 500，与 Java `app.recommend.max-jobs` 对齐）、`RECOMMEND_MAX_TOP_K`、`EMBED_MAX_BATCH` 等见 `app.py`。

### 嵌入模型

默认 `jinaai/jina-embeddings-v2-base-zh`（中英双语，见 [Hugging Face](https://huggingface.co/jinaai/jina-embeddings-v2-base-zh)）。加载使用 `trust_remote_code`（`EMBEDDING_TRUST_REMOTE_CODE`，默认开启）。若仓库为 gated，需 `HF_TOKEN` 或 `huggingface-cli login`。换模型后向量维度会变，请在 Java 管理端对 `job_similar_job` 做全量重建（如 `rebuild-full?scope=similar`）。

**缓存与离线**：首次从 HuggingFace 拉取后会缓存在本机（常见为 `~/.cache/huggingface`）。可将 `HF_HOME` 或 `TRANSFORMERS_CACHE` / `HF_HUB_CACHE` 指到固定盘符目录，避免临时目录被清理导致重复下载。完全离线时先用 `huggingface-cli download jinaai/jina-embeddings-v2-base-zh --local-dir D:\models\jina-embeddings-v2-base-zh`（或等价方式）下载到目录，再把 `EMBEDDING_MODEL` 设为该**目录路径**（`embedding_config` 会检测存在目录并规范化路径）。仅在模型已就绪后再设 `HF_HUB_OFFLINE=1`，否则首次安装会失败。

### 本地启动

推荐用 **Conda**（与 PyTorch / 嵌入模型兼容）：在 `.env` 中设置 `CONDA_ENV_NAME=你的环境名` 或 `ALGORITHM_PYTHON=...\python.exe`，然后用仓库根目录 `start-all-dev.cmd` 启动（会读 `algorithm-python/.env` 选择解释器，**优先于** `.venv`）。

或手动：

```bash
cd algorithm-python
conda activate job-rec-lite   # 或你的环境
pip install -r requirements.txt
# 复制 .env.example 为 .env 并填写
python app.py
# 默认 http://127.0.0.1:5000
```

无 Conda 时可用 `python -m venv .venv` 与 `.venv\Scripts\activate`，但若未在 `.env` 指定 `CONDA_ENV_NAME`，脚本仍会优先尝试已存在的 `job-rec-lite` 环境。

### 与 Java 联调

1. Java `application.properties`：`app.python.base-url=http://127.0.0.1:5000`（本机建议用 127.0.0.1，避免 `localhost` 在部分环境下走 IPv6 导致连不上）
2. 若 Java 设置了 `app.security.api-key`（或环境变量 `APP_SECURITY_API_KEY`），`.env` 中设置同名 `SERVICE_API_KEY` 或 `APP_SECURITY_API_KEY`
3. 调用 `POST /api/v1/recommend`（需登录）或 `GET /api/test-algo`（非 prod，测 embed）

### 测试

```bash
pytest tests -q
```

CI 使用 `tests/conftest.py` 中的假嵌入模型，无需下载大模型。

## 离线脚本

| 脚本 | 作用 |
|------|------|
| `scripts/generate_jobs.py` | LLM 生成职位并写入 Java API |
| `scripts/generate_candidates.py` | LLM 批量生成候选人（注册 + 简历 + `candidate_profiles`），供企业端「推荐候选人」联调与压测 |
| `scripts/classify_industry_macro.py` | 回填 `jobs.industry_macro` |
| `scripts/enrich_company_names.py` | 公司名等 enrich |
| `scripts/backfill_job_embeddings.py` | 将 `title`+行业+`description` 嵌入并写入 `jobs.embedding_vector`（JSON：`model`/`dim`/`embedding`） |

数据库连接：环境变量 `DATABASE_URL`（与 Java 一致）。

回填示例：

```bash
python scripts/backfill_job_embeddings.py --limit 500
python scripts/backfill_job_embeddings.py --all-status --dry-run
```

### 候选人种子（企业端推荐）

用于在开发/测试环境批量写入带完整简历与期望信息的候选人，便于验证 Java → Python `POST /api/py/recommend/candidates-for-job` 链路。

**环境变量**（`algorithm-python/.env` 或进程环境）：

| 变量 | 说明 |
|------|------|
| `JAVA_BACKEND_URL` | Java 根地址，如 `http://127.0.0.1:8080`（脚本会调 `/api/v1/auth/register` 等） |
| `OPENAI_API_KEY` / `OPENAI_API_BASE` | 与 `generate_jobs.py` 相同，用于 Chat Completions 生成 JSON |
| `MODEL_NAME` | 聊天模型（勿与 `EMBEDDING_MODEL` 混用） |
| `SEED_CANDIDATE_PASSWORD` | 种子账号密码，默认 `SeedCand123!`，仅用于本地/测试 |

**运行示例**：

```bash
cd algorithm-python
# 先确保 Java 已启动且可访问；若注册被 app.security 限制，需在对应环境放行或走已有白名单
# 无 OPENAI_API_KEY 时可用内置简历文本验证入库（不写大模型）：
python scripts/generate_candidates.py --use-sample-data --count 10
python scripts/generate_candidates.py --dry-run --count 2
python scripts/generate_candidates.py --count 500
python scripts/generate_candidates.py --count 100 --start-index 200
```

邮箱形如 `seed-cand-00001@jobs.local`。若邮箱已存在，脚本会尝试登录后更新简历与档案（幂等重跑）。

**若「没有生成」数据，请排查**：① 启动时脚本会打印 `JAVA_BACKEND_URL` 并检查 `GET /api/health`（连不上则无法注册）；② 未配置 `OPENAI_API_KEY` 时，大模型路径会直接退出，请改用 `--use-sample-data` 或先配置 Key；③ 大模型返回非 JSON 数组时脚本会报错，可重试或换模型；④ 运行前在 `algorithm-python` 目录下执行，以便加载 `.env`。

**运行日志**：默认追加写入 `algorithm-python/logs/generate_candidates.log`（UTF-8），含每条成功/失败与汇总；可用 `--log-file 路径` 指定文件，`--no-log-file` 仅控制台。

**清理种子账号**：删除邮箱形如 `seed-cand-*@jobs.local` 的用户及关联数据时，可在开发库执行 `scripts/delete_seed_candidates.sql`（见文件内注释；PostgreSQL）。

**雇主侧职位-候选人推荐缓存**：表 `employer_job_candidate_recommendation` 按 `job_id` 缓存匹配结果。大批量新候选人入库后，旧缓存可能不包含新用户。测试某职位前可删除该 job 对应行，或仅在开发环境清空整张表。详见 `backend-java/RECOMMENDATION_CACHE.md` 中「企业端：职位 → 候选人推荐缓存」。

**验证**：在种子少量账号（如 `--count 3`）后查库 `users` / `resumes` / `candidate_profiles` 与用户 id 一致；企业端打开目标职位「推荐候选人」，清缓存后应能列出候选人且无 `no_candidates_with_resume_text`（需 Python 与嵌入模型可用）。

## Docker

仓库根目录 `docker-compose.yml` 中 `algorithm` 服务构建本目录；Java 通过 `APP_PYTHON_BASE_URL=http://algorithm:5000` 访问。
