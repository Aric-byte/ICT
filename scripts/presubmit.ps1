# CloudLab Copilot 门禁脚本（Windows / PowerShell）
# 顺序执行：Maven 定位 → 凭据防线 → Spotless → 编译 → 测试 → 前端 lint → 前端构建
# 用法：powershell -ExecutionPolicy Bypass -File scripts/presubmit.ps1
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
    if ([string]::IsNullOrWhiteSpace($env:TEST_DB_PASSWORD)) {
        Write-Host "`n=== [PRESUBMIT] Backend Tests ===" -ForegroundColor Cyan
        Write-Host "[ENV] 未检测到 TEST_DB_PASSWORD（或可回退的 DB_PASSWORD），后端集成测试需要真实 PostgreSQL 16。" -ForegroundColor Yellow
        Write-Host "[ENV] 请在项目根 .env 中配置 DB_PASSWORD，或在当前会话设置 TEST_DB_PASSWORD；默认 TEST_DB_URL 为 jdbc:postgresql://localhost:5432/cloudlab，默认账号 postgres。" -ForegroundColor Yellow
        Write-Host "[ENV] 配置模板见 .env.example，填写后重新执行本脚本。" -ForegroundColor Yellow
        Write-Host "FAILED: Backend Tests (exit code 1)" -ForegroundColor Red
        exit 1
    }
    Invoke-Step "Backend Tests" { & $mvn -q test }
}
finally { Pop-Location }

Push-Location $frontend
try {
    if (-not (Test-Path "node_modules")) { npm ci }
    Invoke-Step "Frontend Lint" { npm run lint }
    Invoke-Step "Frontend Build" { npm run build }
}
finally { Pop-Location }

Write-Host "`nALL PRESUBMIT GATES PASSED." -ForegroundColor Green