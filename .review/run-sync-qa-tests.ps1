# WP-3 一键脚本：起真实服务端 + mock → node 冒烟 → gradle 集成测试 → 收尾。
# 用法：powershell -ExecutionPolicy Bypass -File .review\run-sync-qa-tests.ps1
# 所有后台进程在 finally 中关闭；输出同时写到 docs/ 日志文件。
$ErrorActionPreference = 'Continue'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$Node = 'C:\Users\pjr18\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\node\bin\node.exe'
$JavaHome = 'C:\Users\pjr18\AppData\Local\Android\Jdk\jdk-17.0.21.1+2'
$AndroidHome = Join-Path $env:LOCALAPPDATA 'Android\Sdk'

$SyncPort = 8799
$ModelPort = 8787
$ModelErrorPort = 8788
$DataRoot = Join-Path $env:TEMP "mindflow-qa-sync-$(Get-Date -Format yyyyMMddHHmmss)"

$LogFile = Join-Path $RepoRoot 'docs\android-sync-qa-test-log-2026-12-23.md'
$null = New-Item -ItemType Directory -Force (Split-Path -Parent $LogFile)

function Write-Log([string]$Text) {
    Write-Host $Text
    Add-Content -Path $LogFile -Value $Text -Encoding utf8
}

$processes = @()
try {
    $null = New-Item -ItemType Directory -Force $DataRoot
    Write-Log "# WP-3 同步与问答端到端测试日志 $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
    Write-Log "数据目录：$DataRoot（独立临时目录，不污染 storage/ 与用户同步数据）"

    # ---- 1. 起服务端与 mock -------------------------------------------------
    $env:FILE_SERVICE_PORT = "$SyncPort"
    $env:FILE_STORAGE_DIR = Join-Path $DataRoot 'files'
    $env:SYNC_DIR = Join-Path $DataRoot 'sync'
    $env:USERS_DIR = Join-Path $DataRoot 'users'
    $env:MOCK_PORT = "$ModelPort"

    $serverOut = Join-Path $DataRoot 'server.out.log'
    $server = Start-Process -FilePath $Node `
        -ArgumentList "$RepoRoot\server\start.ts" -WorkingDirectory $RepoRoot `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput $serverOut `
        -RedirectStandardError (Join-Path $DataRoot 'server.err.log')
    $processes += $server

    $mockOut = Join-Path $DataRoot 'mock.out.log'
    $mock = Start-Process -FilePath $Node `
        -ArgumentList "$RepoRoot\mock\model-server.mjs" -WorkingDirectory $RepoRoot `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput $mockOut `
        -RedirectStandardError (Join-Path $DataRoot 'mock.err.log')
    $processes += $mock

    $qaMockOut = Join-Path $DataRoot 'qa-mock.out.log'
    $qaMock = Start-Process -FilePath $Node `
        -ArgumentList "$RepoRoot\.review\mock-model-qa.mjs" -WorkingDirectory $RepoRoot `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput $qaMockOut `
        -RedirectStandardError (Join-Path $DataRoot 'qa-mock.err.log')
    $processes += $qaMock

    function Wait-Port([int]$Port, [string]$Name, [int]$TimeoutSeconds = 60) {
        # 注意：不能用 Invoke-WebRequest 探测——系统代理存在时它会把 127.0.0.1
        # 也走代理并报「无法连接」，造成误判端口未就绪（本次实测踩过）。
        # .NET HttpWebRequest 显式 Proxy=$null 直连本机。
        $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
        while ((Get-Date) -lt $deadline) {
            try {
                $request = [System.Net.HttpWebRequest]::Create("http://127.0.0.1:$Port/")
                $request.Proxy = $null
                $request.Timeout = 2000
                $request.Method = 'GET'
                $response = $request.GetResponse()
                $response.Close()
                Write-Log "$Name 端口 $Port 已就绪（HTTP 200）"
                return $true
            } catch {
                if ($_.Exception.Response) {
                    Write-Log "$Name 端口 $Port 已就绪（HTTP $([int]$_.Exception.Response.StatusCode)）"
                    return $true
                }
                Start-Sleep -Milliseconds 500
            }
        }
        Write-Log "$Name 端口 $Port 在 ${TimeoutSeconds}s 内未就绪"
        return $false
    }

    $serverUp = Wait-Port $SyncPort '同步服务端'
    $mockUp = Wait-Port $ModelPort '模型 mock'
    $qaMockUp = Wait-Port $ModelErrorPort '错误 mock'

    # ---- 2. node 冒烟 ------------------------------------------------------
    Write-Log ''
    Write-Log '== 步骤 2：node 服务端直连冒烟 =='
    $smoke = & $Node "$RepoRoot\.review\sync-qa-e2e.mjs" "http://127.0.0.1:$SyncPort" 2>&1
    $smokeExit = $LASTEXITCODE
    ($smoke | ForEach-Object { Write-Log $_ })

    # ---- 3. gradle 集成测试 -------------------------------------------------
    Write-Log ''
    Write-Log '== 步骤 3：gradle 集成测试（com.mindflow.app.integration.*）=='
    $env:JAVA_HOME = $JavaHome
    $env:ANDROID_HOME = $AndroidHome

    # 主源码可能有并行任务在改：编译失败时等待后重试，最多 5 次
    $gradleOk = $false
    $gradleOutput = @()
    for ($attempt = 1; $attempt -le 5; $attempt++) {
        Write-Log "gradle 第 $attempt 次尝试"
        Push-Location "$RepoRoot\android"
        try {
            $output = & .\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "com.mindflow.app.integration.*" 2>&1
            $code = $LASTEXITCODE
        } finally {
            Pop-Location
        }
        $gradleOutput += $output
        ($output | ForEach-Object { Write-Log $_ })
        if ($code -eq 0) { $gradleOk = $true; break }
        if ($attempt -lt 5) {
            Write-Log "gradle 失败（exit $code），主源码可能正在并发改动，60 秒后重试"
            Start-Sleep -Seconds 60
        }
    }
    $gradleExit = if ($gradleOk) { 0 } else { $LASTEXITCODE }

    # ---- 4. 全量单测（确认主套件未被搞红）---------------------------------
    Write-Log ''
    Write-Log '== 步骤 4：全量 testDebugUnitTest（确认 Assume 守卫不搞红主套件）=='
    Push-Location "$RepoRoot\android"
    try {
        $allOutput = & .\gradlew.bat --no-daemon :app:testDebugUnitTest 2>&1
        $allExit = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    ($allOutput | Select-Object -Last 40 | ForEach-Object { Write-Log $_ })

    Write-Log ''
    Write-Log '== 汇总 =='
    Write-Log "node 冒烟 exit=$smokeExit"
    Write-Log "gradle 集成测试 exit=$gradleExit（5 次重试内）"
    Write-Log "全量单测 exit=$allExit"
}
finally {
    Write-Log ''
    Write-Log '== 收尾：关闭后台进程 =='
    foreach ($proc in $processes) {
        if ($proc -and -not $proc.HasExited) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
            Write-Log "已结束进程 $($proc.Id)（$($proc.ProcessName)）"
        }
    }
    Write-Log "临时数据目录保留在：$DataRoot"
}

if ($smokeExit -ne 0 -or $gradleExit -ne 0) { exit 1 }
exit 0
