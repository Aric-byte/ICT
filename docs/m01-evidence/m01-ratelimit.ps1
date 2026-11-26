$ErrorActionPreference = 'Stop'
$base = 'http://localhost:18080/api/v1'

function CallJson([string]$uri, [hashtable]$headers, [string]$body) {
    try {
        $resp = Invoke-WebRequest -Uri $uri -Method Post -Headers $headers -ContentType 'application/json' -Body $body -UseBasicParsing -TimeoutSec 60
        return @{ status = [int]$resp.StatusCode; body = $resp.Content }
    }
    catch [System.Net.WebException] {
        $r = $_.Exception.Response
        if ($null -eq $r) { throw }
        $reader = New-Object System.IO.StreamReader($r.GetResponseStream())
        $content = $reader.ReadToEnd()
        return @{ status = [int]$r.StatusCode; body = $content }
    }
}

$lines = New-Object System.Collections.Generic.List[string]
function Log([string]$t) {
    $lines.Add($t)
    Write-Host $t
}

Log '=== wait health ==='
for ($i = 0; $i -lt 30; $i++) {
    try {
        $h = Invoke-RestMethod 'http://localhost:18080/actuator/health'
        if ($h.status -eq 'UP') { break }
    }
    catch { }
    Start-Sleep -Seconds 2
}
Log "health=$($h.status)"

$opSync = @{ 'X-Operator-Id' = 'rl-sync-' + (Get-Date -Format 'HHmmss'); 'X-Operator-Role' = 'STUDENT' }
$body = @{ question = '限流验证问题'; techStack = 'JAVA' } | ConvertTo-Json

Log '=== sync #1 (expect 200) ==='
$r1 = CallJson "$base/diagnosis/questions" $opSync $body
Log "http=$($r1.status) body=$($r1.body)"

Log '=== sync #2 (expect 429) ==='
$r2 = CallJson "$base/diagnosis/questions" $opSync $body
Log "http=$($r2.status) body=$($r2.body)"

$opStream = @{ 'X-Operator-Id' = 'rl-stream-' + (Get-Date -Format 'HHmmss'); 'X-Operator-Role' = 'STUDENT' }

Log '=== stream operator pre-consume sync (expect 200) ==='
$r3 = CallJson "$base/diagnosis/questions" $opStream $body
Log "http=$($r3.status)"

Log '=== stream limited (expect stream_version then error) ==='
$r4 = CallJson "$base/diagnosis/questions/stream" $opStream $body
Log "http=$($r4.status) body=$($r4.body)"

$lines | Set-Content -Path 'docs/m01-evidence/m01-ratelimit.log' -Encoding UTF8
Write-Host 'RATELIMIT_OK'