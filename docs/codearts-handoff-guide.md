# CloudLab Copilot — 华为云码道（CodeArts）现阶段任务交付文档

> **适用对象**：华为云码道（CodeArts 代码智能体）
> **所属赛事**：第十一届华为 ICT 大赛中国创新赛 · 赛题一（基于华为云产品打造 AI 创新应用）
> **初赛截止**：2026-12-15 18:00（须体现码道在需求理解、代码生成、项目构建、问题修复、部署上线全流程的价值）
> **前置约定**：开始任何任务前，请先完整阅读项目根目录的 `AGENTS.md`（最高执行规范）。

---

## 一、项目当前基线与分工边界

1. **项目定位**：CloudLab Copilot（面向高校 ICT 课程的“实验状态感知诊断 + 最小安全下一步 + 学习证据核验”智能体平台）。
2. **技术栈（严格锁定，禁止切换）**：
   - 后端：Java 17 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.5 + PostgreSQL 16（兼容华为云 RDS）+ Flyway 10.10（`backend/pom.xml` 单模块）
   - 前端：React 18 + TypeScript 5.5 + Vite 5 + Zustand + Axios（`frontend/`）
   - 质量门禁：Spotless（palantir 格式）+ ArchUnit（3 条分层依赖规则）+ JaCoCo + `scripts/presubmit.ps1` / `scripts/presubmit.sh`
3. **当前已落地的核心模块**：
   - `lab`（实验定义/版本/步骤/前置条件）、`session`（状态机/步骤进度/执行记录/环境项/状态快照）、`knowledge`（知识卡片 CRUD/护栏）、`retrieval`（意图抽取与检索）、`safety`（高危命令/凭据检测规则）、`diagnosis`（Java 堆栈解析、MaaS/OpenAI/None Provider、异步 SSE 2.0 流式接口、问答持久化、CSV 导出）。
   - 已有 127 个后端单元/集成/架构测试及 Playwright 主链路 E2E。
4. **架构与安全红线（不可突破）**：
   - 依赖方向：`api → application → domain`，`infrastructure → domain`；跨模块禁止直接依赖对方 `infrastructure`（受 `ArchitectureTest` 强制门禁约束）。
   - 绝不在源码、YAML 默认值、测试、文档或截图中写入真实密码、AK/SK、API Key、Token；全部通过 `.env` 或云端运行环境变量注入。
   - 不修改已发布的 `V1~V9__*.sql` 迁移脚本，任何数据库变更必须新开幂等 `V{n}__*.sql`。
   - 每个任务完成后必须实际执行门禁脚本 `scripts/presubmit.ps1`（或 `scripts/presubmit.sh`）并原样输出终端结果。

### 分工边界总览

| 负责方 | 职责范围 |
| --- | --- |
| **本地工程收口侧** | 工程目录重构、门禁与凭据防线加固、Spotless/ArchUnit 守门、评测与冒烟脚本联调修正、会话上下文感知与前端交互细节打磨、本地 E2E 与离线回归测试 |
| **华为云码道（CodeArts）** | ① 接入华为云 Redis（限流 + 热点缓存 + 本地降级）并保留码道编码/单测留证；② 通过官方 Skills 开通并关联华为云 RDS 与 DCS Redis；③ 使用代金券真实联调华为云 MaaS 并产出可复现的 `docs/evaluation-report.md`；④ 通过官方 Skills 一键部署至华为云并完成公网 Demo 冒烟与留证 |

---

## 二、现阶段必须由【华为云码道】完成的 4 个核心交付任务

> **使用方式**：按顺序每次只向华为云码道下达 **1 个任务**，完成后立即截图留存（需同时包含任务描述、关键 Diff/日志与运行结果，并遮盖一切密钥），提交一个清晰的 Git Commit 作为赛题一研发轨迹证据。

---

### 任务 M-01（代码生成 + 架构闭环）：接入华为云 Redis（限流与热点缓存，带本地降级）

**为什么必须由码道做**：赛题一必选技术要求“关联 RDS、REDIS 等华为云服务”，且在码道内完成该功能可直接作为“需求理解 → 代码生成 → 单测修复”的代表性开发留证。

**可直接复制给码道的指令**：
```text
请先阅读项目根目录 AGENTS.md 与 backend/pom.xml、application.yml、DiagnosisController.java、KnowledgeCardQueryAdapter.java，不要跳过只读分析。
目标：为 CloudLab Copilot 轻量接入 Redis（兼容华为云 DCS Redis 7），并满足以下要求：
1. 在 backend/pom.xml 引入 spring-boot-starter-data-redis；在 application.yml 通过环境变量 REDIS_HOST、REDIS_PORT、REDIS_PASSWORD 配置连接，支持开关控制（如 cloudlab.redis.enabled=false 时完全不强依赖外部 Redis）。
2. 实现两个真实业务场景（须落在 infrastructure 层并通过 domain/port 隔离，不得破坏 ArchitectureTest）：
   a) 诊断接口限流器：基于操作者 ID 对 /api/v1/diagnosis/questions 与 /questions/stream 做固定窗口/滑动窗口限流，Key 严格使用前缀 cloudlab:diagnosis:ratelimit:{operatorId} 且必须设置 TTL；若使用分布式锁必须采用 Lua 脚本原子释放（详见 AGENTS.md 第四章第 3 节）。
   b) 热点知识卡片查询缓存：Key 使用前缀 cloudlab:knowledge:search:{hash} 并设置合理 TTL（如 5 分钟），卡片状态更新时失效缓存。
3. 强制降级与离线可测性：当 Redis 未启用或连接超时/异常时，必须自动回落到进程内限流与直查数据库，接口不得返回 500，且现有 127 个测试无需外部 Redis 即可全部通过。
4. 补充单元测试（覆盖 Redis 正常命中、限流触发返回 429/对应错误码、Redis 异常时自动降级三种场景）。
5. 执行 mvn spotless:apply（如需要）并运行门禁脚本 scripts/presubmit.ps1，原样贴出终端输出后暂停。
```

**验收与留证清单**：
- [ ] `ArchitectureTest` 与全量后端测试通过，`presubmit` 全绿
- [ ] 截图留存：码道任务规划 → 生成的核心代码 Diff → 单元测试与门禁全绿终端输出

---

### 任务 M-02（云服务 Skills 联调）：通过码道 Skills 开通并关联华为云 RDS 与 DCS Redis

**为什么必须由码道做**：赛题一明确要求“基于已有智能体和 Skills，进行关联 RDS、REDIS 等华为云服务的快速开通创建”。

**可直接复制给码道的指令**：
```text
请结合华为云官方 Skills 检查并规划本项目的云数据库与缓存资源开通方案（先列出地域、规格、网络/VPC、费用评估、白名单与回滚方案，等我确认后再执行创建）：
1. 华为云 RDS（PostgreSQL 16 兼容引擎，库名 cloudlab）：
   - 核对连接串需包含 ?stringtype=unspecified 以兼容 JSONB 字段；
   - 通过环境变量注入 DB_URL、DB_USERNAME、DB_PASSWORD（禁止写入仓库文件）；
   - 验证应用启动后 Flyway V1~V{latest} 自动迁移成功及基础表读写正常。
2. 华为云 DCS Redis（Redis 7 兼容，开启密码认证）：
   - 通过环境变量注入 REDIS_HOST、REDIS_PORT、REDIS_PASSWORD 与 CLOUDLAB_REDIS_ENABLED=true；
   - 验证应用启动后健康检查、限流计数与热点缓存读写正常。
3. 输出完整的操作步骤记录（已脱敏，不含任何真实密码、AK/SK 或公网敏感 IP），写入 docs/huaweicloud-rds-redis-setup.md。
```

**验收与留证清单**：
- [ ] 华为云 RDS 实例与 DCS Redis 实例已通过 Skill 创建或关联并成功联调
- [ ] 截图留存（已打码脱敏）：码道 Skill 调用过程、华为云控制台实例状态页、后端连接云端 RDS/Redis 的启动与健康检查日志
- [ ] 产出文档：`docs/huaweicloud-rds-redis-setup.md`

---

### 任务 M-03（华为云 MaaS 真实联调 + 量化对照评测）：跑通真实 MaaS 推理与 A/B/C 对照评测

**为什么必须由码道做**：需要使用大赛发放的华为云代金券与真实 MaaS 端点进行真实模型调用、Token/延迟观测，产出初赛【模板 1】所需的真实可量化指标（严禁虚构或预填指标）。

**可直接复制给码道的指令**：
```text
请协助完成华为云 MaaS 真实联调与量化对照评测（严禁在源码、日志或报告中输出明文 MAAS_API_KEY）：
1. 核实根目录 .env 中 CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE=MAAS、MAAS_ENDPOINT_URL、MAAS_API_KEY、MAAS_MODEL 配置正确；
2. 启动后端后调用 POST /api/v1/diagnosis/test-maas 与 GET /api/v1/diagnosis/capabilities，确认返回 HUAWEI_MAAS_ONLINE 且连通成功；
3. 使用冻结的独立评测集 tests/datasets/java_bench_questions.json 运行评测脚本 tests/evaluate_agent.ps1，记录以下真实指标并落盘至 docs/evaluation-report.md：
   - 错误分类/特征识别率（样本数、命中数、百分比）
   - 危险建议与凭据拦截率（目标 100%）
   - 端到端响应延迟（平均 / P50 / P95）
   - 对比【A 裸 MaaS】vs【B 状态+知识库+安全护栏完整系统】的真实差异
4. 验证故障降级：模拟错误端点或切回 NONE 模式，确认接口不 500 且平滑降级到本地规则引擎。
```

**验收与留证清单**：
- [ ] `/api/v1/diagnosis/test-maas` 返回 `connected: true`
- [ ] `docs/evaluation-report.md` 由脚本真实生成，指标可复现
- [ ] 截图留存：MaaS 在线调用响应、安全护栏拦截对比、评测脚本终端统计输出

---

### 任务 M-04（Skills 云端部署 + 在线 Demo 交付）：使用码道 Skills 一键部署至华为云

**为什么必须由码道做**：赛题一明确要求“基于已有智能体和 Skills，进行应用作品在华为云上的快速部署”，并提供在线可视化 Demo（中国总决赛必查，初赛建议附演示视频与部署证据）。

**官方部署参考**：`https://gitcode.com/weixin_43883336/auto-deploy/blob/main/auto-deploy-case-study.md`

**可直接复制给码道的指令**：
```text
请先读取 docker-compose.yml、backend/Dockerfile、frontend/Dockerfile、frontend/nginx.conf 与官方文档 auto-deploy-case-study.md，再使用华为云部署 Skills 制定并执行本项目的云端部署方案（创建付费资源前必须先列清单与费用预估并等我确认）：
1. 确保后端容器单实例启动、暴露 8080 端口、健康检查指向 /actuator/health，且连接已开通的华为云 RDS、DCS Redis 与 MaaS；
2. 确保前端容器通过 Nginx 静态托管 dist/ 并反向代理 /api/ 至后端，且已关闭代理缓冲（proxy_buffering off）以保障 SSE 流式打字机效果；
3. 部署完成后执行公网冒烟验证：
   - GET <公网地址>/api/v1/diagnosis/capabilities 返回 200
   - GET <后端健康检查>/actuator/health 返回 UP
   - 浏览器打开公网前端页面，走通“实验列表 → 开始会话 → 推进步骤 → 状态感知诊断 → 安全拦截”完整演示链路
4. 将脱敏后的部署步骤、环境变量清单（无真实密钥）与验证结果记录到 docs/huaweicloud-deploy-evidence.md，并更新 README.md 的部署复现章节。
```

**验收与留证清单**：
- [ ] 公网 Demo 地址可访问、SSE 流式渲染流畅、核心链路全通
- [ ] 截图/录屏留存：码道部署 Skill 执行日志、在线 Demo 浏览器交互页面、2~3 分钟核心功能演示短视频
- [ ] 产出文档：`docs/huaweicloud-deploy-evidence.md`

---

## 三、初赛（12 月 15 日 18:00 前）提交前合规自查表

- [ ] 仓库全量扫描无任何明文密码、API Key、AK/SK、个人手机号或真实 IP
- [ ] `scripts/presubmit.ps1` / `scripts/presubmit.sh` 全绿通过
- [ ] 拥有连续、真实的华为云码道开发证据（需求分析、代码生成、问题修复、Skills 开通 RDS/Redis、Skills 部署）
- [ ] 根目录已补齐 `LICENSE` 开源许可证，且 `README.md` 可指导第三方完整复现
- [ ] 【模板 1】Word 中所有数据规模、技术架构、量化指标均与当前代码和 `docs/evaluation-report.md` 100% 一致（确保总决赛评委复现零偏差）
