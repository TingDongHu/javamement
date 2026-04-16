# Job Recommendation Lite — 迁移部署指南

本文档详细介绍如何将项目迁移部署到新设备上，包括环境准备、配置说明、部署步骤和验证方法。

---

## 目录

1. [环境要求](#1-环境要求)
2. [部署方式选择](#2-部署方式选择)
3. [Docker Compose 部署（推荐）](#3-docker-compose-部署推荐)
4. [本地手动部署](#4-本地手动部署)
5. [配置详解](#5-配置详解)
6. [数据迁移](#6-数据迁移)
7. [验证与排障](#7-验证与排障)
8. [常见问题](#8-常见问题)

---

## 1. 环境要求

### 1.1 基础环境

| 组件 | 最低版本 | 推荐版本 |
|------|----------|----------|
| **Docker** | Docker 20.10+ | Docker Desktop latest |
| **Docker Compose** | v2.0+ | v2.20+ |
| **Node.js** | 18.0+ | 20.x LTS |
| **Java** | 21 | 21 LTS |
| **Python** | 3.10+ | 3.11 |
| **Maven** | 3.9+ | 3.9.x |
| **PostgreSQL 客户端** | psql 15+ | 16（可选） |

### 1.2 Windows 环境

- Windows 10/11
- PowerShell 5.1+（建议 PowerShell 7）
- 建议使用 **Docker Desktop for Windows**（启用 WSL2 后端）

### 1.3 资源要求

| 服务 | CPU | 内存 | 磁盘 |
|------|-----|------|------|
| PostgreSQL | 1核 | 2GB | 10GB+ |
| algorithm-python | 2核+ | 4GB+ | 3GB（模型）|
| Java 后端 | 1核 | 1GB | 1GB |
| 前端（静态） | - | - | 500MB |

**推荐：至少 8GB 内存，16GB 更佳**（向量模型加载需要较大内存）

---

## 2. 部署方式选择

### 方式一：Docker Compose（推荐）

- ✅ 一键部署，自动配置
- ✅ 环境隔离，依赖自包含
- ✅ 快速启动和停止
- ⚠️ 需要 Docker 运行环境
- ⚠️ 资源占用较高

### 方式二：本地手动部署

- ✅ 资源占用可控
- ✅ 便于开发调试
- ⚠️ 需要手动安装所有依赖
- ⚠️ 配置较复杂

---

## 3. Docker Compose 部署（推荐）

### 3.1 准备项目文件

将整个项目目录复制到目标设备：

```bash
# 方式一：复制整个项目目录
cp -r /path/to/FClaude F:\
# 或
scp -r user@source:/path/to/project F:\
```

### 3.2 配置环境变量

在项目根目录创建 `.env` 文件（可选，如需自定义）：

```bash
# 复制示例配置
cp algorithm-python/.env.example algorithm-python/.env
```

编辑 `algorithm-python/.env`，根据需要修改：

```bash
# API 密钥（必须与 Java 后端一致）
SERVICE_API_KEY=your-secret-key
APP_SECURITY_API_KEY=your-secret-key

# OpenAI 配置（如使用 LLM 功能）
OPENAI_API_KEY=sk-your-key
OPENAI_API_BASE=https://api.openai.com/v1
MODEL_NAME=gpt-4o-mini

# 嵌入模型（可选，使用默认配置可跳过）
EMBEDDING_MODEL=jinaai/jina-embeddings-v2-base-zh

# 前端端口
FRONTEND_PORT=3000
```

### 3.3 启动服务

```powershell
# 在项目根目录执行
cd F:\Claude
docker compose up -d --build
```

或分步骤启动：

```powershell
# 只启动数据库
docker compose up -d postgres

# 启动所有服务（首次构建）
docker compose up -d --build
```

### 3.4 服务端口

| 服务 | 端口 | 说明 |
|------|------|------|
| 前端 Nginx | 3000 | 浏览器访问地址 |
| Java 后端 | 8080 | API 服务 |
| 算法服务 | 5000 | 嵌入/推荐/LLM |
| PostgreSQL | 5432 | 数据库 |

### 3.5 停止服务

```powershell
docker compose down          # 停止服务
docker compose down -v       # 停止并删除数据卷（慎用）
```

---

## 4. 本地手动部署

### 4.1 安装依赖

#### 4.1.1 安装 Node.js

下载安装：https://nodejs.org/

验证安装：
```powershell
node -v   # 应显示 v20.x
npm -v
```

#### 4.1.2 安装 Java 21

下载安装：https://adoptium.net/temurin/releases/

验证安装：
```powershell
java -version   # 应显示 21
mvn -v          # Maven 3.9+
```

#### 4.1.3 安装 Python

下载安装：https://www.python.org/downloads/

验证安装：
```powershell
python --version   # 应显示 3.10+
```

建议使用 **Conda** 管理 Python 环境：

```powershell
# 创建项目专用环境
conda create -n job-rec-lite python=3.11
conda activate job-rec-lite
```

#### 4.1.4 安装 PostgreSQL

**方式一：Docker（推荐）**

```powershell
docker run -d \
  --name job-postgres \
  -e POSTGRES_USER=job \
  -e POSTGRES_PASSWORD=job \
  -e POSTGRES_DB=jobdb \
  -p 5432:5432 \
  pgvector/pgvector:pg16
```

**方式二：本地安装**

下载：https://www.postgresql.org/download/windows/

安装时设置：
- 端口：5432
- 用户名：job
- 密码：job
- 数据库：jobdb

### 4.2 配置环境变量

在 `algorithm-python/` 目录下创建 `.env` 文件：

```bash
# 服务端口
FLASK_PORT=5000
JAVA_BACKEND_URL=http://localhost:8080

# API 密钥（必须与 Java 后端一致）
SERVICE_API_KEY=dev-seed-key-change-me
APP_SECURITY_API_KEY=dev-seed-key-change-me

# OpenAI 配置（如需要 LLM 功能）
OPENAI_API_KEY=sk-your-key
OPENAI_API_BASE=https://api.openai.com/v1
MODEL_NAME=gpt-4o-mini

# 嵌入模型
EMBEDDING_MODEL=jinaai/jina-embeddings-v2-base-zh

# 推荐最大职位数
RECOMMEND_MAX_JOBS=500
```

### 4.3 安装 Python 依赖

```powershell
cd F:\Claude\algorithm-python
pip install -r requirements.txt

# 或使用 conda 环境
conda activate job-rec-lite
pip install -r requirements.txt
```

### 4.4 安装前端依赖

```powershell
cd F:\Claude\frontend-vue
npm install
```

### 4.5 启动服务

#### 4.5.1 启动数据库（如果使用 Docker）

```powershell
docker start job-postgres
```

或使用 Docker Compose 只启动数据库：

```powershell
cd F:\Claude
docker compose up -d postgres
```

#### 4.5.2 启动算法服务

```powershell
cd F:\Claude\algorithm-python
python app.py
# 或使用 conda 环境
conda activate job-rec-lite
python app.py
```

服务地址：http://127.0.0.1:5000

#### 4.5.3 启动 Java 后端

```powershell
cd F:\Claude\backend-java
mvn spring-boot:run -DskipTests
```

服务地址：http://localhost:8080

#### 4.5.4 启动前端

```powershell
cd F:\Claude\frontend-vue
npm run dev
```

开发地址：http://localhost:5173

### 4.6 一键启动脚本

项目提供了自动化启动脚本：

```powershell
cd F:\Claude
.\scripts\start-all-dev.ps1
```

脚本会打开三个独立的 PowerShell 窗口分别运行算法、Java、前端服务。

带数据库启动：
```powershell
.\scripts\start-all-dev.ps1 -WithPostgres
```

---

## 5. 配置详解

### 5.1 Java 后端配置

配置文件位置：`backend-java/src/main/resources/application.properties`

主要配置项：

```properties
# 端口
server.port=8080

# 数据源（使用 localpg profile）
spring.profiles.active=localpg
spring.datasource.url=jdbc:postgresql://localhost:5432/jobdb
spring.datasource.username=job
spring.datasource.password=job

# 算法服务地址
app.python.base-url=http://127.0.0.1:5000

# API 密钥（需与算法服务一致）
app.security.api-key=dev-seed-key-change-me

# JWT 配置
app.jwt.secret=your-256-bit-secret-key-here-change-in-production
app.jwt.expiration-ms=86400000

# CORS 配置
app.cors.allowed-origins=http://localhost:5173,http://localhost:3000
```

### 5.2 算法服务配置

环境变量说明：

| 变量名 | 必需 | 说明 | 默认值 |
|--------|------|------|--------|
| `FLASK_PORT` | 是 | 服务端口 | 5000 |
| `JAVA_BACKEND_URL` | 是 | Java 后端地址 | http://localhost:8080 |
| `SERVICE_API_KEY` | 否 | API 鉴权密钥 | - |
| `APP_SECURITY_API_KEY` | 否 | API 鉴权密钥 | - |
| `OPENAI_API_KEY` | 否 | OpenAI 密钥 | - |
| `OPENAI_API_BASE` | 否 | OpenAI API 地址 | https://api.openai.com/v1 |
| `MODEL_NAME` | 否 | 聊天模型名称 | gpt-4o-mini |
| `EMBEDDING_MODEL` | 是 | 嵌入模型名称 | jinaai/jina-embeddings-v2-base-zh |

### 5.3 前端配置

配置文件位置：`frontend-vue/vite.config.ts`

开发环境默认配置：
- API 代理：http://localhost:8080
- 开发端口：5173

生产构建后：
- 需配置 Nginx 反向代理到 Java 后端
- 或修改 `VITE_API_BASE_URL` 为实际后端地址

---

## 6. 数据迁移

本项目的数据包含多个部分，需要分别迁移。以下是完整的数据迁移步骤。

### 6.1 数据概览

| 数据类型 | 存储位置 | 迁移方式 |
|----------|----------|----------|
| 业务数据（用户、职位、投递等） | PostgreSQL 数据库 | pg_dump/pg_restore |
| 向量嵌入数据 | PostgreSQL (jsonb 字段) | 随业务数据一起迁移 |
| 推荐缓存数据 | PostgreSQL 表 | 随业务数据一起迁移 |
| 嵌入模型文件 | algorithm-python/model/ | 文件复制 |
| 上传的文件（简历等） | 后端配置目录 | 文件复制 |
| 前端配置文件 | algorithm-python/.env | 文件复制 |

### 6.2 数据库迁移（推荐）

#### 6.2.1 方式一：pg_dump 导出导入（推荐）

**在原设备上导出：**

```powershell
# 导出完整数据库（自定义格式，支持压缩）
pg_dump -h localhost -U job -d jobdb -F c -b -v -f jobdb_backup.dump

# 或导出为 SQL 文本格式（便于查看和调试）
pg_dump -h localhost -U job -d jobdb -F p -b -v -f jobdb_backup.sql
```

**在目标设备上导入：**

```powershell
# 确保目标数据库已创建
# 如果使用 Docker，数据库会在首次启动时自动创建

# 导入自定义格式
pg_restore -h localhost -U job -d jobdb -v jobdb_backup.dump

# 或导入 SQL 文本格式
psql -h localhost -U job -d jobdb -f jobdb_backup.sql
```

#### 6.2.2 方式二：Docker 卷迁移

如果使用 Docker 部署，可以直接迁移数据卷：

**原设备：**

```powershell
# 查看数据卷名称
docker volume ls | grep job

# 备份数据卷
docker run --rm -v job-postgres-data:/data -v F:/backup:/backup ubuntu tar cvf /backup/postgres-data.tar /data
```

**目标设备：**

```powershell
# 恢复数据卷
docker run --rm -v job-postgres-data:/data -v F:/backup:/backup ubuntu tar xvf /backup/postgres-data.tar -C /
```

#### 6.2.3 方式三：只迁移表数据（空库迁移）

如果目标数据库是新建的，需要先确保表结构已创建：

```powershell
# 目标设备上先启动一次后端（会自动执行 Flyway 迁移）
cd F:\Claude\backend-java
mvn spring-boot:run -DskipTests
# 等待启动完成，然后 Ctrl+C 停止

# 清空表数据（保留结构）
psql -h localhost -U job -d jobdb -c "DROP SCHEMA public CASCADE; CREATE SCHEMA public;"

# 重新执行 Flyway 迁移
# 再次启动后端即可
cd F:\Claude\backend-java
mvn spring-boot:run -DskipTests

# 导入数据
psql -h localhost -U job -d jobdb -f jobdb_data_only.sql
```

### 6.3 嵌入模型迁移

嵌入模型文件较大（通常 1-3GB），需要单独迁移。

#### 6.3.1 本地模型迁移

**原设备模型位置：**

```powershell
# 默认位置
F:\Claude\algorithm-python\model\

# 或环境变量指定的位置（HF_HOME / TRANSFORMERS_CACHE）
# 常见位置：
# - %USERPROFILE%\.cache\huggingface\
# - %USERPROFILE%\.cache\torch\
```

**迁移步骤：**

```powershell
# 复制模型目录到目标设备
# 确保目标路径与 algorithm-python/.env 中的 EMBEDDING_MODEL 配置一致

# 示例：使用网络复制（如果在同一局域网）
xcopy /E /I /Y \\source-pc\F\Claude\algorithm-python\model F:\Claude\algorithm-python\model

# 或使用移动硬盘
# 1. 复制到移动硬盘
# 2. 复制到目标设备
```

#### 6.3.2 验证模型加载

启动算法服务后，检查模型是否正常加载：

```powershell
# 检查健康状态
curl http://127.0.0.1:5000/api/py/ready

# 正常响应：{"status":"READY"}
# 如有问题会返回：{"status":"LOADING"} 或错误信息
```

### 6.4 推荐缓存数据

推荐缓存表的数据随数据库一起迁移，但如果是**全新部署**，需要手动触发重建。

**触发全量重建：**

```powershell
# 方式一：API 调用
curl -X POST http://localhost:8080/api/v1/admin/recommendations/rebuild-full \
  -H "X-API-Key: dev-seed-key-change-me"

# 方式二：管理界面
# 访问 http://localhost:5173/admin/recommendations
# 点击"重建推荐"按钮
```

**检查重建状态：**

```powershell
# 查看重建进度
curl http://localhost:8080/api/v1/admin/recommendations/rebuild-status \
  -H "X-API-Key: dev-seed-key-change-me"
```

### 6.5 文件上传数据

如果系统有用户上传的简历等文件，需要迁移这些文件。

#### 6.5.1 查找文件存储位置

文件存储在后端配置指定的目录：

```properties
# backend-java/src/main/resources/application.properties
app.upload.dir=${user.home}/.job-uploads
```

默认位置：
- Windows: `C:\Users\<用户名>\.job-uploads`
- Linux/Mac: `~/.job-uploads`

#### 6.5.2 迁移文件

```powershell
# 复制整个上传目录
xcopy /E /I /Y "C:\Users\hu\.job-uploads" "F:\job-uploads"

# 然后修改后端配置指向新位置
# 或将文件复制到新设备的相同位置
```

### 6.6 配置文件迁移

#### 6.6.1 算法服务配置

需要迁移以下配置文件：

```powershell
# 必须迁移
F:\Claude\algorithm-python\.env

# 可选迁移（如有个性化配置）
F:\Claude\algorithm-python\.env.example
```

**注意事项：**
- `OPENAI_API_KEY` 等密钥需要替换为新设备的值
- `EMBEDDING_MODEL` 如果指向本地路径，需要确保模型文件已迁移

#### 6.6.2 后端配置

如有个性化配置需要迁移：

```powershell
# 检查是否有自定义的配置文件
F:\Claude\backend-java\src\main\resources\application-*.properties
```

### 6.7 完整迁移检查清单

迁移完成后，按以下清单验证：

- [ ] 数据库连接正常，数据完整
- [ ] 用户账号可登录
- [ ] 职位数据可查看
- [ ] 投递记录正常
- [ ] AI 对话功能正常（需要 OpenAI API Key）
- [ ] 向量嵌入功能正常
- [ ] 推荐功能正常（推荐缓存已重建）
- [ ] 文件上传/下载正常（如有）

### 6.8 数据迁移脚本示例

以下是完整的数据迁移 PowerShell 脚本参考：

```powershell
# migration.ps1 - 数据迁移脚本

param(
    [string]$SourceHost = "192.168.1.100",
    [string]$BackupDir = "F:\backup"
)

$ErrorActionPreference = "Stop"

# 创建备份目录
New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null

# 1. 导出数据库
Write-Host "导出数据库..." -ForegroundColor Cyan
pg_dump -h $SourceHost -U job -d jobdb -F c -b -v -f "$BackupDir\jobdb_backup.dump"

# 2. 复制向量模型
Write-Host "复制向量模型..." -ForegroundColor Cyan
$modelSource = "F:\Claude\algorithm-python\model"
if (Test-Path $modelSource) {
    xcopy /E /I /Y "$modelSource" "$BackupDir\model\"
}

# 3. 复制上传文件
Write-Host "复制上传文件..." -ForegroundColor Cyan
$uploadSource = "$env:USERPROFILE\.job-uploads"
if (Test-Path $uploadSource) {
    xcopy /E /I /Y "$uploadSource" "$BackupDir\uploads\"
}

# 4. 复制配置文件
Write-Host "复制配置文件..." -ForegroundColor Cyan
Copy-Item "F:\Claude\algorithm-python\.env" "$BackupDir\algorithm-env\" -Force

Write-Host "备份完成！备份目录：$BackupDir" -ForegroundColor Green

# === 在目标设备上执行恢复 ===

# 1. 恢复数据库
Write-Host "恢复数据库..." -ForegroundColor Cyan
pg_restore -h localhost -U job -d jobdb -v "$BackupDir\jobdb_backup.dump"

# 2. 恢复向量模型
Write-Host "恢复向量模型..." -ForegroundColor Cyan
xcopy /E /I /Y "$BackupDir\model\" "F:\Claude\algorithm-python\model\"

# 3. 恢复上传文件
Write-Host "恢复上传文件..." -ForegroundColor Cyan
xcopy /E /I /Y "$BackupDir\uploads\" "$env:USERPROFILE\.job-uploads\"

# 4. 恢复配置文件
Write-Host "恢复配置文件..." -ForegroundColor Cyan
Copy-Item "$BackupDir\algorithm-env\.env" "F:\Claude\algorithm-python\.env" -Force

Write-Host "恢复完成！" -ForegroundColor Green
```

---

## 7. 验证与排障

### 7.1 健康检查

| 服务 | URL | 预期响应 |
|------|-----|----------|
| 算法服务 | GET http://localhost:5000/api/py/health | `{"status":"ok"}` |
| 算法就绪 | GET http://localhost:5000/api/py/ready | `{"status":"READY"}` |
| Java 后端 | GET http://localhost:8080/actuator/health | `{"status":"UP"}` |
| 前端 | 浏览器访问 http://localhost:5173 | 页面正常显示 |

### 7.2 Docker 部署验证

```powershell
# 查看服务状态
docker compose ps

# 查看日志
docker compose logs -f

# 查看特定服务日志
docker compose logs -f java
docker compose logs -f algorithm
```

### 7.3 常见问题排查

#### 问题：Java 连接不上算法服务

**排查步骤：**
1. 确认算法服务已启动：`curl http://127.0.0.1:5000/api/py/health`
2. 检查 Java 配置中的 `app.python.base-url` 是否正确
3. 检查防火墙是否阻止端口 5000

#### 问题：嵌入/推荐失败

**排查步骤：**
1. 确认算法服务就绪：`curl http://127.0.0.1:5000/api/py/ready`
2. 返回 503 表示模型未加载完成，等待加载
3. 检查嵌入模型是否正确下载

#### 问题：推荐列表为空

**排查步骤：**
1. 确认职位/候选人的 `embedding_vector` 字段已写入
2. 触发全量重建：调用管理员接口
3. 检查向量维度是否一致

#### 问题：401 鉴权失败

**排查步骤：**
1. 核对 Java 的 `app.security.api-key`
2. 核对算法服务的 `SERVICE_API_KEY` 或 `APP_SECURITY_API_KEY`
3. 确保两边配置完全一致

---

## 8. 常见问题

### Q1: 首次启动下载模型很慢怎么办？

可以预先下载模型到本地：
1. 从 HuggingFace 下载模型：https://huggingface.co/jinaai/jina-embeddings-v2-base-zh
2. 放置到 `algorithm-python/model/jinaai/jina-embeddings-v2-base-zh`
3. 修改 `.env` 中 `EMBEDDING_MODEL` 为本地路径

### Q2: 内存不足怎么办？

- 减少 Docker 容器内存限制
- 使用更小的嵌入模型（如 `paraphrase-multilingual-MiniLM-L12-v2`）
- 关闭不必要的服务

### Q3: 如何修改端口？

- **前端**：修改 `docker-compose.yml` 中 `FRONTEND_PORT` 环境变量
- **Java**：修改 `application.properties` 中 `server.port`
- **算法**：修改 `.env` 中 `FLASK_PORT`
- **数据库**：修改 `docker-compose.yml` 中端口映射

### Q4: 如何更新生产密钥？

1. 生成新的随机密钥
2. 更新 Java `app.security.api-key` 和 `app.jwt.secret`
3. 更新算法服务 `.env` 中的 `SERVICE_API_KEY` 和 `APP_SECURITY_API_KEY`
4. 重启所有服务

### Q5: 如何备份和恢复？

**备份：**
```powershell
# 数据库备份
docker exec job-postgres pg_dump -U job jobdb > backup.sql

# 配置文件备份
cp -r F:\Claude\algorithm-python\.env ./backup/.env
```

**恢复：**
```powershell
# 恢复数据库
docker exec -i job-postgres psql -U job jobdb < backup.sql

# 恢复配置
cp ./backup/.env F:\Claude\algorithm-python\.env
```

---

## 附录：快速参考

### 启动命令汇总

```powershell
# Docker Compose 部署
cd F:\Claude
docker compose up -d --build

# 本地开发启动
cd F:\Claude\algorithm-python && python app.py
cd F:\Claude\backend-java && mvn spring-boot:run -DskipTests
cd F:\Claude\frontend-vue && npm run dev

# 或使用一键脚本
.\scripts\start-all-dev.ps1 -WithPostgres
```

### 端口清单

| 服务 | 默认端口 | Docker 端口 |
|------|----------|-------------|
| 前端（开发） | 5173 | - |
| 前端（生产 Nginx） | 3000 | 3000:80 |
| Java 后端 | 8080 | 8080:8080 |
| 算法服务 | 5000 | 5000:5000 |
| PostgreSQL | 5432 | 5432:5432 |

### 关键文件位置

- Java 配置：`backend-java/src/main/resources/application.properties`
- 算法配置：`algorithm-python/.env`
- 前端配置：`frontend-vue/vite.config.ts`
- 数据库迁移：`backend-java/src/main/resources/db/migration/`

---

*文档版本：2026-04-04*