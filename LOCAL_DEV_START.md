# 本地开发：一键启动与手动命令

联调需要 **PostgreSQL**（或 Docker 中的 `postgres`）、**algorithm-python**（5000）、**backend-java**（8080）、**frontend-vue**（5173）。

---

## 方式一：一键启动（推荐）

在仓库根目录 `F:\Claude`：

1. **双击** `start-all-dev.cmd`  
   - 或在 PowerShell 中执行：

```powershell
cd F:\Claude
.\scripts\start-all-dev.ps1
```

2. **同时启动本机 Postgres 容器**（可选，需已安装 Docker）：

```powershell
.\scripts\start-all-dev.ps1 -WithPostgres
```

脚本会打开 **三个独立的 PowerShell 窗口**，分别运行算法、Java、前端，便于看日志。

**算法 Python 默认**使用 **conda 环境 `job-rec-lite`**（依次尝试 `%USERPROFILE%\.conda\envs\job-rec-lite`、`%USERPROFILE%\anaconda3\envs\job-rec-lite`、`%ProgramData%\anaconda3\envs\job-rec-lite` 等路径）。

### 覆盖默认 Python（可选）

改用项目 `.venv`：

```powershell
.\scripts\start-all-dev.ps1 -AlgorithmPython "F:\Claude\algorithm-python\.venv\Scripts\python.exe"
```

或使用任意解释器（会话级环境变量，优先级与 `-AlgorithmPython` 相同、早于 job-rec-lite）：

```powershell
$env:ALGORITHM_PYTHON = "D:\tools\python311\python.exe"
.\scripts\start-all-dev.ps1
```

**选择顺序**（未指定 `-AlgorithmPython` 时）：`ALGORITHM_PYTHON` → **conda `job-rec-lite`** → `algorithm-python\.venv\Scripts\python.exe` → `PATH` 上的 `python`。

---

## 方式二：手动分步启动

### 1. 数据库

```powershell
cd F:\Claude
docker compose up -d postgres
```

说明见 `backend-java/LOCAL_PERSIST.md`。默认库：`localhost:5432`，库名 `jobdb`，用户/密码 `job`/`job`（与 `application-localpg.properties` 一致）。

**推荐与相似职位缓存**：请确认 Flyway 已执行 **`V8__recommendation_cache.sql`**（表 `candidate_job_recommendation`、`job_similar_job`）。首次部署或空表时，需在管理端触发 **「推荐全量重建」**（或等价后台任务），否则首页/候选人中心/职位详情的预计算推荐与相似列表会一直为空；仅执行迁移而未重建不会自动生成向量缓存数据。

### 2. 算法服务（Flask）

```powershell
cd F:\Claude\algorithm-python
# 任选其一 Python（需已 pip install -r requirements.txt 或在 conda 中装好依赖）
python app.py
# 或: & "$env:USERPROFILE\.conda\envs\job-rec-lite\python.exe" app.py
```

- 默认：<http://127.0.0.1:5000>  
- 健康检查：<http://127.0.0.1:5000/api/py/health>  
- 详情：`algorithm-python/README.md`

### 3. Java 后端

```powershell
cd F:\Claude\backend-java
mvn spring-boot:run -DskipTests
```

- 默认：<http://localhost:8080>  
- 健康检查：<http://localhost:8080/actuator/health>  
- 通过 `application.properties` 连接 `app.python.base-url=http://127.0.0.1:5000`（默认避免 Windows 上 `localhost`→IPv6 与 Flask 监听不一致）

### 4. 前端

```powershell
cd F:\Claude\frontend-vue
npm install   # 首次
npm run dev
```

- 开发地址：<http://localhost:5173/>（建议使用 `localhost`，与 Vite 监听方式一致）  
- `/api` 会代理到 `http://localhost:8080`（见 `vite.config.ts`）

---

## 鉴权与联调注意

- Java `app.security.api-key`（如默认 `dev-seed-key-change-me`）需与 `algorithm-python` 的 `SERVICE_API_KEY` / `APP_SECURITY_API_KEY` **一致**，否则调用 `/api/py/embed`、`/api/py/recommend`、`/api/py/llm/chat` 会被拒。
- **大模型（JD 解读、简历建议、侧边栏多轮等）**：仅在 `algorithm-python/.env` 配置 `OPENAI_API_KEY`、`OPENAI_API_BASE`（可选）、`MODEL_NAME`（聊天模型）；Java **不再**单独配置 OpenAI。
- 前端「职位推荐」走 `POST /api/v1/recommend`，一般需要 **登录后的 JWT**。

---

## 验证

| 服务 | URL |
|------|-----|
| 算法 | `GET http://127.0.0.1:5000/api/py/health` |
| 后端 | `GET http://localhost:8080/actuator/health` |
| 前端 | 浏览器打开 `http://localhost:5173/` |

---

## 停止服务

在各服务对应的 PowerShell 窗口中按 **Ctrl+C**。若需结束占用端口的进程，可在 PowerShell 中按端口查 PID 后结束进程（本笔记不展开，避免误杀系统进程）。
