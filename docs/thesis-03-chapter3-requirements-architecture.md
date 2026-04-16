# 第三章 需求分析与总体设计

## 3.1 需求概述

本系统面向**求职者**、**雇主**与**管理员**三类用户，提供账号体系、职位与简历管理、投递与站内消息、基于语义向量的推荐能力，以及管理员对用户与内容的运维。实现上分为 **Vue 前端**、**Spring Boot 后端**、**Python 算法服务**与 **PostgreSQL**，通过 Docker Compose 一键编排。

## 3.2 功能性需求

### 3.2.1 用户故事（摘录）

以下采用用户故事格式（As a … I want … So that …），与 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md) 中的功能列表一致，便于与验收对应。

| ID | 角色 | 需求 | 价值 |
|----|------|------|------|
| US-01 | 求职者 | 注册/登录并维护简历 | 获得投递与推荐资格 |
| US-02 | 求职者 | 浏览职位并投递 | 完成求职闭环 |
| US-03 | 求职者 | 使用「为我推荐职位」 | 在大量职位中快速获得语义相关岗位 |
| US-04 | 雇主 | 发布与管理职位 | 吸引候选人投递 |
| US-05 | 雇主 | 查看某职位下的推荐候选人列表 | 提高初筛效率 |
| US-06 | 雇主/求职者 | 站内消息沟通 | 减少站外切换成本 |
| US-07 | 管理员 | 用户与内容管理 | 维护平台秩序与数据质量 |
| US-08 | 登录用户 | 使用 AI 对话（若配置 API Key） | 获得岗位/简历相关辅助说明 |

### 3.2.2 用例归纳

- **认证与权限**：注册、登录、JWT 访问受保护接口；角色区分求职者/雇主/管理员。
- **职位与简历**：CRUD、列表与详情、雇主查看某职位的投递与简历。
- **投递与状态**：求职者投递、雇主更新投递状态。
- **推荐**：（1）相似职位；（2）为候选人推荐职位；（3）为雇主的职位推荐候选人。写库与读路径见第四章与 [RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md)。
- **消息**：会话列表、消息发送与已读。
- **管理员**：用户列表与禁用、职位/简历/举报等运维入口（以实际 Controller 为准）。

## 3.3 非功能性需求

以下指标为**设计目标或可验证项**；具体数值须在**目标部署环境**下用压测与监控实测，论文中若未实测应标注「待实测」或改为定性描述。

| 类别 | 指标项 | 目标/说明 |
|------|--------|-----------|
| 性能 | 推荐相关接口响应 | 热路径依赖缓存表时追求**百毫秒级**；冷启动或全量重算可能达秒级，应异步或后台任务 |
| 可用性 | 核心服务 | 单机演示环境以**可恢复**为主；生产可设 **99.9%** 等为愿景目标 |
| 可维护性 | 数据库结构 | Flyway 版本化，禁止手工漂移 |
| 安全性 | 认证与密钥 | JWT 秘钥、DB 密码、算法 API Key **仅环境变量**，不入库明文 |
| 可扩展性 | 模型替换 | 通过 `EMBEDDING_MODEL_NAME` 等切换嵌入模型，需规划重算 |

## 3.4 总体架构

### 3.4.1 逻辑架构

```mermaid
flowchart TB
  subgraph client [Browser]
    Vue[Vue3_SPA]
  end
  subgraph backend [Backend_Java]
    API[REST_Controllers]
    SVC[Services]
    SEC[JWT_Security]
    API --> SVC
    SEC --> API
  end
  subgraph algo [Algorithm_Python]
    FL[Flask_API]
    EMB[Embedding_Model]
    FL --> EMB
  end
  subgraph data [PostgreSQL]
    TBL[(Tables_Flyway)]
  end
  Vue -->|HTTPS_JSON_JWT| API
  SVC -->|JDBC_JPA| TBL
  SVC -->|HTTP_embed_recommend| FL
  FL -->|JDBC_optional| TBL
```

**数据流说明**：

- 浏览器仅与 **Java 后端**交互（生产环境由前端容器 Nginx 反代 `/api`）。
- 嵌入与批量推荐由 **Python** 计算，结果写入 PG；Java 读表组装 DTO。
- 雇主侧候选人推荐以 **`employer_job_candidate_recommendation`** 为准，避免与文档冲突的读路径。

### 3.4.2 物理部署（Docker Compose）

```mermaid
flowchart LR
  subgraph compose [docker_network]
    PG[(postgres)]
    PY[algorithm]
    JV[java]
    FE[frontend]
  end
  FE --> JV
  JV --> PG
  JV --> PY
  PY --> PG
```

四服务名称与端口以根目录 `docker-compose.yml` 为准（Java 8080、前端 3000、PG 5432、算法服务端口号见 compose）。**宿主机防火墙**需放行相应端口；WSL2 与 Windows 端口映射差异见 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md)。

## 3.5 模块划分（与代码对应）

- **前端**：页面、路由、API 封装、状态管理。
- **后端 Java**：`controller` / `service` / `repository` / `entity` / `dto` / `security` / `config`；推荐相关服务与 `RestTemplate` 调用算法。
- **算法 Python**：`app.py` 或等价入口、嵌入模块、推荐路由；读写 PG 的脚本与 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md) 所列 API 一致。
- **数据库**：Flyway 迁移定义表；核心缓存表名见第四章。

## 3.6 本章小结

本章从用户故事与用例角度归纳了功能需求，给出了可验证的非功能性指标占位，并用逻辑架构图与 Compose 物理拓扑说明了组件关系与数据流。下一章进入数据库与接口级的详细设计。
