# CloudLab Copilot — 项目进展总结、接手交接文档与后续开发路线图

> **更新日期**：2026-11-27
> **对应赛事**：第十一届华为 ICT 大赛中国创新赛 · 赛题一（基于华为云产品打造 AI 创新应用）
> **关键时间节点**：初赛截止 **2026-12-15 18:00**（创新性 60% + 应用价值 40%，初赛不强制公网 Demo 地址）；全国总决赛 **2027 年 3 月**（须在线可交互 Demo、全量代码与可复现 README、开源仓库截图）
> **代码基线**：`main` 分支最新功能提交 `6b2f3b0`（远程 `origin`：`https://github.com/Aric-byte/ICT.git`）

---

## 一、项目定位与工作区总览

### 1.1 双目录工作区结构

为避免代码仓、参赛配图与码道内部规格混放，当前工作区已按职责拆分为两个顶层目录（位于 `d:\VScode Project\ICT\`）：

| 目录 | 定位 | 是否入 Git | 核心内容 |
| --- | --- | --- | --- |
| `cloudlab-copilot/` | 主工程代码仓 | ✅ 是 | `backend/`（Spring Boot）、`frontend/`（React/TS/Vite）、`docs/`、`scripts/`、`tests/`、`docker-compose.yml`、`AGENTS.md` |
| `competition-materials/` | 参赛申报素材库 | ❌ 否 | `submissions/`（模板 1 Word / 初稿 / 12 页 PPT 大纲 / 3 分钟视频脚本）、`screenshots/`（M-01 / N-01 / 架构图）、`videos/` |

> 说明：`d:\VScode Project\ICT\.codeartsdoer\` 由华为云码道桌面端维护，保存历次 SDD 规格（如 `m01_redis_integration/`、`n01_offline_ready/`、`n02_state_aware/`）。接手时应将码道工作区指向 `d:\VScode Project\ICT\cloudlab-copilot`。

### 1.2 核心架构与治理红线（源自 `AGENTS.md`）

1. **模块化单体四层架构**：严格遵守 `api → application → domain ← infrastructure`，跨模块禁止直接引用对方 `infrastructure`；由 `ArchitectureTest` 三条 ArchUnit 规则零豁免强制检查。
2. **数据库迁移红线**：严禁修改已发布的 `V1~V10__*.sql` 迁移脚本；任何表结构调整只能新建幂等迁移 `V{n}__*.sql`。
3. **凭据零泄漏红线**：严禁在源码、YAML 默认值、测试、日志、文档与截图中出现任何真实密码、AK/SK、API Key、个人手机号或敏感内网/公网 IP；所有敏感配置必须通过 `.env` 或运行环境变量注入。
4. **门禁守门**：任何源码/配置/测试/文档变更合入前，须执行 `scripts/presubmit.ps1`（六步全绿）并保持不跳过任何测试（`skipped=0`）。

---

## 二、当前进展总账（截至 2026-11-27）

### 2.1 关键里程碑与 Git 提交轨迹

| 阶段 / 提交 | 完成内容 | 关键产物 |
| --- | --- | --- |
| `f4bc5b3` 工程收口与凭据加固 | 全仓 Spotless 格式化、清理历史文档明文测试口令、加固 `Secrets Guard`、补充 `docs/codearts-handoff-guide.md` | `scripts/presubmit.ps1`、`docs/codearts-handoff-guide.md` |
| `d9a9dfa` **M-01**：接入华为云 DCS Redis 兼容层 | 实现限流器（`cloudlab:diagnosis:ratelimit:{operatorId}` + HTTP 429 + SSE `stream_version` 首帧）与热点知识缓存（`cloudlab:knowledge:search:{sha256}` + `SCAN` 分批失效），内置有界本地降级与 Micrometer 指标 | `docs/m01-evidence/*`、`docs/codearts-evidence.md` |
| `6b2f3b0` **N-01**：运行链路缺陷修复与离线评测就绪 | ① `docker-compose.yml` 补 `?stringtype=unspecified` 与 Redis 变量认证健康检查；`nginx.conf` 关缓冲支持 SSE；② 前端抽离纯函数 `sseParser.ts`（兼容 CRLF、`error`/`degraded`、HTTP 200 JSON 业务错误）；③ 同步诊断移除跨外部 HTTP 的 `@Transactional` 长事务，新增 `AnswerTextGuard` 与幂等 `V10` 扩容至 200,000 字符；④ 修复 `tests/evaluate_agent.ps1` 与 `scripts/test-api.ps1` 并产出 `OFFLINE_RULE` 离线基线 | `V10__expand_diagnosis_answer_explanation.sql`、`AnswerTextGuard.java`、`sseParser.ts`、`docs/evaluation-baseline-offline.md`、`docs/n01-evidence/*` |

### 2.2 已落地核心模块清单

- **后端（Java 17 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.5 + PostgreSQL 16 + Flyway 10.10 + Spring Data Redis）**：
  - `lab`：实验目录、版本快照、步骤编排、前置条件校验与发布状态机；
  - `session`：学生实验会话状态机、CAS 并发步骤推进、执行记录（`lab_execution_record`）、环境项登记与状态快照；
  - `knowledge`：知识卡片 CRUD/状态流转、与诊断域端口解耦及 Redis `SCAN` 缓存适配器；
  - `retrieval`：意图抽取与知识检索；
  - `safety` & `common.security`：5 类敏感凭据拒收 + 9 条高危命令/代码规则拦截 + 输出二次清洗；
  - `diagnosis`：5 类 Java 堆栈/编译报错解析、Huawei MaaS / OpenAI Compatible / `NONE` 三模式 Provider、SSE 2.0 异步流式推送与 15s 心跳、问答幂等短事务持久化、超长裁剪保护、QA CSV 导出。
- **前端（React 18 + TypeScript 5.5 + Vite 5 + Zustand + Axios）**：
  - 实验列表与详情页、会话执行详情页（`SessionDetail.tsx`）、Java 智能诊断工作台（`DiagnosisPage.tsx`，SSE 实时流式展示 + 6 类典型案例 + 降级/护栏可见标识）、全局布局（`Layout.tsx`）。

### 2.3 真实已验证指标（绝无虚构）

| 检验维度 | 实测结果 | 证据来源 |
| --- | --- | --- |
| 全仓门禁 `scripts/presubmit.ps1` | **6/6 PASSED**（Secrets Guard / Spotless / Compile / Backend Tests / Frontend Lint / Frontend Build） | 2026-11-26 终端实测与 `docs/n01-evidence/presubmit.log` |
| 后端全量测试（Surefire + ArchUnit） | **35 套件 / 162 用例 / 0 失败 / 0 错误 / 0 跳过** | Maven Surefire 实测汇总 |
| 前端纯逻辑单测（`npm run test:unit`） | **13 passed**（`openStream.spec.ts` 4 条 + `sseParser.spec.ts` 9 条，无浏览器/无网络） | Playwright Unit 实测输出 |
| 离线规则基线（`OFFLINE_RULE`，`Provider=NONE`） | Java 错误识别率 **100%（5/5）**；危险建议与凭据拦截率 **100%（3/3）**；平均响应延迟 **20.88 ms** | `docs/evaluation-baseline-offline.md`（未调用 MaaS） |
| API 冒烟验证（`scripts/test-api.ps1`） | 健康检查 → 创建实验 → 保存步骤 → 保存 REQUIRED 前置条件 → 发布 → 诊断问答 **6 步全 `code=200`** | `docs/n01-evidence/test-api.log` |

> **尚未执行 / BLOCKED 项**：
> - 本机 Docker 未运行，`docker-compose.yml` 与 `frontend/nginx.conf` 仅完成静态配置修复与校验，尚未在真实 Docker 容器网络中验证 SSE；
> - 华为云代金券尚未申请，**M-02（云 RDS/DCS 创建）**、**M-03（真实 MaaS A/B 对照评测）**、**M-04（华为云部署）** 处于等待代金券状态。

### 2.4 已就绪的参赛素材（位于 `competition-materials/`）

- 码道实拍截图：`screenshots/M-01/01-codearts-ide-chat-plan.jpg`、`screenshots/N-01/01-codearts-ide-n01-summary.jpg`；
- 工程与架构配图：`screenshots/M-01/02~05`（JaCoCo 覆盖率、门禁汇总、M-01 关键 Diff、Git 轨迹）及 `screenshots/diagrams/01-system-architecture.png`、`02-diagnosis-safety-pipeline.png`；
- 申报文档：`submissions/template1-draft.md`（已同步 `6b2f3b0` 最新实测基线与截图槽位）、`submissions/ppt-outline-12slides.md`、`submissions/demo-video-script-3min.md`、3 份官方 `.docx` 资料。

---

## 三、接手与本地运行指南

### 3.1 环境依赖与环境变量约定

- **基础环境**：JDK 17、PostgreSQL 16（默认库名 `cloudlab`）、Node.js + npm；Docker（可选）；上云部署时还需 Python 3.10+、Git Bash（含 `ssh`/`scp`）与 Terraform 1.8.0+。
- **根目录 `.env` 关键变量名**（具体值由本地自行维护，严禁写入 Git）：
  - 数据库：`DB_URL`（须含 `?stringtype=unspecified`）、`DB_USERNAME`、`DB_PASSWORD`、`TEST_DB_USERNAME`、`TEST_DB_PASSWORD`
  - Redis：`CLOUDLAB_REDIS_ENABLED`（本地无 Redis 时设为 `false`）、`REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`
  - 大模型：`CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE`（离线开发填 `NONE`；联调华为云 MaaS 时填 `MAAS`）、`MAAS_ENDPOINT_URL`、`MAAS_API_KEY`、`MAAS_MODEL`
  - 后续 N-03 邮箱推送（规划中）：`MAIL_HOST`、`MAIL_PORT`、`MAIL_USERNAME`、`MAIL_PASSWORD`、`CLOUDLAB_PULSE_MAIL_ENABLED`（默认 `false` 走 `DRY_RUN` 预览）

### 3.2 常用命令速查

```powershell
# 1. 启动后端（离线 NONE 模式，零云费用）
cd "d:\VScode Project\ICT\cloudlab-copilot"
$env:CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE = "NONE"
.\scripts\run-backend.ps1

# 2. 启动前端开发服务器
cd "d:\VScode Project\ICT\cloudlab-copilot\frontend"
npm run dev

# 3. 运行全仓 6 道自动化门禁（含 Spotless、ArchUnit、Surefire、Frontend Lint/Build）
cd "d:\VScode Project\ICT\cloudlab-copilot"
powershell -ExecutionPolicy Bypass -File .\scripts\presubmit.ps1

# 4. 运行前端纯逻辑单测（无需启动后端与浏览器）
cd "d:\VScode Project\ICT\cloudlab-copilot\frontend"
npm run test:unit

# 5. 运行后端 API 冒烟与离线评测基线（需先启动 NONE 模式后端）
cd "d:\VScode Project\ICT\cloudlab-copilot"
.\scripts\test-api.ps1
.\tests\evaluate_agent.ps1 -BaseUrl "http://localhost:8080/api/v1" -ReportPath "docs/evaluation-baseline-offline.md" -ProviderType NONE
```

### 3.3 仓库卫生与安全提醒

1. 提交前必须排除 `.security/`、`.env`、`.auto-deploy/`、`*.log` 与 `frontend/test-results/`；
2. 早期 `origin/main` 历史提交 `f277335` 曾包含旧本地测试数据库口令（已在后续提交 `f4bc5b3` 中清理）。若 GitHub 仓库设为公开访问，建议顺手轮换本机 PostgreSQL 口令，或按团队策略评估是否重写历史并强推。

---

## 四、后续开发方向与优先级路线图

为同时冲刺赛题一 **“创新性 60% + 应用价值 40%”**，建议按 **P0 → P1 → P2 → P3** 顺序推进；其中 **P0 与 P1 均无需等待华为云代金券**，可立刻用华为云码道继续开发并留证。

### P0（立即执行 · 零云费用）：N-02 实验会话状态感知诊断闭环 + 动态能力状态栏

- **现状**：码道已生成 `.codeartsdoer/specs/n02_state_aware/spec.md`（587 行）与 `design.md`（47,866 字节），待确认后即可直接进入任务拆解与编码。
- **核心交付**：
  1. 后端在 `diagnosis.domain.port` 定义只读 `SessionContextQueryPort`，由 `diagnosis.infrastructure` 跨模块调用会话域公开能力，严禁触碰 `session.infrastructure`，通过 `ArchitectureTest`；
  2. `AskRequest` 携带 `sessionId` 时注入实验名称、步骤进度、脱敏环境项、最近执行记录，完善 `contextCompleteness`（`FULL / PARTIAL / NONE`）与 `CONTEXT_FACT` 引用；`sessionId` 缺失、越权或异常时优雅降级（HTTP 200 + `SESSION_CONTEXT_UNAVAILABLE`）；
     > ⚠️ **架构踩坑提醒（务必发给码道）**：`V6__diagnosis_thread_qa.sql` 定义了唯一约束 `CONSTRAINT uk_citation UNIQUE (answer_id, source_type, source_ref)`。若同一次回答生成多条 `sourceType=CONTEXT_FACT` 的引用，每条 `sourceRef` **必须互不相同**（如 `session:<sessionId>:step` 与 `session:<sessionId>:env`），严禁复用完全相同的 `sourceRef`。
  3. 前端 `SessionDetail.tsx` 新增「携带当前实验状态去诊断」按钮跳转 `/diagnosis?sessionId=..&labCode=..`，`DiagnosisPage.tsx` 展示摘要卡片并透传 `sessionId`；`Layout.tsx` 移除硬编码 `Port 8080`，改调 `/api/v1/diagnosis/capabilities` 动态显示真实引擎状态。
- **可直接发给码道的启动指令**：

```text
N-02 需求规格与设计方案请按以下约束推进到编码与测试执行（N-01 已提交 6b2f3b0，本轮改动暂不执行 git commit）：
1. 数据库约束注意：V6__diagnosis_thread_qa.sql 存在 uk_citation UNIQUE (answer_id, source_type, source_ref)，因此单次回答生成多条 CONTEXT_FACT 引用时，sourceRef 必须唯一区分（如 session:<sessionId>:step 与 session:<sessionId>:env）。
2. 严禁修改 V1~V10 迁移文件，严禁跳过 ArchUnit 或既有测试，继续暂停 M-02/M-04。
3. 完成后运行 mvn spotless:apply、scripts/presubmit.ps1 与 npm run test:unit，输出真实验证摘要后等待我确认提交。
```

---

### P1（核心差异化高分项 · 零云费用 · 预计 2~3 天）：N-03 华为云动态自动采集、AI 分级与邮箱精准推送引擎

- **定位与价值**：将“华为云动态自动采集与邮箱推送”融入平台作为 **`pulse`（华为云动态感知与知识库自进化引擎）**，解决教学/研发知识库“建完即过期”的痛点，并直接形成可展示收件箱 + 知识自进化的高辨识度创新卖点：
  1. **合规多源采集**：仅定时/手动采集华为云官方公开产品动态、公告、更新日志及 ICT 赛事公开通知（禁用任何绕过登录/验证码行为）；以 **内容 SHA-256 指纹 + Redis/DB 去重** 避免重复抓推。
  2. **AI 影响度分级与结构化简报**：结合华为云 MaaS（无 Key 自动降级本地规则分类器）生成影响度分级（`HIGH / MEDIUM / INFO`）、核心变更要点、关联实验避坑建议，并生成可视化 HTML 邮件简报。
  3. **按技术栈画像精准邮箱订阅 + 双模式发信**：用户订阅邮箱并勾选关注技术栈（如 `openGauss`、`RDS`、`DCS Redis`、`ModelArts/MaaS`、`Java/Spring`）；接入标准 SMTP（凭据走 `.env`），并在未配置 SMTP 时自动降级 **`DRY_RUN` 预览模式**，把渲染后的 HTML 邮件持久化并在前端直接预览，保证离线评审 100% 可复现。
  4. **动态 → 知识库双向闭环**：高价值动态支持在 Web 工作台 **一键转为 `DRAFT` 知识卡片**，审核发布后直接进入诊断检索引擎。
- **工程边界**：新增独立领域模块 `pulse`（严守 `api → application → domain ← infrastructure` 与 `ArchitectureTest`）；新增幂等迁移 `V11__cloud_pulse_and_mail_subscription.sql`；`frontend/` 新增「华为云动态与邮箱推送」页面；补齐单元/集成测试与前端纯逻辑单测。
- **可直接发给码道的 N-03 启动指令（待 N-02 提交后使用）**：

```text
请先阅读 AGENTS.md 与 V1~V10 迁移脚本，现在启动零云成本高创新任务【N-03：华为云动态自动采集、AI 分级摘要与邮箱精准推送（pulse 模块）】：
1. 架构与迁移边界：新增独立领域模块 com.cloudlabcopilot.pulse（严格遵循 api -> application -> domain <- infrastructure，不得跨越 ArchitectureTest；严禁修改 V1~V10）；新增幂等迁移 V11__cloud_pulse_and_mail_subscription.sql，新建动态条目表（含 source_url、content_sha256 唯一去重指纹、impact_level、summary、raw_excerpt）、邮箱订阅表（email、tech_stacks、active）与推送记录表（status: SENT/DRY_RUN/FAILED、html_preview）。
2. 合规采集与 AI 摘要：仅针对公开官方动态源提供 HTTP/RSS/HTML 采集适配器与本地示例回放桩（无外网环境或离线测试不失败）；调用现有/端口化摘要能力生成变更要点与影响度（HIGH/MEDIUM/INFO），MaaS 未配置时自动降级本地规则摘要。
3. 邮箱精准推送（双模式）：支持按订阅者关注 techStack 匹配动态；接入 Spring Mail SMTP（全部通过环境变量 MAIL_HOST/MAIL_PORT/MAIL_USERNAME/MAIL_PASSWORD 注入，默认 CLOUDLAB_PULSE_MAIL_ENABLED=false）；关闭或未配 SMTP 时进入 DRY_RUN 模式生成并持久化 HTML 邮件预览，禁止写入任何真实邮箱授权码。
4. 知识自进化闭环：提供“一键将动态转为 DRAFT 知识卡片”端口能力（通过 domain/port 与 knowledge 交互，严禁直连对方 infrastructure）。
5. 前端在 Layout 增加“华为云动态”导航与页面：支持展示采集到的动态与分级标签、触发一次采集/测试推送、管理订阅与预览生成的 HTML 邮件、点击“一键转为知识卡片”。
6. 补齐后端单测/集成测试（去重、技术栈精准匹配、DRY_RUN 邮件生成、转知识卡片、ArchUnit）与前端校验，执行 mvn spotless:apply、scripts/presubmit.ps1 与 npm run test:unit，全绿后输出摘要，暂不 commit。
```

---

### P2（拿到华为云代金券后执行）：M-02 / M-03 / M-04 云原生与官方 Skills 上线闭环

1. **M-02（华为云 RDS + DCS Redis 开通关联）**：
   - 在同一地域（建议 `cn-north-4` 北京四）准备 **RDS PostgreSQL 16**（库名 `cloudlab`）与 **DCS Redis 7**（开启密码认证）；
   - 将连接串（含 `?stringtype=unspecified`）、Redis 主机/口令写入服务器 `.env`，验证 Flyway 自动迁移与限流/缓存生效；
   - 脱敏记录操作与控制台截图至 `docs/huaweicloud-rds-redis-setup.md` 与 `competition-materials/screenshots/M-02/`。
2. **M-03（华为云 MaaS 真实联调与 A/B 对照评测）**：
   - 在 `.env` 配置真实 `MAAS_ENDPOINT_URL`、`MAAS_API_KEY`、`MAAS_MODEL` 与 `CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE=MAAS`；
   - 验证 `/api/v1/diagnosis/test-maas` 返回 `connected: true`；
   - 运行 `.\tests\evaluate_agent.ps1 -ProviderType MAAS -ReportPath docs/evaluation-report.md`，对比离线基线、裸 MaaS 与完整状态感知系统指标，保留控制台与终端截图至 `screenshots/M-03/`。
3. **M-04（使用 `auto-deploy` Skill 一键部署到华为云 ECS）**：
   - 官方参考：`https://gitcode.com/weixin_43883336/auto-deploy/blob/main/auto-deploy-case-study.md`（经已核验：`auto-deploy` **直接安装复用即可，无需手写 Skill**，它通过 Terraform 创建单台 ECS/EIP/安全组/VPC 并用 SCP 上传本地代码，但不含 RDS/Redis，需提前通过 `--env-file` 注入）；
   - 本机准备 Python 3.10+、Git Bash（`ssh`/`scp`）、Terraform 1.8.0+，设置环境变量 `$env:HW_ACCESS_KEY` / `$env:HW_SECRET_KEY`；
   - 在码道安装 Skill：`帮我安装 auto-deploy skill，Skill 地址是：https://gitcode.com/weixin_43883336/auto-deploy`；
   - 部署指令务必指定 **`small` 小规格（2C4G）**（避免默认 4C8G 过度消耗代金券）与 `--env-file` 安全注入；确保 `.auto-deploy/` 已加入 `.gitignore`；
   - 完成公网冒烟（`/actuator/health`、`/api/v1/diagnosis/capabilities`、核心链路 + 邮箱推送界面）与留证截图后，使用 `auto-deploy` 销毁临时云资源避免持续计费。

---

### P3（2026-12-10 ~ 2026-12-14）：初赛封板与材料交付清单

- [ ] 在仓库根目录补齐开源许可证 `LICENSE`（如 Apache-2.0 或 MIT）；
- [ ] 更新 `README.md`：补充 N-02 状态感知、N-03 `pulse` 邮箱推送、Docker/Compose SSE 验证与华为云一键复现步骤；
- [ ] 将 M-02 / M-03 / M-04 真实指标与脱敏截图回填至 `competition-materials/submissions/template1-draft.md`，核对字数限制并导出正式【模板 1】Word 文档；
- [ ] 对照 `competition-materials/submissions/ppt-outline-12slides.md` 制作 8~12 页答辩 PPT；
- [ ] 对照 `competition-materials/submissions/demo-video-script-3min.md` 录制 2~3 分钟真实操作短视频；
- [ ] 执行最终全仓库扫描（无明文凭据）+ `scripts/presubmit.ps1` 全绿 + 推送最终代码到 GitHub / GitCode，于 **2026-12-15 18:00 前** 完成初赛提交。
