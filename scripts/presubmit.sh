#!/usr/bin/env bash
# CloudLab Copilot 门禁脚本（Linux / macOS / CI）：与 presubmit.ps1 步骤一一对应
# 用法：bash scripts/presubmit.sh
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

# 统一扫描入口：0=命中、1=无命中、>=2=扫描错误；只输出文件:行号:规则名，不回显命中内容
scan_secret() {
  local rule="$1" pattern="$2" ignore="$3"
  shift 3
  local out rc filtered
  out="$(git --no-pager -c core.fsmonitor=false -C "$ROOT" grep -n -I -E "$pattern" -- "$@" 2>/dev/null)" && rc=0 || rc=$?
  if [ "$rc" -eq 1 ]; then
    return 0
  fi
  if [ "$rc" -ge 2 ]; then
    echo "FAILED: $rule 扫描错误（git grep exit $rc）"
    return 1
  fi
  filtered="$(printf '%s\n' "$out" | grep -vE "$ignore" || true)"
  if [ -z "$filtered" ]; then
    return 0
  fi
  printf '%s\n' "$filtered" | awk -v rule="$rule" -F: '{ print $1 ":" $2 ":" rule }'
  echo "FAILED: $rule 命中疑似明文凭据"
  return 1
}

ASSIGN_PATTERN='^[[:space:]]*(export[[:space:]]+)?(TEST_DB_PASSWORD|DB_PASSWORD|REDIS_PASSWORD|MAAS_API_KEY|HW_SK)[[:space:]]*=[[:space:]]*[^[:space:]]{6,}'
XML_PATTERN='name="(DB_PASSWORD|MAAS_API_KEY|HW_SK)"[[:space:]]+value="[^"]{6,}"'
YAML_PATTERN='^[[:space:]]*[A-Za-z0-9_.-]*(password|passwd|pwd|secret|token|api[-_]?key|access[-_]?key|credential|ak|sk)[A-Za-z0-9_.-]*[[:space:]]*:[[:space:]]*\$\{[^:}${]+:[^}${]*[^}${[:space:]][^}${]*\}'

scan_secret "ASSIGNMENT_CREDENTIAL" "$ASSIGN_PATTERN" 'your[_-]|<|placeholder|xxxx|\$\{' ':!*.example' ':!.codeartsdoer/**' || exit 1
scan_secret "XML_CREDENTIAL" "$XML_PATTERN" 'your[_-]|<|placeholder|xxxx|\$\{' ':!*.example' ':!.codeartsdoer/**' || exit 1
scan_secret "YAML_CREDENTIAL_DEFAULT" "$YAML_PATTERN" 'your[_-]|<|placeholder|xxxx' '*.yml' '*.yaml' ':!*.example' ':!.codeartsdoer/**' || exit 1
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
step "Backend Tests"
if [ -z "${TEST_DB_PASSWORD:-}" ]; then
  echo "[ENV] 未检测到 TEST_DB_PASSWORD（或可回退的 DB_PASSWORD），后端集成测试需要真实 PostgreSQL 16。"
  echo "[ENV] 请在项目根 .env 中配置 DB_PASSWORD，或在当前会话设置 TEST_DB_PASSWORD；默认 TEST_DB_URL 为 jdbc:postgresql://localhost:5432/cloudlab，默认账号 postgres。"
  echo "[ENV] 配置模板见 .env.example，填写后重新执行本脚本。"
  echo "FAILED: Backend Tests (exit code 1)"
  exit 1
fi
( cd "$ROOT/backend" && "$MVN" -q test ); echo "PASSED"
step "Frontend Lint";          ( cd "$ROOT/frontend" && { [ -d node_modules ] || npm ci; } && npm run lint ); echo "PASSED"
step "Frontend Build";         ( cd "$ROOT/frontend" && npm run build ); echo "PASSED"

echo ""
echo "ALL PRESUBMIT GATES PASSED."