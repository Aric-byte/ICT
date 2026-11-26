# CloudLab Copilot — 华为云码道（CodeArts）开发与参赛证据画廊

> **适用赛事**：第十一届华为 ICT 大赛中国创新赛 · 赛题一（基于华为云产品打造 AI 创新应用）
> **对应材料**：【模板 1】作品介绍第 2 项（需求理解、代码生成、项目构建、问题修复、部署上线全流程使用价值）
> **留证原则**：所有文件、日志、覆盖率、Diff 与架构图均来自真实构建/测试产物，严禁伪造码道界面截图或未实测指标；所有凭据已全量脱敏。

---

## 一、赛题一五大研发环节证据对照表

| 研发环节 | 华为云码道 / 工程载体 | 核心证据文件（仓库内） | 参赛配图（`competition-materials/screenshots/`） | 当前状态 |
| --- | --- | --- | --- | --- |
| **1. 需求理解与 SDD 规划** | 码道 SDD 规格驱动（先分析再改码） | `AGENTS.md`、`docs/codearts-handoff-guide.md`、`.codeartsdoer/specs/m01_redis_integration/{design.md,tasks.md}`、`.codeartsdoer/specs/n01_offline_ready/{spec.md,design.md,tasks.md}` | `M-01/01-codearts-ide-chat-plan.jpg` | ✅ 已归档实拍 |
| **2. 核心代码生成与分层合规** | `diagnosis` / `knowledge` 端口与 Redis 适配器 | `docs/m01-evidence/m01-diff-stat.txt`、`ArchitectureTest.java` | `M-01/04-m01-redis-code-diff.png` | ✅ 已生成真实证据图 |
| **3. 问题修复与上线前收敛** | 门禁与离线基线驱动缺陷收敛（见下节修复记录） | `docs/m01-evidence/m01-summary.md`、`docs/evaluation-baseline-offline.md` | `M-01/04-m01-redis-code-diff.png`、`N-01/01-codearts-ide-n01-summary.jpg` | ✅ 已归档并验证 |
| **4. 自动化测试与全仓门禁** | Spotless + ArchUnit + Surefire + JaCoCo + Vite + Playwright Unit | `docs/n01-evidence/presubmit.log`（后端 35 套件 / 162 用例 + 前端纯逻辑 13 用例） | `M-01/02-jacoco-coverage-report.png`、`M-01/03-m01-presubmit-gate.png`、`N-01/01-codearts-ide-n01-summary.jpg` | ✅ 已归档实测全绿 |
| **5. Git 轨迹、架构图与云端交付** | 模块化单体架构 + 华为云 RDS/Redis/MaaS 演进 | `docs/codearts-handoff-guide.md`（M-02~M-04） | `M-01/05-m01-git-history-and-tests.png`、`diagrams/01-system-architecture.png`、`diagrams/02-diagnosis-safety-pipeline.png` | ✅ M-01/N-01 与架构图就绪；M-02~04 待云上执行 |

---

## 二、典型“问题修复与收敛”真实案例（可直接写进模板 1 与 PPT）

1. **`KEYS *` 阻塞隐患收敛为 `SCAN` 分批失效**：初版缓存失效使用 `KEYS cloudlab:knowledge:search:*`，码道在 SDD 设计复盘中识别大 Key 空间下会阻塞 Redis 单线程，重构为 `SCAN` 游标分批删除（批大小 500、迭代上限 200）。
2. **本地降级窗口无界增长收敛为有界淘汰**：为 `ConcurrentHashMap` 增加过期条目惰性清理与默认 `10000` 条容量上限，防止高基数操作者下内存泄漏。
3. **限流响应与 SSE 流式契约对齐**：同步限流补齐 HTTP `429` 状态码响应；SSE 限流分支补齐先发 `stream_version` 首帧再发 `error` 事件，保证与 `/capabilities` 契约一致。
4. **门禁守门拦截 Spotless 与明文凭据**：通过 `presubmit.ps1` 的 `Secrets Guard` 与 `Spotless Format Check` 自动拦截并收敛，确保每次提交 100% 符合工程规范。
5. **N-01 长事务解耦与 `V10` 超长落库保护**：移除 `DiagnosisService.ask` 上跨外部 HTTP 调用的 `@Transactional` 长事务（经 `DiagnosisTransactionBoundaryTest` 验证），落地纯函数 `AnswerTextGuard` 与幂等迁移 `V10__expand_diagnosis_answer_explanation.sql`（200,000 字符扩容与 `*_TRUNCATED` 标记，落库裁剪且响应原文不变）。
6. **N-01 容器/Nginx SSE 反代与前端流式解析闭环**：`frontend/nginx.conf` 补充 `proxy_buffering off` + `proxy_cache off` + HTTP/1.1；前端抽离纯函数 `sseParser.ts`（兼容 CRLF、`error`/`degraded`、HTTP 200 JSON 业务错误分流）并补齐 13 条纯逻辑单测。
7. **N-01 容器配置修复与 `OFFLINE_RULE` 离线评测基线**：修复 `docker-compose.yml` PostgreSQL `?stringtype=unspecified` 参数与 Redis 变量引用认证健康检查；在 `NONE` 本地规则模式下完成 `OFFLINE_RULE` 离线基线（8 条冻结集：5/5 识别、3/3 拦截、平均延迟 20.88 ms）。

---

## 三、截图与素材资产索引（位于 `../competition-materials/screenshots/`）

### 1. M-01 与 N-01 码道研发留证（`screenshots/M-01/`、`screenshots/N-01/`）

| 序号 | 文件名 | 内容与来源 | 状态 | 建议用途 |
| --- | --- | --- | --- | --- |
| 01 | `M-01/01-codearts-ide-chat-plan.jpg` | 码道桌面端 M-01 执行完成与验证汇总实拍 | ✅ 已归档实拍 | 模板 1“码道使用截图”、PPT 第 8 页 |
| 02 | `M-01/02-jacoco-coverage-report.png` | `backend/target/site/jacoco/index.html` 真实覆盖率报告截图 | ✅ 已生成 | 模板 1“工程质量”、PPT 第 10 页 |
| 03 | `M-01/03-m01-presubmit-gate.png` | `scripts/presubmit.ps1` 六道门禁全绿与测试汇总图 | ✅ 已生成 | 模板 1“测试与门禁验证”、PPT 第 8/10 页 |
| 04 | `M-01/04-m01-redis-code-diff.png` | M-01 变更统计与 Redis 限流/`SCAN` 缓存/降级关键源码脱敏卡片 | ✅ 已生成 | 模板 1“关键代码片段解读”、PPT 第 6 页 |
| 05 | `M-01/05-m01-git-history-and-tests.png` | `git log` 研发轨迹、M-01 提交统计与 5 个 Redis 测试类清单 | ✅ 已生成 | 模板 1“开发轨迹留证”、PPT 第 8 页 |
| 06 | `N-01/01-codearts-ide-n01-summary.jpg` | 码道桌面端 N-01（长事务解耦/V10/SSE/离线基线）完成摘要实拍 | ✅ 已归档实拍 | 模板 1“问题修复与门禁收敛”、PPT 第 8/10 页 |

### 2. PPT 与文档架构流程图（`screenshots/diagrams/`）

| 文件名 | 内容 | 状态 | 建议用途 |
| --- | --- | --- | --- |
| `01-system-architecture.png` | CloudLab Copilot 华为云全栈技术架构图（前后端、六大领域模块、RDS/DCS Redis/MaaS/Skills 边界） | ✅ 已生成 | 模板 1“整体技术方案”、PPT 第 4 页 |
| `02-diagnosis-safety-pipeline.png` | 实验状态感知 → Java 堆栈解析 → 知识检索 → MaaS/本地兜底 → 独立安全护栏端到端流程图 | ✅ 已生成 | 模板 1“核心技术创新”、PPT 第 5/7 页 |

### 3. 后续阶段预留槽位（执行 M-02 ~ M-04 时补齐）

- `screenshots/M-02/`：码道 Skills 开通/关联华为云 RDS 与 DCS Redis 控制台截图 + 联调日志（脱敏）
- `screenshots/M-03/`：华为云 MaaS 在线调用响应 + `tests/evaluate_agent.ps1` 对照评测报告截图
- `screenshots/M-04/`：码道 Skills 一键部署日志 + 华为云公网在线 Demo 页面交互截图
