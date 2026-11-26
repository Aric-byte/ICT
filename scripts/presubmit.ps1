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

# 统一 git 调用入口：隔离 fsmonitor 等 stderr 噪声，按退出码三分支判定
# 0 = 命中、1 = 无命中、>=2 = 扫描错误；不回显命中内容，只输出文件:行号:规则名
function Invoke-GitGrep {
    param([string[]]$GitArgs)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $raw = & git --no-pager -c core.fsmonitor=false -C $root @GitArgs 2>&1
        $code = $LASTEXITCODE
        $lines = @($raw | ForEach-Object { "$_" })
    }
    finally {
        $ErrorActionPreference = $previous
    }
    [pscustomobject]@{ ExitCode = $code; Lines = $lines }
}

function Select-CredentialHits {
    param([string[]]$Lines, [string]$IgnorePattern)
    @($Lines | Where-Object { $_ -and ($_ -notmatch $IgnorePattern) })
}

function ConvertTo-LocationHits {
    param([string[]]$Lines, [string]$Rule)
    @($Lines | ForEach-Object {
            if ($_ -match '^(?<file>[^:]+):(?<line>[0-9]+):') {
                "$($Matches.file):$($Matches.line):$Rule"
            }
            else {
                $Rule
            }
        })
}

# 0) 凭据泄漏防线（只检测已跟踪文件中的硬编码字面量，忽略占位符）
Invoke-Step "Secrets Guard" {
    $trackedEnv = Invoke-GitGrep @("ls-files", "--error-unmatch", ".env")
    if ($trackedEnv.ExitCode -eq 0 -and $trackedEnv.Lines) {
        Write-Host "禁止提交 .env" -ForegroundColor Red
        exit 1
    }

    $assignmentIgnore = 'your[_-]|<|placeholder|xxxx|\$\{'
    $assignPattern = '^[[:space:]]*(export[[:space:]]+)?(TEST_DB_PASSWORD|DB_PASSWORD|REDIS_PASSWORD|MAAS_API_KEY|HW_SK)[[:space:]]*=[[:space:]]*[^[:space:]]{6,}'
    $assignmentScan = Invoke-GitGrep @("grep", "-n", "-I", "-E", $assignPattern, "--", ":!*.example", ":!.codeartsdoer/**")
    if ($assignmentScan.ExitCode -ge 2) {
        Write-Host "Secrets Guard: git grep 执行失败（exit $($assignmentScan.ExitCode)）" -ForegroundColor Red
        exit 1
    }
    if ($assignmentScan.ExitCode -eq 0) {
        $assignmentFiltered = @(Select-CredentialHits -Lines $assignmentScan.Lines -IgnorePattern $assignmentIgnore)
        if ($assignmentFiltered.Count -gt 0) {
            $assignmentHits = @(ConvertTo-LocationHits -Lines $assignmentFiltered -Rule "ASSIGNMENT_CREDENTIAL")
            $assignmentHits | Write-Host
            Write-Host "疑似明文凭据，请改为环境变量" -ForegroundColor Red
            exit 1
        }
    }

    # 注意：Windows PowerShell 5.1 调用原生 git 会剥离参数中的双引号，
    # 因此这里的正则使用 . 代替引号，避免参数被破坏。
    $xmlIgnore = 'your[_-]|<|placeholder|xxxx|\$\{'
    $xmlPattern = 'name=.?(DB_PASSWORD|MAAS_API_KEY|HW_SK).?[[:space:]]+value=.?[^[:space:]]{6,}'
    $xmlScan = Invoke-GitGrep @("grep", "-n", "-I", "-E", $xmlPattern, "--", ":!*.example", ":!.codeartsdoer/**")
    if ($xmlScan.ExitCode -ge 2) {
        Write-Host "Secrets Guard: git grep 执行失败（exit $($xmlScan.ExitCode)）" -ForegroundColor Red
        exit 1
    }
    if ($xmlScan.ExitCode -eq 0) {
        $xmlFiltered = @(Select-CredentialHits -Lines $xmlScan.Lines -IgnorePattern $xmlIgnore)
        if ($xmlFiltered.Count -gt 0) {
            $xmlHits = @(ConvertTo-LocationHits -Lines $xmlFiltered -Rule "XML_CREDENTIAL")
            $xmlHits | Write-Host
            Write-Host "运行配置中存在明文凭据，请改用环境变量" -ForegroundColor Red
            exit 1
        }
    }

    # YAML 凭据默认值：password: ${DB_PASSWORD:<非空默认值>} 形式一律拦截，空默认值/占位符放行
    $yamlIgnore = 'your[_-]|<|placeholder|xxxx'
    $yamlPattern = '^[[:space:]]*[A-Za-z0-9_.-]*(password|passwd|pwd|secret|token|api[-_]?key|access[-_]?key|credential|ak|sk)[A-Za-z0-9_.-]*[[:space:]]*:[[:space:]]*\$\{[^:}${]+:[^}${]*[^}${[:space:]][^}${]*\}'
    $yamlScan = Invoke-GitGrep @("grep", "-n", "-I", "-E", $yamlPattern, "--", "*.yml", "*.yaml", ":!*.example", ":!.codeartsdoer/**")
    if ($yamlScan.ExitCode -ge 2) {
        Write-Host "Secrets Guard: git grep 执行失败（exit $($yamlScan.ExitCode)）" -ForegroundColor Red
        exit 1
    }
    if ($yamlScan.ExitCode -eq 0) {
        $yamlFiltered = @(Select-CredentialHits -Lines $yamlScan.Lines -IgnorePattern $yamlIgnore)
        if ($yamlFiltered.Count -gt 0) {
            $yamlHits = @(ConvertTo-LocationHits -Lines $yamlFiltered -Rule "YAML_CREDENTIAL_DEFAULT")
            $yamlHits | Write-Host
            Write-Host "YAML 配置存在明文凭据默认值，请改为空默认值并只通过环境变量注入" -ForegroundColor Red
            exit 1
        }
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