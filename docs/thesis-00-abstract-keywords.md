# 摘要

随着在线招聘规模扩大，求职者与职位、雇主与候选人之间的**双向匹配**面临信息过载与匹配效率问题。传统关键词检索难以刻画简历与职位描述之间的**语义相近性**。本设计围绕「智能化人岗匹配」目标，实现一套**前后端分离、业务服务与算法服务解耦**的职业招聘推荐系统：浏览器端采用 Vue 3 单页应用；业务后端采用 Spring Boot 提供 RESTful API 与数据持久化；算法侧采用基于 Flask 的独立服务，通过 **sentence-transformers** 加载嵌入模型（部署默认 **jinaai/jina-embeddings-v2-base-zh**，可配置），对外提供文本向量、候选人职位推荐打分及 LLM 对话等能力；数据层采用 **PostgreSQL**（Docker 镜像基于 `pgvector/pgvector:pg16`），业务表结构与版本演进由 **Flyway** 管理。

在推荐策略上，系统将职位与候选人相关文本映射到统一语义空间，对向量进行**余弦相似度**等度量；同时采用**预计算缓存表 + 异步重算**的混合机制：对「职位—相似职位」「候选人—推荐职位」「雇主职位—推荐候选人」等结果在数据库中维护缓存表（`job_similar_job`、`candidate_job_recommendation`、`employer_job_candidate_recommendation`），在发布、简历变更等事件后触发增量或全量重建，读路径优先查表以降低延迟。其中，**职位相似的全量相似度计算在 Java 内存中基于已存向量完成，不调用 Python**；候选人侧全量推荐仍调用 Python `POST /api/py/recommend` 等接口，与专项说明文档一致。

系统还包含用户认证（JWT）、公司/职位/简历/投递/站内信等业务模块，以及面向管理员的推荐重建、向量回填等运维接口；API 文档由 **Springdoc OpenAPI** 提供。部署上支持仓库根目录 **Docker Compose** 一键编排 **postgres、algorithm、java、frontend** 四服务：前端由 Nginx 托管构建产物并将 `/api` 反向代理至 Java，便于同源访问与演示。

经单元测试与集成验证，核心链路可稳定运行。本工作将语义嵌入与工程化缓存结合，对招聘场景下的推荐系统实现具有参考价值。

**关键词**：推荐系统；机器学习；向量嵌入；语义匹配；Spring Boot；Vue.js；微服务；PostgreSQL

**注**：摘要中的接口名、表名与 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md)、[RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md) 保持一致；学号、姓名在提交前替换占位内容。
