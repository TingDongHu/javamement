# 毕业设计说明书 · 分册目录

**题目**：基于机器学习的职业招聘推荐系统设计与实现  

**专业**：计算机科学与技术 / 软件工程（请按本校模板填写）  
**学号**：[学号]  
**姓名**：[姓名]  

---

本说明书按章拆分为独立 Markdown 文件，便于撰写与修订；技术实现细节以仓库内交付文档与源码为准。

**篇幅说明**：分册正文已按「解释背景 → 展开细节 → 佐证与引用 → 对比分析」逐章扩充；目标总篇幅约 **2 万字**，若仍不足，可继续插入**本校实验截图、压测原始数据、用户调研问卷**。**禁止编造未实施的实验数值**；文中压测表、离线评测表若标注「待实测」，须在答辩前补做或改为定性描述。

**扩充策略摘要**（详见各章末「本章导读」或节内说明）：第一章强化行业数据占位与文献综述子节；第二章增加嵌入选型依据与系统对比；第三章增加用户故事、量化非功能指标（设计目标）、架构图；第四章增加字段表、时序图、安全设计；第五章增加测试金字塔、用例表、压测与离线评测**方案**；第六章增加环境对照表与监控设想；第七章细化个人工作与分阶段展望。

## 与项目文档的关系

| 文档 | 用途 |
|------|------|
| [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md) | 验收、运维、配置索引（**不写进论文附录时可作为工程附件引用**） |
| [../backend-java/RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md) | 推荐缓存表与全量/增量链路 |
| [../docker-compose.yml](../docker-compose.yml) | 容器编排（postgres、algorithm、java、frontend） |

## 建议阅读顺序

| 序号 | 文件 | 内容 |
|------|------|------|
| 0 | [thesis-00-abstract-keywords.md](thesis-00-abstract-keywords.md) | 摘要、关键词 |
| 1 | [thesis-01-chapter1-introduction.md](thesis-01-chapter1-introduction.md) | 第一章 绪论 |
| 2 | [thesis-02-chapter2-theory.md](thesis-02-chapter2-theory.md) | 第二章 相关理论与技术基础 |
| 3 | [thesis-03-chapter3-requirements-architecture.md](thesis-03-chapter3-requirements-architecture.md) | 第三章 需求分析与总体设计 |
| 4 | [thesis-04-chapter4-detailed-design.md](thesis-04-chapter4-detailed-design.md) | 第四章 系统详细设计与实现 |
| 5 | [thesis-05-chapter5-testing.md](thesis-05-chapter5-testing.md) | 第五章 系统测试与结果分析 |
| 6 | [thesis-06-chapter6-deployment.md](thesis-06-chapter6-deployment.md) | 第六章 部署与运维 |
| 7 | [thesis-07-chapter7-conclusion.md](thesis-07-chapter7-conclusion.md) | 第七章 总结与展望 |
| 8 | [thesis-99-references-acknowledgements.md](thesis-99-references-acknowledgements.md) | 参考文献、致谢 |

## 定稿说明

若学校要求**单一 Word/PDF 正文**，可将上述文件按顺序合并；图表中的 Mermaid 流程图需按教务要求导出为图片后插入。

## 统稿一致性检查清单

提交前建议核对：

- [ ] 表名、迁移版本、API 前缀 `/api` 与 Flyway、Swagger 一致  
- [ ] Docker Compose 服务为 **postgres、algorithm、java、frontend**；前端默认端口 **3000**（`FRONTEND_PORT`）  
- [ ] 推荐链路：候选人推荐涉及 Python `POST /api/py/recommend`；职位相似全量计算在 **Java** 侧（见 [RECOMMENDATION_CACHE.md](../backend-java/RECOMMENDATION_CACHE.md)）  
- [ ] 摘要、致谢、学号姓名等占位符已替换  
- [ ] 参考文献格式符合学校规定  
