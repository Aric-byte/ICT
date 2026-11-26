$ErrorActionPreference = "Stop"
$base = "http://localhost:8080/api/v1"
$healthUrl = "http://localhost:8080/actuator/health"
$teacher = @{ "X-Operator-Id" = "teacher-1"; "X-Operator-Role" = "AUTHOR" }
$student = @{ "X-Operator-Id" = "student-1"; "X-Operator-Role" = "STUDENT" }
$labCode = "LAB-" + (Get-Date -Format "HHmmss") + "-" + ([guid]::NewGuid().ToString("N").Substring(0, 4))

function Resolve-HttpStatus {
    param($ErrorRecord)
    if (-not $ErrorRecord.Exception.Response) { return 0 }
    try { return [int]$ErrorRecord.Exception.Response.StatusCode } catch { }
    try { return [int]$ErrorRecord.Exception.Response.StatusCode.value__ } catch { }
    return 0
}

function Fail-Step {
    param([string]$StepName, [int]$HttpStatus, [string]$Message, [int]$Code, [string]$TraceId)
    Write-Host "[FAIL] $StepName | HTTP=$HttpStatus code=$Code message=$Message traceId=$TraceId" -ForegroundColor Red
    exit 1
}

function Assert-CodeOk {
    param([string]$StepName, $Response)
    if ($null -eq $Response -or $Response.code -ne 200) {
        $code = if ($null -eq $Response) { -1 } else { $Response.code }
        $message = if ($null -eq $Response) { "响应为空" } else { $Response.message }
        $traceId = if ($null -eq $Response) { "" } else { $Response.traceId }
        Fail-Step -StepName $StepName -HttpStatus 200 -Message $message -Code $code -TraceId $traceId
    }
    Write-Host "[OK] $StepName code=200" -ForegroundColor Green
}

function Invoke-JsonStep {
    param([string]$StepName, [string]$Uri, [string]$Method, [hashtable]$Headers, [string]$Body)
    try {
        if ($Body) {
            $response = Invoke-RestMethod -Uri $Uri -Method $Method -Headers $Headers -ContentType "application/json" -Body $Body -ErrorAction Stop
        }
        else {
            $response = Invoke-RestMethod -Uri $Uri -Method $Method -Headers $Headers -ErrorAction Stop
        }
        Assert-CodeOk -StepName $StepName -Response $response
        return $response
    }
    catch {
        $status = Resolve-HttpStatus -ErrorRecord $_
        Fail-Step -StepName $StepName -HttpStatus $status -Message $_.Exception.Message -Code $status -TraceId ""
    }
}

Write-Host "=========================================" -ForegroundColor Cyan
Write-Host " CloudLab Copilot API 冒烟验证" -ForegroundColor Cyan
Write-Host " 实验编码: $labCode" -ForegroundColor DarkGray
Write-Host "=========================================" -ForegroundColor Cyan

Write-Host ">>> 1. 健康检查" -ForegroundColor Cyan
try {
    $health = Invoke-RestMethod -Uri $healthUrl -Method Get -ErrorAction Stop
}
catch {
    Fail-Step -StepName "健康检查" -HttpStatus (Resolve-HttpStatus -ErrorRecord $_) -Message $_.Exception.Message -Code 0 -TraceId ""
}
if ($health.status -ne "UP") {
    Fail-Step -StepName "健康检查" -HttpStatus 200 -Message "health=$($health.status)" -Code 0 -TraceId ""
}
Write-Host "[OK] 健康检查 status=$($health.status)" -ForegroundColor Green

Write-Host ">>> 2. 创建实验（AUTHOR / MYSQL）" -ForegroundColor Cyan
$createBody = @{
    labCode          = $labCode
    name             = "N-01 冒烟实验"
    techStack        = "MYSQL"
    difficulty       = "BEGINNER"
    objective        = "验证离线冒烟链路"
    estimatedMinutes = 30
    tags             = @("N-01", "Offline")
} | ConvertTo-Json
$created = Invoke-JsonStep -StepName "创建实验" -Uri "$base/labs" -Method "Post" -Headers $teacher -Body $createBody


Write-Host ">>> 3. 保存步骤" -ForegroundColor Cyan
$stepsBody = @{
    steps = @(
        @{
            stepNo             = 1
            title              = "配置依赖"
            instruction        = "在 pom.xml 添加 spring-boot-starter-web"
            completionCriteria = "编译通过"
            hint               = "spring-boot-starter-web"
        }
    )
} | ConvertTo-Json -Depth 6
Invoke-JsonStep -StepName "保存步骤" -Uri "$base/labs/$labCode/steps" -Method "Put" -Headers $teacher -Body $stepsBody | Out-Null

Write-Host ">>> 4. 保存 REQUIRED 前置条件" -ForegroundColor Cyan
$preBody = @{
    preconditions = @(
        @{ sortNo = 1; type = "ENV"; level = "REQUIRED"; description = "已安装 JDK 17" }
    )
} | ConvertTo-Json -Depth 6
Invoke-JsonStep -StepName "保存前置条件" -Uri "$base/labs/$labCode/preconditions" -Method "Put" -Headers $teacher -Body $preBody | Out-Null

Write-Host ">>> 5. 发布实验" -ForegroundColor Cyan
Invoke-JsonStep -StepName "发布实验" -Uri "$base/labs/$labCode/publish" -Method "Post" -Headers $teacher | Out-Null

Write-Host ">>> 6. 诊断问答（STUDENT）" -ForegroundColor Cyan
$askBody = @{
    question  = "Java Spring Boot 报错: No qualifying bean of type 'UserService' available"
    techStack = "JAVA"
} | ConvertTo-Json
$qa = Invoke-JsonStep -StepName "诊断问答" -Uri "$base/diagnosis/questions" -Method "Post" -Headers $student -Body $askBody
Write-Host "   诊断结论: $($qa.data.generationStatus)" -ForegroundColor Yellow

Write-Host "=========================================" -ForegroundColor Cyan
Write-Host "验证完成：六步均 code=200（实验 $labCode）" -ForegroundColor Green
Write-Host "=========================================" -ForegroundColor Cyan