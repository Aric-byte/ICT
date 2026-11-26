$ErrorActionPreference = 'Stop'
$base = 'http://localhost:18080/api/v1'
$teacher = @{ 'X-Operator-Id' = 'teacher-m01'; 'X-Operator-Role' = 'AUTHOR' }
$student = @{ 'X-Operator-Id' = 'student-m01'; 'X-Operator-Role' = 'STUDENT' }
$lines = New-Object System.Collections.Generic.List[string]

function Log([string]$text) {
    $lines.Add($text)
    Write-Host $text
}

try {
    Log '=== 1. health ==='
    $h = Invoke-RestMethod 'http://localhost:18080/actuator/health'
    Log "health=$($h.status) redisComponent=$([bool]$h.components.redis)"

    Log '=== 2. capabilities ==='
    $c = Invoke-RestMethod "$base/diagnosis/capabilities" -Headers $student
    Log "code=$($c.code) status=$($c.data.status) streamVersion=$($c.data.streamVersion)"

    Log '=== 3. sync diagnosis ==='
    $ask = @{ question = 'Java Spring Boot 报错: No qualifying bean of type UserService available'; techStack = 'JAVA' } | ConvertTo-Json
    $qa = Invoke-RestMethod "$base/diagnosis/questions" -Method Post -Headers $student -ContentType 'application/json' -Body $ask
    Log "code=$($qa.code) generationStatus=$($qa.data.generationStatus) citations=$($qa.data.citations.Count)"

    Log '=== 4. labs list ==='
    $labs = Invoke-RestMethod "$base/labs" -Headers $student
    Log "code=$($labs.code) total=$($labs.data.total)"

    Log '=== 5. create lab ==='
    $code = 'LAB-M01-' + (Get-Date -Format 'HHmmss')
    $body = @{ labCode = $code; name = 'M01 冒烟实验'; techStack = 'MYBATIS'; difficulty = 'BEGINNER'; objective = '验证 M-01 端到端链路'; estimatedMinutes = 10; tags = @('Java', 'M01') } | ConvertTo-Json
    $create = Invoke-RestMethod "$base/labs" -Method Post -Headers $teacher -ContentType 'application/json' -Body $body
    Log "code=$($create.code) labCode=$($create.data.labCode)"

    Log '=== 6. save steps ==='
    $steps = @{ steps = @(@{ stepNo = 1; title = '配置依赖'; instruction = 'pom.xml 添加 starter-web'; completionCriteria = '编译通过'; hint = 'starter-web' }) } | ConvertTo-Json -Depth 6
    $s = Invoke-RestMethod "$base/labs/$code/steps" -Method Put -Headers $teacher -ContentType 'application/json' -Body $steps
    Log "code=$($s.code)"

    Log '=== 6.5 save preconditions ==='
    $pre = @{ preconditions = @(@{ sortNo = 1; type = 'ENV'; level = 'REQUIRED'; description = '已安装 JDK 17' }) } | ConvertTo-Json -Depth 6
    $pr = Invoke-RestMethod "$base/labs/$code/preconditions" -Method Put -Headers $teacher -ContentType 'application/json' -Body $pre
    Log "code=$($pr.code)"

    Log '=== 7. publish ==='
    $p = Invoke-RestMethod "$base/labs/$code/publish" -Method Post -Headers $teacher
    Log "code=$($p.code)"
    $detail = Invoke-RestMethod "$base/labs/$code" -Headers $student
    Log "detail code=$($detail.code) labId=$($detail.data.labId) versionNo=$($detail.data.versionNo)"

    Log '=== 8. start session ==='
    $startBody = @{ labId = $detail.data.labId; versionNo = $detail.data.versionNo; preconditionConfirmed = $true; confirmedPreconditionIds = @() } | ConvertTo-Json
    $session = Invoke-RestMethod "$base/sessions" -Method Post -Headers $student -ContentType 'application/json' -Body $startBody
    $sessionId = $session.data.sessionId
    Log "code=$($session.code) sessionId=$sessionId status=$($session.data.status) currentStepNo=$($session.data.currentStepNo)"

    Log '=== 9. advance step ==='
    $adv = @{ expectStepNo = 1 } | ConvertTo-Json
    $a = Invoke-RestMethod "$base/sessions/$sessionId/advance" -Method Post -Headers $student -ContentType 'application/json' -Body $adv
    Log "code=$($a.code) currentStepNo=$($a.data.currentStepNo) status=$($a.data.status)"

    Log '=== 10. session context ==='
    $ctx = Invoke-RestMethod "$base/sessions/$sessionId/context" -Headers $student
    Log "code=$($ctx.code) stateLabel=$($ctx.data.stateLabel)"

    Log '=== 11. diagnosis with session context ==='
    $ask2 = @{ question = '当前实验步骤遇到 Spring Boot 启动失败'; techStack = 'JAVA'; labCode = $code; sessionId = $sessionId } | ConvertTo-Json
    $qa2 = Invoke-RestMethod "$base/diagnosis/questions" -Method Post -Headers $student -ContentType 'application/json' -Body $ask2
    Log "code=$($qa2.code) generationStatus=$($qa2.data.generationStatus) citations=$($qa2.data.citations.Count)"

    Log '=== SMOKE_OK ==='
}
catch {
    Log "SMOKE_FAILED: $($_.Exception.Message)"
    throw
}
finally {
    $lines | Set-Content -Path 'docs/m01-evidence/m01-e2e-smoke.log' -Encoding UTF8
}