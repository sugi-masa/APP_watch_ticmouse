# Build a limited Wear OS Bluetooth diagnostic report without clearing logcat.
[CmdletBinding()]
param([string]$Serial, [switch]$Snapshot)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { throw "ADB not found: $adb" }

function Read-WatchAddress([string]$Prompt) {
    $endpoint = (Read-Host $Prompt).Trim()
    if ($endpoint -notmatch '^(\d{1,3}\.){3}\d{1,3}:\d{1,5}$') {
        throw 'IPアドレスとポートを 192.168.1.10:34567 の形式で入力してください。'
    }
    return $endpoint
}

function Test-WatchDevice([string]$Id) {
    $feature = & $adb -s $Id shell pm has-feature android.hardware.type.watch
    return ($LASTEXITCODE -eq 0 -and "$feature".Trim() -eq 'true')
}

function Protect-WatchLine([string]$Line) {
    $Line -replace '(?i)(?:(?:[a-f0-9X]{2}:){5}[a-f0-9X]{2}|\b[a-f0-9]{12}\b)', '[BT]' -replace '\b(?:\d{1,3}\.){3}\d{1,3}\b', '[IP]' -replace '(?i)(device|host|bondedPc)=\S+', '$1=[redacted]'
}

if (!$Serial) {
    $online = @(& $adb devices | ForEach-Object {
        if ($_ -match '^(\S+)\s+device\s*$' -and $_ -notlike 'emulator-*') { $Matches[1] }
    })
    if ($online.Count -eq 1 -and (Test-WatchDevice $online[0])) { $Serial = $online[0] }
}
if (!$Serial) {
    Write-Host '時計とPCを同じWi-Fiに接続し、時計のワイヤレスデバッグをオンにしてください。'
    $pair = Read-Host 'このPCとのADBペア設定が初めてなら y、設定済みなら Enter'
    if ($pair -eq 'y') {
        $pairAddress = Read-WatchAddress '時計の「新しいデバイスをペア設定」に表示された IP:ペア設定用ポート'
        Write-Host '次に時計の6桁コードを入力してください。'
        & $adb pair $pairAddress
        if ($LASTEXITCODE -ne 0) { throw 'ペア設定に失敗しました。新しいコードで再度お試しください。' }
    }
    $Serial = Read-WatchAddress '時計のワイヤレスデバッグの最初の画面に戻り、IP:接続用ポート'
    & $adb connect $Serial
    Start-Sleep -Seconds 1
}
if (!(Test-WatchDevice $Serial)) { throw '時計への接続を確認できません。接続用ポートと時計側の許可を確認してください。' }
$model = (& $adb -s $Serial shell getprop ro.product.model)
Write-Host "接続先  $model"
$start = & $adb -s $Serial shell date '+%m-%d_%H:%M:%S'
if ($LASTEXITCODE -ne 0) { throw '時計の時刻を取得できません。' }
Write-Host "開始時刻（時計）  $start"
if (!$Snapshot) {
    [void](Read-Host '時計で「HID接続」を押し、結果が出たらアプリを開いたままここでEnter')
}
$package = 'com.example.ticmouseproto'
$info = & $adb -s $Serial shell dumpsys package $package
$activeUser = & $adb -s $Serial shell am get-current-user
$appOps = & $adb -s $Serial shell cmd appops get --user $activeUser $package BLUETOOTH_CONNECT
$uidOps = & $adb -s $Serial shell cmd appops get --user $activeUser --uid $package BLUETOOTH_CONNECT
$services = & $adb -s $Serial shell dumpsys activity services $package
$state = & $adb -s $Serial shell dumpsys bluetooth_manager
if ($LASTEXITCODE -ne 0) { throw '時計との接続が切れました。再接続してください。' }
$log = & $adb -s $Serial logcat -b main -b system -b crash -v threadtime -d -t 8000
if ($LASTEXITCODE -ne 0) { throw 'logcatの取得に失敗しました。' }
$pattern = 'TicMouseHID|BluetoothHidDeviceBinder|HidDev|Hid[_ .-]?Device|BluetoothHid|btif_hd|bta_hd|bt_btif.*(register_app:|BT-HD|BTA_HD_|[ _]hid[ _])|bt_stack.*\b(HID|SDP)\b|registerApp.*HID|BLUETOOTH_CONNECT.*(denied|reject|ignore)|another app is registered|not foreground.*HID'
$summary = @($state | Where-Object { $_ -match "$pattern|ScanMode:|^\s*(enabled|state):" })
$events = @($log | Where-Object { $_ -match $pattern })
$busyRegister = @($events | Where-Object { $_ -match 'register_app: application already registered' })
$busyUnregister = @($events | Where-Object { $_ -match 'unregister_app: BT-HD deregistering in progress' })
$folder = Join-Path $PSScriptRoot 'TicWatch-Logs'
[void](New-Item -ItemType Directory -Path $folder -Force)
$file = Join-Path $folder ('TicMouse-HID-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.txt')
@(
    "Watch: $model"
    "Reproduction start (watch time): $start"
    "Android user: $activeUser"
    $info | Where-Object { $_ -match '^\s*(versionName=|versionCode=|userId=|appId=|android.permission.BLUETOOTH_CONNECT:)' }
    '--- CONNECT app-op (package) ---'
    $appOps
    '--- CONNECT app-op (uid) ---'
    $uidOps
    '--- Foreground service ---'
    $services | Where-Object { $_ -match 'isForeground=|ServiceRecord.*HidKeepAliveService' }
    '--- Bluetooth state after reproduction ---'
    $summary
    '--- Recent matching events (may include earlier activity) ---'
    $events
    "Native already registered: $($busyRegister.Count)"
    "Native deregistration busy: $($busyUnregister.Count)"
    "Matched log lines: $($events.Count)"
) | ForEach-Object { Protect-WatchLine "$_" } | Set-Content -LiteralPath $file -Encoding UTF8
Write-Host "保存先  $file"
Write-Host "該当ログ  $($events.Count) 行"
if ($busyRegister.Count -and $busyUnregister.Count) {
    Write-Host '時計のBluetooth内部に登録済み・解除処理中の記録があります。今回の発生時刻と照合してください。'
}
if (!$events.Count) { Write-Host 'OSやアプリによっては接続状態のログが残りません。' }
