# 第五章 系统测试与结果分析

## 5.1 测试环境与策略

### 5.1.1 测试环境

- **后端**：Maven 项目，`src/test` 使用 Spring Boot Test 与 H2 内存库（以 `application-test` 或默认测试配置为准），无需真实 PostgreSQL 即可运行多数集成测试。
- **前端**：Node.js 环境；`npm run test` 调用 Vitest（见 `frontend-vue/package.json`）。
- **端到端**：可选用 `npm run e2e`（Playwright），需本地或 CI 中启动前后端；论文中应说明是否实际执行及环境版本。

### 5.1.2 测试金字塔（概念）

```mermaid
flowchart TB
  subgraph top [少量_E2E]
    E2E[Playwright_关键路径]
  end
  subgraph mid [适量_集成]
    IT[SpringBootTest_MockRest]
    API[手工或脚本_API]
  end
  subgraph base [大量_单元]
    UT[JUnit_Vitest_纯逻辑]
  end
  base --> mid
  mid --> top
```

**说明**：底层单元与组件测试运行快、定位准；**集成测试**验证 Spring 上下文与对外 HTTP 契约（如对 Python 的 `MockRestServiceServer`）；**E2E** 覆盖登录—推荐等主路径，成本与维护成本最高，宜少而精。

### 5.1.3 测试层次

| 层次 | 工具/方式 | 说明 |
|------|-----------|------|
| 单元/组件 | Vitest、Vue Test Utils | 前端组件与工具函数 |
| 后端集成 | JUnit 5、Spring Boot Test、MockRestServiceServer | 如 `RecommendationServiceTest` 模拟 Python 推荐接口 |
| 应用上下文 | `@SpringBootTest` | 如 `JobApplicationTests`、控制器测试 |
| 构建 | `mvn -q test`、`npm run build` | 编译与打包正确性 |

## 5.2 后端测试示例（与仓库一致）

仓库内当前测试类包括但不限于：

- **`JobApplicationTests`**：应用上下文加载。
- **`HealthControllerTest`**（`com.example.job.admin`）：`GET /api/health` 返回 `UP`。
- **`RecommendationServiceTest`**（`com.example.job.recommendation`）：使用 `MockRestServiceServer` 拦截对 `http://127.0.0.1:5000/api/py/recommend` 的调用，验证 Java 侧按约定组装请求并解析响应。
- **`JobGlobalSimilarityTest`**（`com.example.job.embedding`）：与全局相似度计算相关的数值/边界测试。

**说明**：论文中应摘录**实际** `mvn test` 输出或 CI 日志，不得虚构通过率；若某环境未跑全量测试，应如实说明。

## 5.3 推荐功能测试用例表（模板）

下表供论文直接粘贴；**实际结果**列在实验完成后填写，未测时写「待测」或留空。

| 用例 ID | 场景 | 前置条件 | 步骤 | 预期结果 | 实际结果 |
|---------|------|----------|------|----------|----------|
| TC-R01 | 候选人「为我推荐职位」 | 用户已登录、简历非空、`candidate_job_recommendation` 已有缓存或已触发重算 | 打开首页或推荐接口 | 返回 JSON 列表，含 `jobId`、分数或排序字段 |  |
| TC-R02 | 职位详情「相似职位」 | 当前职位已发布且 `job_similar_job` 有边 | 打开职位详情 | 展示相似职位列表，与缓存 rank 一致 |  |
| TC-R03 | 雇主「推荐候选人」 | 雇主公司、职位已发布且双方向量存在 | 打开雇主职位推荐候选人页 | 返回候选人卡片列表，403 当无权限 |  |
| TC-R04 | 缓存为空时重建 | 清空 `employer_job_candidate_recommendation` 单行 | 再次请求雇主列表 | 首次可能触发 `rebuildCacheFromEmbeddings` 后非空或日志提示缺向量 |  |

## 5.4 功能与推荐场景测试建议

可在论文中描述**手工或脚本化**的验收场景（与 [TECHNICAL_DELIVERY.md](TECHNICAL_DELIVERY.md) 抽样建议一致）：

1. **注册登录**：候选人/雇主注册，登录获取 JWT，访问受保护接口。
2. **职位生命周期**：创建职位、发布、列表可见；发布后观察日志中异步推荐任务（若开启）。
3. **推荐列表**：候选人首页推荐、职位详情相似职位、雇主侧推荐候选人；在向量与缓存就绪前提下应返回有序列表。
4. **管理员**：使用管理员或 API Key 调用 `rebuild-full`、`backfill-missing`（注意异步与耗时）。

## 5.5 性能与压力测试（可选）

若论文需要量化指标，可使用 **wrk**、**JMeter**、**k6** 等对 `GET /api/v1/jobs`、`GET /api/v1/me/recommendations`、雇主推荐接口等加压。**报告模板**建议包含：

| 指标 | 说明 |
|------|------|
| 并发用户数 / 连接数 | 与工具参数一致 |
| QPS | 成功请求每秒 |
| 平均 / P95 延迟 | 毫秒 |
| 错误率 | 4xx/5xx 占比 |

**结论撰写要求**：对比**缓存命中**与**冷启动**或**首次重建**的差异时，须说明硬件（CPU、内存、是否 GPU）、Docker 资源限制与网络。**禁止**编造未实测的数字；若仅完成定性观察，可写「单机 Docker 下接口可接受，未做正式压测」。

## 5.6 推荐效果离线评估（可选）

可设计小规模人工评测：**构造若干** 简历文本与职位文本，分别用（1）关键词重叠 / TF-IDF 粗排，（2）本系统向量相似度 Top-K，**对比**人工标注的相关性（0/1 或 1–5 分）。将**准确率、召回率或 NDCG** 等表格写入论文时，须基于**真实标注与计算**，不得虚构。

**示例**（占位，数据待填）：

| 方法 | Top-5 命中率（示例） | 备注 |
|------|----------------------|------|
| 关键词 | 待实测 | 基线 |
| 向量推荐 | 待实测 | 本系统 |

## 5.7 结果分析撰写建议

- 功能测试：用表格列出用例、步骤、预期、实际结果。
- 推荐质量：可采用**定性**描述（相关性、多样性）或小样本**对比**（关键词 vs 向量），避免无实验设计支撑的夸大结论。
- 若存在失败用例：说明原因（如 Python 未 READY、缺向量、权限错误），体现实验诚实性。

---

**本章小结**：本章给出测试金字塔、仓库内既有测试类、推荐用例表模板、性能与离线评测的**报告规范**，强调数据须来自实测或明确标注待测。
