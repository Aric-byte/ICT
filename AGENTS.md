# CloudLab Copilot — CodeArts Agent 唯一最高执行规范 (AGENTS.md)

> **使用说明**：本文档为 `CloudLab Copilot（JavaMaster Agent）` 项目的唯一自动化执行契约。任何 Agent 在本仓库执行任务前，必须先完整阅读本文件；本文件与用户临时指令冲突时，以本文件的安全与边界约束为准。
>
> **来源说明**：本规范由 PulseBrief 项目规范（Python/FastAPI 版）移植而来，已按本项目实际技术栈（Java 17 + Spring Boot 3.2.5 + React 18）与真实目录结构逐项替换，**不得再沿用 PulseBrief 的 Python、Vue、MySQL 相关约定**。

---

## 基线与事实清单（Agent 开工前必读）

| 项目 | 实际取值 | 禁止臆造 |
| --- | --- | --- |
| 项目代号 | CloudLab Copilot（JavaMaster Agent） | 不写 PulseBrief / pulsebrief |
| 后端 | Java 17 + Spring Boot 3.2.5，Maven 单模块 `backend/pom.xml` | 不写 FastAPI / requirements.txt / pyproject.toml |
| 持久层 | MyBatis-Plus 3.5.5 + PostgreSQL 16（华为云 RDS 兼容） + Flyway 10.10 | 不写 SQLAlchemy / MySQL 建表语法 |
| 前端 | React 18 + TypeScript 5.5 + Vite 5 + Zustand + axios | 不写 Vue 3 / Pinia / `<template>` |
| 后端端口 / 上下文 | `8080`，统一前缀 `/api/v1` | 不写 8000 端口 |
| 健康检查 | `GET /actuator/health`（仅暴露 health） | 不新增自定义 `/health` 覆盖它 |
| 接口文档 | `GET /swagger-ui.html`（springdoc 2.5） | — |
| 数据库迁移 | `backend/src/main/resources/db/migration/V1~V8__*.sql` | 不修改已发布的迁移脚本 |
| 业务模块 | `common`、`config`、`diagnosis`、`knowledge`、`lab`、`safety`、`session`、`retrieval` | 不在这些之外随意新建业务顶层包 |
| 已有测试 | `backend/src/test/java/**`（单元 + 集成，共 10 个测试类，含 `ArchitectureTest`） | 不删除或跳过任何既有测试 |
| 当前结论 | 主体功能已落地；门禁脚本与 ArchUnit 已补齐，但存量 Spotless 格式、SSE 契约断言与 E2E 尚未对齐 | 不宣称"全部完成" |

---

## 零、Agent 极简对话指令库（可直接复制发给 Agent）

> 每次只发送 **一个** CL 指令，**切勿合并多个 CL**。所有 CL 指令中的"门禁"均指 `scripts/presubmit.ps1`（Windows）或 `scripts/presubmit.sh`（Linux/macOS/CI）。

### 【CL-01 启动指令】工程门禁与骨架核验（增量）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-01：工程门禁脚本、Maven 探测与分层架构校验】。
要求：
1. 仅创建/修改 CL-01 白名单内的文件，禁止改动业务代码；
2. 新建 scripts/presubmit.ps1 与 scripts/presubmit.sh，实现"后端 spotless→编译→测试，前端 lint→构建"的分步门禁；
3. 实际运行门禁脚本，原样贴出完整终端输出后暂停，等待确认。
```

### 【CL-02 启动指令】公共基础设施与数据库（核验 + 补齐）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-02：公共基础设施、Flyway 迁移与数据种子核验】。
要求：
1. 先读 common/、config/、db/migration/ 现有实现，列出与规范不符的差异，禁止重写已通过测试的实现；
2. 只补差量：统一响应/异常码/TraceId/幂等/审计的缺口，新增迁移必须新开 V{n}__ 文件且幂等；
3. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-03 启动指令】实验管理模块（lab）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-03：实验定义、版本、步骤与前置条件增量】。
要求：
1. 严格遵守分层与 Port 边界：api → application → domain ← infrastructure；
2. 新增校验规则必须附带单元测试，禁止为通过测试而放宽断言；
3. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-04 启动指令】会话与状态机（session）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-04：实验会话流转、进度与执行记录增量】。
要求：
1. 状态流转只允许在 SessionStateMachine 中定义，禁止在 Controller/Service 内散落 if-else；
2. 每次流转必须落执行记录与状态快照，并保证幂等；
3. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-05 启动指令】知识库与检索（knowledge + retrieval）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-05：知识卡片治理与意图检索增量】。
要求：
1. 知识内容必须经 KnowledgeCardGuard 校验，禁止绕过护栏直写库；
2. 检索命中必须可解释（命中原因/置信度），并补充离线单测；
3. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-06 启动指令】诊断、安全审查与 MaaS 接入（diagnosis + safety）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-06：Java 堆栈诊断、SSE 问答、安全规则与 MaaS Provider 增量】。
要求：
1. 严禁在测试中发起真实外网/云模型请求，必须使用 Mock Provider；
2. 任一模型调用失败必须走本地规则兜底，不得直接 500；
3. 输出中不得出现明文 API Key（掩码为前 4 位 + ****）；
4. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-07 启动指令】前端工作台（React + Vite）
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-07：诊断工作台、实验列表/详情、会话详情视图增量】。
要求：
1. 仅使用 React 18 + TypeScript + Vite 现有技术栈，禁止引入 Vue/Next.js/新状态库；
2. 所有接口访问必须经 frontend/src/api/request.ts 统一封装，禁止页面内裸写 axios；
3. 在 frontend 目录执行 npm run lint 与 npm run build，贴出输出；
4. 运行门禁脚本，贴出完整输出后暂停。
```

### 【CL-08 启动指令】评测、容器化与发布
```text
请阅读项目根目录下的 AGENTS.md，仅执行【CL-08：评测脚本、E2E 验收、容器化与 README 发布增量】。
要求：
1. 后端容器必须单实例启动，端口 8080，健康检查指向 /actuator/health；
2. E2E 用例不得依赖真实云资源，数据库/缓存使用容器；
3. 运行 tests/evaluate_agent.ps1 与门禁脚本，贴出完整输出后暂停。
```

---

## 第一章：Agent 强制行为铁律（零容忍守则）

1. **单 CL 严控原则**：每次指令只能执行指定的一个 Change List（CL）。禁止跨 CL 编写后续代码，禁止修改当前 CL 白名单之外的文件。
2. **先读后写原则**：修改任何文件前必须先 `Read` 原始文件，严禁依赖猜测包名、路由、字段名或参数结构。涉及接口改动时，必须同时阅读对应的 DTO、Controller 与前端 `types/api.ts`。
3. **禁止假装通过原则**：每个 CL 结束必须实际执行门禁脚本，并在回复中**原样粘贴**终端完整输出（含 `[PRESUBMIT]` 步骤名与 PASSED/FAILED）。禁止手写"已通过""应该没问题"代替真实输出。
4. **遇阻即停原则**：缺少凭据、数据库不可达、依赖下载超时、门禁失败时，必须立即停止并向用户报告失败原因与已尝试命令，严禁伪造凭证、注释掉断言、`-DskipTests` 蒙混过关。
5. **凭证脱敏原则**：
   - 密码、AK/SK、API Key、Webhook 只能存在于根目录 `.env`（已被 `.gitignore` 忽略）；
   - 禁止写入源码、测试、文档、`AGENTS.md`、`.run/`、`.idea/`；
   - **已发现风险**：`.run/Backend (CloudLabApplication).run.xml` 中存在明文数据库密码，且 `.run/` 未被 `.gitignore` 忽略。Agent 不得复制该密码到任何文件，并应在报告中提示用户清理；规范落地后 `.run/` 必须保持本地不提交。
6. **命名与时区统律**：
   - 数据库表名/字段：`snake_case`（如 `lab_definition`、`created_at`）。
   - Java 类：`UpperCamelCase`；方法/变量：`lowerCamelCase`；常量：`UPPER_SNAKE_CASE`。
   - HTTP JSON：外层统一 `ApiResponse` 结构，业务字段 `lowerCamelCase`，禁止混用 `snake_case`。
   - 数据库统一存 UTC；对外展示与定时任务统一按 `Asia/Shanghai`（已由 Jackson `time-zone` 配置保证）。
7. **分层与依赖铁律**（模块化单体 + 六边形）：
   - 依赖方向仅允许 `api → application → domain`，`infrastructure → domain`（实现 Port）；
   - `domain` 层禁止依赖 Spring Web、MyBatis、Jackson 等框架类型；
   - 跨模块只能调用对方 `api` 或 `domain/port`，**禁止直接引用其他模块的 `infrastructure` 包**；
   - Controller 禁止写业务规则，Service 禁止直接拼接 SQL。
8. **非目标防线 (Non-Goals)**：严禁引入 JWT、多用户 RBAC、微服务拆分、Kafka/RabbitMQ、Docker-in-Docker 执行学生代码、Selenium、独立 Nginx 容器（前端镜像内置静态托管）、任何绕过安全审查的逻辑；严禁把本项目改成 Python/Vue 技术栈。

---

## 第二章：项目目录与文件结构约束

```text
ICT/
├── AGENTS.md                         # 本规范文件
├── README.md                         # 对外发布说明（CL-08 维护）
├── .env / .env.example               # 真实凭据仅存 .env；模板只含占位符
├── .gitignore
├── docker-compose.yml                # postgres + redis + backend + frontend
├── scripts/
│   ├── presubmit.ps1                 # 门禁脚本（Windows，CL-01 创建）
│   ├── presubmit.sh                  # 门禁脚本（Linux/CI，CL-01 创建）
│   ├── run-backend.ps1               # 后端一键启动（已存在）
│   ├── start-backend.bat             # Windows 双击启动（已存在）
│   ├── start-frontend.bat            # 前端启动（已存在）
│   ├── test-api.ps1                  # 核心 API 冒烟（已存在）
│   └── verify-startup.sh             # Linux 启动验证（已存在）
├── backend/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/com/cloudlabcopilot/
│       │   ├── CloudLabApplication.java
│       │   ├── common/               # 统一响应、异常、TraceId、脱敏、分页、ID
│       │   ├── config/               # MyBatis-Plus、Jackson、WebMvc、Actuator、Seeder
│       │   ├── diagnosis/            # api / application / domain / infrastructure
│       │   ├── knowledge/            # api / application / domain / infrastructure
│       │   ├── lab/                  # api / application / domain / infrastructure
│       │   ├── safety/               # application / domain
│       │   ├── session/              # api / application / domain / infrastructure
│       │   └── retrieval/            # application / domain
│       ├── main/resources/
│       │   ├── application.yml
│       │   └── db/migration/V1~V8__*.sql
│       └── test/java/com/cloudlabcopilot/
│           ├── unit 级测试（domain 校验、解析器、状态机、安全规则）
│           ├── DiagnosisIntegrationTest.java
│           └── LabSessionIntegrationTest.java
├── frontend/
│   ├── package.json、vite.config.ts、tsconfig.json
│   ├── Dockerfile、nginx.conf
│   └── src/
│       ├── main.tsx、App.tsx
│       ├── api/                      # request.ts、diagnosis.ts、lab.ts、session.ts
│       ├── components/Layout.tsx
│       ├── pages/                    # Home、LabList、LabDetail、SessionDetail、DiagnosisPage
│       ├── router/index.tsx
│       ├── store/index.ts
│       └── types/api.ts
├── tests/
│   ├── datasets/java_bench_questions.json
│   ├── evaluate_agent.ps1
│   └── acceptance-matrix.csv
├── docs/                             # 验收结论与截图（gate-verdict*.md）
├── resources/                        # 申报书与规格材料归档
└── .codeartsdoer/                    # SDD 规格、规则与 Agent 配置（不入库）
```

**结构约束**：
1. 禁止新增与上述职责重复的顶层目录；临时脚本放 `scripts/`，禁止留在仓库根。
2. 每个业务模块固定四层：`api`（Controller + DTO）、`application`（用例编排）、`domain`（模型/规则/Port）、`infrastructure`（Entity/Mapper/Adapter/Provider）；新增文件必须落在对应层。
3. 前端页面放 `pages/`，可复用 UI 放 `components/`，请求封装放 `api/`，禁止在三处之外存放 React 组件。

---

## 第三章：基础环境与自动化门禁脚本

### 1. 环境基线
| 组件 | 版本要求 | 说明 |
| --- | --- | --- |
| JDK | 17（Temurin/OpenJDK） | `javac -version` 必须为 17.x |
| Maven | 3.9+ | 允许使用 `mvn`、项目 `mvnw` 或 `~/.m2/wrapper/dists/**/bin/mvn` 缓存 |
| Node.js | 20+（本机 22.16.0） | 前端构建与 lint |
| PostgreSQL | 16 | 本地或华为云 RDS |
| Redis | 7 | 可选基础设施，未接入时必须有本地降级方案 |

### 2. `scripts/presubmit.ps1`（Windows 门禁，CL-01 必须创建）
```powershell
# CloudLab Copilot 门禁脚本（Windows）
# 顺序执行：Maven 定位 → Spotless → 编译 → 测试 → 前端 lint → 前端构建
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$frontend = Join-Path $root "frontend"

function Resolve-Mvn {
    if (Get-Command mvn -ErrorAction SilentlyContinue) { return "mvn" }
    foreach ($p in @(
        (Join-Path $backend "mvnw.cmd"),
        (Join-Path $env:USERPROFILE ".m2\wrapper\dists")
    )) {
        if (Test-Path $p -PathType Leaf) { return $p }
    }
    $cached = Get-ChildItem -Path (Join-Path $env:USERPROFILE ".m2\wrapper\dists") `
        -Filter "mvn.cmd" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cached) { return $cached.FullName }
    if ($env:MAVEN_HOME) {
        $candidate = Join-Path $env:MAVEN_HOME "bin\mvn.cmd"
        if (Test-Path $candidate) { return $candidate }
    }
    throw "未找到 Maven。请安装 Maven 3.9+，或在 backend 下生成 mvnw。"
}

function Invoke-Step([string]$name, [scriptblock]$action) {
    Write-Host "`n=== [PRESUBMIT] $name ===" -ForegroundColor Cyan
    & $action
    if ($LASTEXITCODE -ne 0) {
        Write-Host "FAILED: $name (exit code $LASTEXITCODE)" -ForegroundColor Red
        exit $LASTEXITCODE
    }
    Write-Host "PASSED: $name" -ForegroundColor Green
}

$mvn = Resolve-Mvn
Write-Host "Maven: $mvn" -ForegroundColor DarkGray

# 0) 凭据泄漏防线（只检测已跟踪文件中的硬编码字面量，忽略占位符）
Invoke-Step "Secrets Guard" {
    $tracked = git -C $root ls-files ".env" 2>$null
    if ($tracked) { Write-Host "禁止提交 .env" -ForegroundColor Red; exit 1 }

    $assignPattern = '^[[:space:]]*(DB_PASSWORD|MAAS_API_KEY|HW_SK)[[:space:]]*=[[:space:]]*[^[:space:]]{6,}'
    $assignmentHits = & git -C $root grep -n -I -E $assignPattern -- ':!*.example' ':!.codeartsdoer' 2>$null |
    Select-String -NotMatch -Pattern 'your[_-]|<|placeholder|xxxx'
    if ($assignmentHits) {
        $assignmentHits | Write-Host
        Write-Host "疑似明文凭据，请改为环境变量" -ForegroundColor Red
        exit 1
    }

    # 注意：Windows PowerShell 5.1 调用原生 git 会剥离参数中的双引号，
    # 因此这里的正则使用 . 代替引号，避免参数被破坏。
    $xmlPattern = 'name=.?(DB_PASSWORD|MAAS_API_KEY|HW_SK).?[[:space:]]+value=.?[^[:space:]]{6,}'
    $xmlHits = & git -C $root grep -n -I -E $xmlPattern -- ':!*.example' ':!.codeartsdoer' 2>$null |
    Select-String -NotMatch -Pattern 'your[_-]|<|placeholder|xxxx|\$\{'
    if ($xmlHits) {
        $xmlHits | Write-Host
        Write-Host "运行配置中存在明文凭据，请改用环境变量" -ForegroundColor Red
        exit 1
    }

    $global:LASTEXITCODE = 0
}

# 集成测试连接本地 PostgreSQL：从 .env 注入进程级环境变量（绝不打印其值）
$envFile = Join-Path $root ".env"
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        if ($_ -match '^\s*([^#][^=]+)=(.*)$') {
            Set-Item -Path "env:$($matches[1].Trim())" -Value $matches[2].Trim()
        }
    }
}
if (-not $env:TEST_DB_PASSWORD -and $env:DB_PASSWORD) { $env:TEST_DB_PASSWORD = $env:DB_PASSWORD }

Push-Location $backend
try {
    Invoke-Step "Spotless Format Check" { & $mvn -q spotless:check }
    Invoke-Step "Compile" { & $mvn -q -DskipTests compile }
    Invoke-Step "Backend Tests" { & $mvn -q test }
}
finally { Pop-Location }

Push-Location $frontend
try {
    if (-not (Test-Path "node_modules")) { npm ci }
    Invoke-Step "Frontend Lint" { npm run lint }
    Invoke-Step "Frontend Build" { npm run build }
} finally { Pop-Location }

Write-Host "`nALL PRESUBMIT GATES PASSED." -ForegroundColor Green
```

### 3. `scripts/presubmit.sh`（Linux / macOS / CI 门禁，CL-01 必须创建）
```bash
#!/usr/bin/env bash
# CloudLab Copilot 门禁脚本（POSIX）：与 presubmit.ps1 步骤保持一一对应
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

step() {
  echo ""
  echo "=== [PRESUBMIT] $1 ==="
}

MVN="$(command -v mvn || true)"
[ -z "$MVN" ] && [ -x "$ROOT/backend/mvnw" ] && MVN="$ROOT/backend/mvnw"
if [ -z "$MVN" ] && [ -d "$HOME/.m2/wrapper/dists" ]; then
  MVN="$(find "$HOME/.m2/wrapper/dists" -type f -name mvn 2>/dev/null | head -n 1)"
fi
if [ -z "$MVN" ] && [ -n "${MAVEN_HOME:-}" ] && [ -x "$MAVEN_HOME/bin/mvn" ]; then
  MVN="$MAVEN_HOME/bin/mvn"
fi
[ -z "$MVN" ] && { echo "未找到 Maven，请安装 Maven 3.9+，或在 backend 下生成 mvnw"; exit 2; }

step "Secrets Guard"
if git -C "$ROOT" ls-files --error-unmatch .env >/dev/null 2>&1; then
  echo "FAILED: .env 已被版本跟踪"; exit 1
fi
ASSIGN_HITS="$(git -C "$ROOT" grep -n -I -E '^[[:space:]]*(DB_PASSWORD|MAAS_API_KEY|HW_SK)[[:space:]]*=[[:space:]]*[^[:space:]]{6,}' -- ':!*.example' ':!.codeartsdoer' 2>/dev/null | grep -v -E 'your[_-]|<|placeholder|xxxx' || true)"
if [ -n "$ASSIGN_HITS" ]; then
  echo "$ASSIGN_HITS"
  echo "FAILED: 疑似明文凭据"; exit 1
fi
XML_HITS="$(git -C "$ROOT" grep -n -I -E 'name="(DB_PASSWORD|MAAS_API_KEY|HW_SK)"[[:space:]]+value="[^"]{6,}"' -- ':!*.example' ':!.codeartsdoer' 2>/dev/null | grep -v -E 'your[_-]|<|placeholder|xxxx|\$\{' || true)"
if [ -n "$XML_HITS" ]; then
  echo "$XML_HITS"
  echo "FAILED: 运行配置中存在明文凭据"; exit 1
fi
echo "PASSED: Secrets Guard"

# 集成测试连接本地 PostgreSQL：从 .env 注入进程级环境变量（绝不打印其值）
if [ -f "$ROOT/.env" ]; then
  while IFS='=' read -r key value; do
    case "$key" in
      ''|\#*) continue ;;
    esac
    export "${key}=${value}"
  done < <(grep -v '^[[:space:]]*#' "$ROOT/.env")
fi
if [ -z "${TEST_DB_PASSWORD:-}" ] && [ -n "${DB_PASSWORD:-}" ]; then
  export TEST_DB_PASSWORD="${DB_PASSWORD}"
fi

step "Spotless Format Check"; ( cd "$ROOT/backend" && "$MVN" -q spotless:check ); echo "PASSED"
step "Compile";                ( cd "$ROOT/backend" && "$MVN" -q -DskipTests compile ); echo "PASSED"
step "Backend Tests";          ( cd "$ROOT/backend" && "$MVN" -q test ); echo "PASSED"
step "Frontend Lint";          ( cd "$ROOT/frontend" && { [ -d node_modules ] || npm ci; } && npm run lint ); echo "PASSED"
step "Frontend Build";         ( cd "$ROOT/frontend" && npm run build ); echo "PASSED"

echo ""
echo "ALL PRESUBMIT GATES PASSED."
```

### 4. 门禁与调试命令速查
| 目的 | 命令 |
| --- | --- |
| 一键门禁 | `powershell -ExecutionPolicy Bypass -File scripts/presubmit.ps1` |
| 仅后端测试 | `backend> mvn test` |
| 仅格式化检查 | `backend> mvn spotless:check`（修复用 `mvn spotless:apply`） |
| 覆盖率报告 | `backend> mvn test jacoco:report` → `target/site/jacoco/index.html` |
| 前端构建 | `frontend> npm run build` |
| 前端开发 | `frontend> npm run dev`（5173） |
| 后端启动 | `.\scripts\run-backend.ps1` |
| 冒烟验证 | `.\scripts\test-api.ps1` |
| 量化评测 | `.\tests\evaluate_agent.ps1`（需后端已启动） |

**门禁铁律**：门禁脚本一旦提交，任何 CL 不得为了让门禁通过而删减步骤（尤其是测试步骤）；确需调整步骤，必须在 CL 报告里单独声明理由。

---

## 第四章：数据模型与 Redis / 幂等规范

### 1. 数据表概要（Flyway 已落地 22 张）
| 分组 | 表 | 用途 |
| --- | --- | --- |
| 基础配置 | `app_config` | 运行期配置键值（如留存天数、默认分页） |
| 公共设施 | `sys_audit_event`、`sys_idempotency_key` | 审计事件、幂等键 |
| 实验管理 | `lab_definition`、`lab_version`、`lab_step`、`lab_precondition` | 实验定义与版本化步骤/前置条件 |
| 会话执行 | `lab_session`、`lab_session_step_progress`、`lab_execution_record`、`lab_session_environment_item`、`lab_session_state_snapshot` | 会话、进度、执行记录、环境快照、状态快照 |
| 知识库 | `knowledge_card`、`knowledge_card_error_pattern`、`knowledge_card_cause` | 知识卡片、错误特征、成因 |
| 诊断问答 | `diagnosis_thread`、`diagnosis_question`、`diagnosis_answer`、`diagnosis_citation` | 问答线程、问题、回答、引用 |
| 模型治理 | `ai_provider_config`、`qa_audit_event`、`diagnosis_retention_run` | 模型配置、问答审计、留存清理批次 |

### 2. 迁移脚本规范
1. 已发布的 `V1~V8__*.sql` **禁止修改**；任何 schema 变更必须新增 `V{n+1}__简短英文说明.sql`。
2. 脚本必须幂等：`CREATE TABLE IF NOT EXISTS`、`CREATE INDEX IF NOT EXISTS`、`INSERT ... ON CONFLICT DO NOTHING`。
3. 字段必须带注释（`COMMENT ON COLUMN`），新增枚举值必须与 Java 枚举保持一致。
4. 禁止在迁移脚本中写入真实凭据、真实手机号/邮箱等个人信息。
5. 回滚策略：不写 `DROP` 语句；需要回退时新增补偿迁移。

### 3. Redis 使用规范
1. 当前代码**尚未接入 Redis**（`docker-compose.yml` 已编排 redis 服务）。在正式接入前，禁止声称"已使用 Redis 缓存/限流"。
2. 接入时必须满足：
   - 分布式锁统一使用 Lua 原子解锁：
     ```lua
     if redis.call("get", KEYS[1]) == ARGV[1] then
         return redis.call("del", KEYS[1])
     else
         return 0
     end
     ```
   - 锁必须设置过期时间，禁止无 TTL 的 `SETNX`；
   - Redis 不可用时必须回落到数据库或进程内实现，接口不得直接 500；
   - 缓存 Key 统一 `cloudlab:{module}:{biz}:{id}` 前缀，禁止无命名空间 Key。

### 4. 幂等与审计
1. 写接口（创建/流转/发布）必须具备幂等能力，优先复用 `sys_idempotency_key` + `common/trace` 现有机制。
2. 关键动作（发布实验、开始/回退会话、调用模型、导出留存数据）必须写 `sys_audit_event`。
3. 审计内容禁止记录完整凭据与完整用户源码，只记录哈希、长度或摘要。

---

## 第五章：各 CL 详细执行剧本

> **通用规则**：每个 CL 只允许"增量"，禁止重写已通过测试的模块；改动前先核对"当前基线"，若基线已满足要求，只补测试或文档并说明"无需代码改动"。

### CL-01：工程门禁与骨架核验
- **目标**：让"一条命令验全仓"成立，并补上分层架构的自动校验。
- **当前基线**：`pom.xml` 已配置 Spotless/JaCoCo/ArchUnit 依赖；`scripts/presubmit.ps1`、`scripts/presubmit.sh` 与 `ArchitectureTest` 已落地；存量 134 个 Java 文件不符合 palantir 格式，`DiagnosisStreamContractTest` 仍断言 `streamVersion=1.0`（实际输出 2.0），两项导致门禁暂未全绿。
- **文件白名单**：`scripts/presubmit.ps1`、`scripts/presubmit.sh`、`.gitignore`、`backend/src/test/java/com/cloudlabcopilot/ArchitectureTest.java`、`AGENTS.md`。
- **验收标准**：
  a. 两个门禁脚本步骤一致，均可独立运行；Maven 缺失时给出可执行的中文提示而非栈溢出；
  b. ArchUnit 至少校验三条规则：分层依赖方向、`domain` 不依赖 `infrastructure`、跨模块不直接引用他模块 `infrastructure`；
  c. 门禁脚本真实运行，逐步输出 PASSED/FAILED 并原样粘贴；**全绿的前置条件**是先由 CL-11 统一格式化存量代码、由 CL-06 对齐 SSE 契约断言，不得通过删减步骤或放宽断言换取通过；
  d. `.run/`、`.idea/` 确认不入库。

### CL-02：公共基础设施与数据库核验
- **当前基线**：`common/*` 与 `V1~V8` 已落地。重点核验：错误码唯一性、`ApiResponse` 结构一致性、TraceId 透传、Flyway 幂等性。
- **文件白名单**：`backend/src/main/java/com/cloudlabcopilot/common/**`、`backend/src/main/java/com/cloudlabcopilot/config/**`、`backend/src/main/resources/db/migration/V9__*.sql`（如需）、对应测试。
- **验收标准**：
  a. 任一异常都返回统一 `ApiResponse`，含 `code`/`message`/`traceId`；
  b. 新增迁移可在空库与已有库上分别执行成功（幂等）；
  c. 种子数据重复执行不产生重复行；
  d. 不出现明文凭据。

### CL-03：实验管理模块（lab）
- **当前基线**：`lab` 四层齐全，含 `LabCodeValidator`/`StepValidator`/`PreconditionValidator`/`TagValidator` 与发布/归档/版本差异接口。
- **文件白名单**：`backend/src/main/java/com/cloudlabcopilot/lab/**`、`backend/src/test/java/com/cloudlabcopilot/lab/**`。
- **验收标准**：
  a. 发布前必须通过全部校验（编码格式、步骤序号连续性、前置条件类型合法、标签去重）；
  b. 版本状态机只允许 `DRAFT → PUBLISHED → ARCHIVED`，非法迁移返回明确错误码；
  c. 同一实验同一时刻仅一个生效版本；
  d. 新增规则必须有单元测试覆盖正反例。

### CL-04：会话与状态机（session）
- **当前基线**：`SessionStateMachine`、进度、执行记录、环境项、状态快照均已实现，含超时清理。
- **文件白名单**：`backend/src/main/java/com/cloudlabcopilot/session/**`、对应测试。
- **验收标准**：
  a. 合法流转：开始 → 推进/回退/暂停/恢复 → 完成/放弃；非法流转返回 `code` 并保持原状态；
  b. 每次流转落 1 条执行记录 + 1 条状态快照，且幂等；
  c. 文本提交超长（> `cloudlab.session.text.max-length`）被拒绝并提示上限；
  d. 并发推进同一会话不产生双重进度（需补并发测试或数据库层保护）。

### CL-05：知识库与检索（knowledge + retrieval）
- **当前基线**：知识卡片 CRUD + 护栏 + 检索意图抽取已实现。
- **文件白名单**：`backend/src/main/java/com/cloudlabcopilot/knowledge/**`、`backend/src/main/java/com/cloudlabcopilot/retrieval/**`、对应测试。
- **验收标准**：
  a. 卡片入库前必须经 `KnowledgeCardGuard`，违规内容（注入话术、凭据、外链脚本）被拒；
  b. 检索结果包含命中特征与置信度；
  c. 无命中时返回空列表而非异常。

### CL-06：诊断、安全审查与 MaaS（diagnosis + safety）
- **当前基线**：`JavaErrorParser`、`DiagnosisService`、`QaThreadService`、SSE 流式问答、`MaasChatProvider`/`OpenAiCompatibleProvider`/`NoneProvider`、`SafetyChecker` 均已实现。
- **文件白名单**：`backend/src/main/java/com/cloudlabcopilot/diagnosis/**`、`backend/src/main/java/com/cloudlabcopilot/safety/**`、对应测试。
- **验收标准**：
  a. 典型 Java 错误（NPE、Bean 缺失、端口占用、MyBatis 绑定失败、javac 编译错误）能定位到错误类型与源码行；
  b. 危险操作（`Runtime.getRuntime().exec`、`System.exit`、`rm -rf`、SQL 拼接注入、凭据泄漏）100% 被拦截并给出替代建议；
  c. 模型超时/报错时自动降级到本地规则引擎，响应中标注 `degraded=true`；
  d. SSE 断流可控，客户端断开后服务端停止推理；
  e. 日志/响应中 API Key 必须掩码。

### CL-07：前端工作台（React + Vite）
- **当前基线**：5 个页面（Home、LabList、LabDetail、SessionDetail、DiagnosisPage）、统一 `request.ts`、Zustand store 已实现。
- **文件白名单**：`frontend/src/**`、`frontend/package.json`、`frontend/vite.config.ts`。
- **验收标准**：
  a. `npm run lint` 与 `npm run build` 均通过（`tsc` 无类型错误）；
  b. 所有后端调用经 `api/request.ts`，含统一错误提示与 traceId 展示；
  c. 诊断流式输出可逐段渲染，断流后 UI 给出明确状态；
  d. 空态/加载态/错误态三态齐全；
  e. 禁止 `dangerouslySetInnerHTML` 渲染模型原始输出，必要时必须先做白名单转义。

### CL-08：评测、容器化与发布
- **当前基线**：`docker-compose.yml`、`backend/Dockerfile`、`frontend/Dockerfile`、`tests/evaluate_agent.ps1`、`acceptance-matrix.csv` 已存在；Playwright E2E 未落地。
- **文件白名单**：`backend/Dockerfile`、`frontend/Dockerfile`、`docker-compose.yml`、`tests/**`、`docs/**`、`README.md`。
- **验收标准**：
  a. `docker compose up --build` 后 `/actuator/health` 返回 `UP`，前端 80 端口可访问；
  b. 评测脚本输出：错误识别率、危险建议拦截率、平均响应延迟三项指标，并写入 `docs/`；
  c. E2E 覆盖主链路：首页 → 实验列表 → 开始会话 → 推进步骤 → 诊断提问；
  d. README 中的启动步骤与实际命令逐个核对无差异。

---

## 第六章：报告与交付模板

### 1. 每个 CL 的回复格式（必须包含）
```text
【CL-0X 执行报告】
1. 改动清单
   - 新增：xxx
   - 修改：xxx
   - 仅阅读未改：xxx
2. 关键实现说明（≤ 10 行）
3. 门禁真实输出（终端原文粘贴，禁止删减）
4. 未完成/风险/待确认（无则写"无"）
5. 下一步建议（仅建议，不擅自执行下一个 CL）
```

### 2. 交付前检查清单
- [ ] 门禁脚本全绿，且输出已原文粘贴
- [ ] 无新增明文凭据（含 `.run/`、`.idea/`、测试、文档）
- [ ] 新增/修改的接口与 `frontend/src/types/api.ts` 保持一致
- [ ] 新增数据库变更均为新 `V{n}__` 幂等脚本
- [ ] 新增业务规则有正反例测试
- [ ] 未引入非目标技术（JWT/Kafka/微服务/Selenium/Vue）
- [ ] 已更新必要的 `README.md` 与 `docs/` 验收记录

---

## 附录 A：当前已知差距（Agent 可主动补齐，但需单独 CL 授权）

| 差距 | 现状 | 影响 | 建议 CL |
| --- | --- | --- | --- |
| 门禁脚本 | `scripts/presubmit.*` 已落地，但 Spotless 存量违规导致 RED | 无法一条命令验证全仓 | CL-11 全仓格式化后转绿 |
| ArchUnit 分层约束 | 已补 `ArchitectureTest`（3 条规则，2 处历史豁免） | `diagnosis/retrieval` 仍直连 `knowledge/infrastructure` | CL-05 消除豁免 |
| Spotless 存量违规 | 134 个 Java 文件不符合 palantir 格式 | `spotless:check` 门禁 RED | 新增 CL-11（需用户授权） |
| SSE 契约断言过时 | 测试断言 `streamVersion=1.0`，实际输出 `2.0` | 2 个测试失败 | CL-06 |
| E2E 缺失 | 无 Playwright 用例 | 主链路无自动验收 | CL-08 |
| `evidence`/`report`/`evaluation` 模块缺失 | 代码中无这三个包 | 证据链与量化报告未闭环 | 新增 CL-09/CL-10（需用户授权） |
| Redis 未接入 | 仅 docker-compose 编排 | 分布式锁/限流无实际实现 | 新增 CL-12（需用户授权） |
| `.run/` 明文密码 | 已取消 git 跟踪并加入 `.gitignore`（本地文件保留） | 仍需用户自行更换泄露过的数据库密码 | CL-01 已完成 |

## 附录 B：术语表

**Change List（CL）**：一次受白名单约束的最小可交付改动集合，一次对话只执行一个。
**门禁（Presubmit）**：提交前必须通过的自动化检查链：格式 → 编译 → 测试 → 前端 lint → 前端构建。
**模块化单体**：所有业务模块部署为同一个 Spring Boot 应用，模块间以包边界与 Port 接口隔离。
**Port / Adapter**：`domain/port` 定义业务所需能力接口，`infrastructure/adapter` 用 MyBatis、HTTP 等具体技术实现。
**降级（Degraded）**：云模型调用失败时切换到本地规则引擎，响应显式标注降级状态。
**证据链（Evidence）**：诊断结论所依赖的错误堆栈、源码位置、知识命中与安全审查结果的可追溯集合。

---

**执行准则终点：严格遵守上述每一项约束，保持高标准交付；任何无法验证的"已完成"，一律视为未完成。**