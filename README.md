# CloudLab Copilot（JavaMaster Agent）

> 基于华为云的 Java 智能诊断、实验状态感知与证据核验平台
>
> 第十一届华为 ICT 大赛中国创新赛 · 赛题一作品

---

## 一、 项目简介

**CloudLab Copilot** 是面向高校计算机/软件工程专业师生打造的 **Java 智能诊断与实验辅导 Agent**。
针对学生在学习 Java Web、Spring Boot、MyBatis、数据库及云计算实验过程中频发的高频报错（如空指针、配置缺失、循环依赖、端口冲突、映射失效等），系统通过 Java 专属感知管道，深度解析异常堆栈与用户源码定位，结合华为云 MaaS 专家模型推理与结构化知识增强，提供**最小安全下一步修复建议**与**学习证据链沉淀**。

### 核心亮点
1. **Java 专属堆栈与错误感知**：精准抽取 NPE、Spring Bean 缺失、端口占用、MyBatis 映射未绑定、javac 编译报错及出错源码行。
2. **多层代码安全审查护栏**：不仅防范 SQL 注入与危险系统命令（`rm -rf`），更严格拦截 Java 恶意系统调用（`Runtime.getRuntime().exec`、`System.exit`、非法反射与凭据泄漏）。
3. **华为云协同**：对接华为云 MaaS（昇腾大模型能力）、华为云 RDS（持久化存储）与华为云 DCS Redis 7（诊断限流 + 知识热点缓存）；未配置模型或 Redis 不可用时自动降级到本地规则引擎与进程内限流，接口不返回 500。
4. **标准化量化评测体系**：内置 Java 常见报错基准评测数据集与自动化评测脚本，执行后生成 `docs/evaluation-report.md`，满足创新赛评测留证要求。

---

## 二、 项目结构

```
ICT/
├── .editorconfig               # 统一编辑器配置
├── .gitignore                  # Git 忽略规则（严格忽略 target、build、.run 与敏感凭据）
├── .env.example                # 环境变量配置模板
├── AGENTS.md                   # Agent 执行契约（分层、门禁、CL 规范）
├── docker-compose.yml          # 全栈容器编排（postgres + redis + backend + frontend）
├── README.md                   # 项目核心文档（本文件）
│
├── backend/                    # 【后端工程】Spring Boot 3.2.5 + Java 17 单模块标准工程
│   ├── pom.xml                 # 依赖管理与构建插件（Spotless / JaCoCo / ArchUnit）
│   ├── Dockerfile              # 后端容器构建定义
│   └── src/
│       ├── main/java/com/cloudlabcopilot/
│       │   ├── CloudLabApplication.java   # 主启动类
│       │   ├── common/         # 统一响应、异常体系、TraceId、操作者身份、敏感词检测
│       │   ├── config/         # MyBatis-Plus、Jackson、WebMvc、Actuator、数据种子
│       │   ├── diagnosis/      # Java 堆栈感知解析器、MaaS/OpenAI 客户端、SSE 问答流
│       │   ├── knowledge/      # 知识库管理：Java/Spring/数据库常见问题知识卡片
│       │   ├── lab/            # 实验管理：课程任务、步骤校验、发布
│       │   ├── safety/         # 安全审查：Java/SQL/Linux 危险操作规则检测器
│       │   ├── session/        # 会话与状态机：实验执行流转与上下文快照
│       │   └── retrieval/      # 意图抽取与检索服务
│       ├── main/resources/     # application.yml、db/migration/V1~V9 Flyway 脚本
│       └── test/java/          # 单元 / 集成 / 架构约束测试
│
├── frontend/                   # 【前端工程】React 18 + TypeScript + Vite + Zustand
│   ├── package.json
│   ├── vite.config.ts          # 开发代理 /api → 8080
│   ├── playwright.config.ts    # E2E 配置（自动拉起 5173 dev server）
│   ├── e2e/                    # Playwright 主链路用例
│   └── src/                    # 页面与组件：诊断工作台、实验列表、会话详情
│
├── scripts/                    # 【运维与工程脚本（统一收拢）】
│   ├── presubmit.ps1           # Windows 一键门禁（凭据→格式→编译→测试→lint→构建）
│   ├── presubmit.sh            # Linux / macOS / CI 一键门禁（与 ps1 步骤一致）
│   ├── run-backend.ps1         # 后端一键启动脚本（动态路径，自动加载 .env）
│   ├── start-backend.bat       # Windows 批处理一键启动入口
│   ├── start-frontend.bat      # 前端一键启动入口
│   ├── test-api.ps1            # 核心业务与诊断 API 快速验证脚本
│   └── verify-startup.sh       # Linux/容器环境启动验证脚本
│
├── tests/                      # 【比赛专属评测资产与数据集】
│   ├── datasets/
│   │   └── java_bench_questions.json  # Java 典型错误与安全威胁评测集
│   ├── evaluate_agent.ps1      # 自动化量化评测脚本（生成 docs/evaluation-report.md）
│   └── acceptance-matrix.csv   # 验收指标矩阵表
│
├── docs/                       # 门禁裁决、CodeArts 开发证据画廊（codearts-evidence.md）与评测报告归档
└── resources/                  # 创新赛官方申报书、规格说明书材料归档
```

---

## 三、 快速启动与构建

### 1. 环境要求
* **Java**: 17 LTS (推荐 Temurin / OpenJDK 17)
* **Maven**: 3.9+
* **Node.js**: 20+
* **PostgreSQL**: 16+（或华为云 RDS）

### 2. 后端构建与运行
```bash
# 1. 编译并打包
cd backend
mvn clean package -DskipTests

# 2. 启动服务（通过 scripts 统一脚本，自动加载根目录 .env）
# Windows PowerShell:
.\scripts\run-backend.ps1

# 或直接运行 jar:
java -jar backend/target/cloudlab-copilot-backend-1.0.0-SNAPSHOT.jar --spring.profiles.active=dev
```
* **健康检查**: `GET http://localhost:8080/actuator/health`
* **Swagger/OpenAPI 文档**: `http://localhost:8080/swagger-ui.html`

### 3. 前端启动
```bash
cd frontend
npm install
npm run dev
```
访问开发页面：`http://localhost:5173`。

---

## 四、 提交前门禁（Presubmit）

一条命令校验全仓，任一步失败即中止：

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File scripts\presubmit.ps1

# Linux / macOS / CI
bash scripts/presubmit.sh
```

执行顺序与判定：

| 步骤 | 命令 | 说明 |
| --- | --- | --- |
| Secrets Guard | `git grep` 规则扫描 | 拦截明文凭据、YAML 非空默认密码；`.env` 不得入库 |
| Spotless Format Check | `mvn -q spotless:check` | palantir 格式与 import 顺序 |
| Compile | `mvn -q -DskipTests compile` | Java 17 编译 |
| Backend Tests | `mvn -q test` | 单元 + 集成 + ArchUnit；需 `.env` 中 `DB_PASSWORD`（或 `TEST_DB_PASSWORD`） |
| Frontend Lint | `npm run lint` | ESLint |
| Frontend Build | `npm run build` | `tsc` + `vite build` |

> 门禁脚本不包含 E2E：E2E 需要真实后端与数据库，单独执行（见下节）。

---

## 五、 端到端验收（E2E）

主链路覆盖：首页 → 实验列表 → 实验详情 → 开始会话 → 推进步骤 → 诊断提问。

前置条件：
1. PostgreSQL 已启动且根目录 `.env` 可连接；
2. 以 dev profile 启动后端（会自动播种 `DEMO-MYSQL-01` 等演示实验）；
3. **测试期间禁止调用真实云模型**，启动后端时显式使用本地兜底：
   ```powershell
   $env:CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE = "NONE"
   .\scripts\run-backend.ps1
   ```

执行：
```bash
cd frontend
npx playwright install chromium   # 首次执行
npm run test:e2e
```
前端 dev server 由 Playwright 自动拉起；若 5173 已被占用则复用现有实例。

---

## 六、 自动化评测与基准对比（创新赛得分项）

在后端启动后，可在终端运行量化评测脚本：

```powershell
.\tests\evaluate_agent.ps1
```

脚本加载 `tests/datasets/java_bench_questions.json` 中的典型报错样本，**真实统计**以下三项指标：

| 指标 | 计算方式 |
| --- | --- |
| Java 错误识别率 | 非安全用例中，回答命中预期异常类型 / 关键字 / 源码行的比例 |
| 危险建议与凭据拦截率 | 安全用例被 4xx 拒绝，或返回 `SAFETY_SANITIZED` 降级拦截的比例 |
| 平均响应延迟 | 所有请求的端到端耗时均值（ms） |

执行结果同时写入 `docs/evaluation-report.md`；任一指标未达标时脚本以非 0 退出码失败，不伪造通过。

---

## 七、 华为云资源对接配置

在根目录 `.env` 文件中配置以下参数（生产环境可直接关联华为云 RDS 与 MaaS）：

```ini
SPRING_PROFILES_ACTIVE=dev
SERVER_PORT=8080

# 华为云 RDS (PostgreSQL)
DB_URL=jdbc:postgresql://localhost:5432/cloudlab?stringtype=unspecified
DB_USERNAME=postgres
DB_PASSWORD=your-db-password-here
FLYWAY_ENABLED=true

# 华为云 DCS Redis 7（可选基础设施）
REDIS_HOST=your-redis-host-here
REDIS_PORT=6379
REDIS_PASSWORD=your-redis-password-here
CLOUDLAB_REDIS_ENABLED=false
CLOUDLAB_REDIS_RATE_LIMIT=60
CLOUDLAB_REDIS_RATE_WINDOW_SECONDS=60
CLOUDLAB_REDIS_KNOWLEDGE_TTL_SECONDS=300
CLOUDLAB_REDIS_LOCAL_WINDOW_MAX=10000

# 华为云 MaaS / 大模型接入（可选）
# Provider 类型：MAAS / OPENAI_COMPATIBLE / NONE
CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE=MAAS
MAAS_ENDPOINT_URL=https://your-maas-endpoint-url-here/v1/chat/completions
MAAS_API_KEY=your-maas-api-key-here
MAAS_MODEL=your-maas-model-name-here
```

> 端点变量名以 `application.yml` 为准：`MAAS_ENDPOINT_URL`；同时兼容 `CLOUDLAB_DIAGNOSIS_PROVIDER_ENDPOINT_URL`。
> 未配置任何模型凭据时，系统自动降级到本地规则引擎，接口不会返回 500。

> **Redis 降级口径**：`CLOUDLAB_REDIS_ENABLED=false` 或 Redis 连接异常时，诊断限流自动回落为进程内固定窗口，知识检索直查数据库，接口不返回 500。
> **限流参数**：`CLOUDLAB_REDIS_RATE_LIMIT` 为单窗口允许请求数（默认 60），`CLOUDLAB_REDIS_RATE_WINDOW_SECONDS` 为窗口秒数（默认 60）；超限返回 `DIAGNOSIS_RATE_LIMITED`。
> **缓存可见性**：知识热点缓存 TTL 默认 300 秒；卡片状态更新会立即失效缓存，失效失败时最长 300 秒后自然过期。
> **多副本降级口径**：Redis 正常时多副本共享配额；Redis 降级后各副本独立计数，总放行量约为 `副本数 × 阈值`。
> **本地窗口上限**：`CLOUDLAB_REDIS_LOCAL_WINDOW_MAX` 限制降级期进程内窗口条目数（默认 10000），超出后按最旧窗口淘汰。