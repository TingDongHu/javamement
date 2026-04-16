# Job Recommendation Lite

招聘场景下的职位与候选人推荐系统：Vue 3 前端、Spring Boot 后端、Flask 算法服务（嵌入 / 推荐 / LLM）、PostgreSQL。

## 技术交付文档

- **[docs/TECHNICAL_DELIVERY.md](docs/TECHNICAL_DELIVERY.md)** — 架构、模块、配置、部署、运维与文档索引（交付验收推荐阅读）
- **[docs/thesis-README.md](docs/thesis-README.md)** — 毕业设计说明书分册目录（与交付文档互补，面向论文撰写）

## 快速链接

- **Docker Compose 全栈**（PostgreSQL + algorithm-python + Java + 前端 Nginx）：仓库根目录执行 `docker compose up -d --build`，前端默认 <http://localhost:3000>（`/api` 由 Nginx 反代到 Java；`FRONTEND_PORT` 可改映射端口）。
- 本地一键启动：[LOCAL_DEV_START.md](LOCAL_DEV_START.md)
- 后端推荐缓存说明：[backend-java/RECOMMENDATION_CACHE.md](backend-java/RECOMMENDATION_CACHE.md)
- 算法服务：[algorithm-python/README.md](algorithm-python/README.md)
