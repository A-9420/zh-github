param([int]$Port = 0, [string]$Out = "$env:TEMP\macang-verify\alias-tail", [string]$Apk = "$env:TEMP\macang-verify\macang-v6.12.30-native.apk")
# v6.12.30 收尾段：宿主上其它会话会不定时清掉我的 pwsh/模拟器，长脚本一次跑不到尾，
# 所以把「别名回归表 → 12 次深链单实例 → 内存/崩溃统计」单独成一小段，随时可重跑。
$ErrorActionPreference = 'Continue'
$sdk = 'D:\KotlinDev\android-sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if ($Port -eq 0) {
  $m = [regex]::Match(((& $adb devices) -join "`n"), 'emulator-(\d+)\s+device')
  if (-not $m.Success) { '无在线模拟器'; exit 2 }
  $Port = [int]$m.Groups[1].Value
}
$S = "emulator-$Port"
New-Item -ItemType Directory -Force -Path $Out | Out-Null
$log = Join-Path $Out 'tail.log'
if (Test-Path -LiteralPath $log) { Remove-Item -LiteralPath $log -Force }
function L($m) { $m | Tee-Object -FilePath $log -Append }
function Records($txt) {
  $h = @{}
  foreach ($mm in [regex]::Matches($txt, 'ActivityRecord\{([0-9a-f]+) u0 com\.macang\.app/\.([A-Za-z]+)')) { $h[$mm.Groups[1].Value] = $mm.Groups[2].Value }
  return $h
}
function FocusOf() { ((((& $adb -s $S shell dumpsys window) -join "`n") -split "`n") | Select-String 'mCurrentFocus' | Select-Object -First 1).ToString().Trim() }
function Ensure() {
  $dis = ((& $adb -s $S shell "pm list packages -d") -join "`n")
  if ($dis -match 'com\.macang\.app') { & $adb -s $S shell pm enable com.macang.app | Out-Null; L "自愈：DISABLED→pm enable"; Start-Sleep -Milliseconds 800 }
}
function StartApp([string]$uri) {
  Ensure
  $o = ((& $adb -s $S shell "am start -f 0x20 -a android.intent.action.VIEW -d $uri -p com.macang.app") -join ' ')
  if ($o -match 'unable to resolve|does not exist') {
    L ("起包失败，显式组件重试：" + $o.Trim())
    & $adb -s $S shell "am start -f 0x20 -n com.macang.app/.NativeActivity -a android.intent.action.VIEW -d $uri" | Out-Null
  }
}
L ("设备 " + $S + "  输出 " + $Out)
if (-not ((& $adb -s $S shell "pm path com.macang.app") -join '')) {
  L "包不在设备上，先装"
  & $adb -s $S install -r -g $Apk 2>&1 | ForEach-Object { L ("install: " + $_) }
}
L ("ver " + (((& $adb -s $S shell dumpsys package com.macang.app) | Select-String 'versionName|versionCode') -join ' '))

# ---- 别名回归（判据：焦点落 NativeActivity，或 ActivityRecord 里存在 NativeActivity）----
$routesFile = Join-Path $PSScriptRoot 'routes.json'
$rj = Get-Content -LiteralPath $routesFile -Raw -Encoding utf8 | ConvertFrom-Json
$aliasNG = @()
L ("别名回归：共 " + $rj.routes.Count + " 条（routes.json " + $rj.version + "）")
foreach ($rt in $rj.routes) {
  if ($rt.alias -like 'debug*') { continue }
  & $adb -s $S shell am force-stop com.macang.app | Out-Null
  Start-Sleep -Milliseconds 300
  StartApp $rt.uri
  $dl = (Get-Date).AddSeconds(10)
  $landed = $false; $f = ''
  do {
    Start-Sleep -Milliseconds 600
    $f = FocusOf
    if ($f -match 'NativeActivity') { $landed = $true; break }
    $rr = Records ((& $adb -s $S shell dumpsys activity activities) -join "`n")
    if (@($rr.Values | Where-Object { $_ -eq 'NativeActivity' }).Count -ge 1) { $landed = $true; break }
  } while ((Get-Date) -lt $dl)
  if (-not $landed) { $aliasNG += ($rt.alias + '→' + ($f -replace '.*u0 ','')) }
}
$aliasOK = if ($aliasNG.Count -eq 0) { 'OK' } else { 'NG' }
L ("别名回归结果：" + $aliasOK + "  漏测/回落：" + ($aliasNG -join ' ; '))

# ---- 12 次深链单实例（D7）：判据是 12 次都落在同一个窗口 + 没有 MainActivity 记录 ----
$mix = @('macang://ghx/repo/A-9420/zh-github', 'macang://mine', 'macang://settings')
$fl = New-Object System.Collections.Generic.List[string]
$win = New-Object System.Collections.Generic.List[string]
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Ensure
StartApp $mix[0]
Start-Sleep -Seconds 5
for ($n = 0; $n -lt 12; $n++) {
  StartApp ($mix[$n % $mix.Count])
  Start-Sleep -Milliseconds 700
  $fo = FocusOf
  $mm = [regex]::Match($fo, 'Window\{([0-9a-f]+)')
  if ($mm.Success) { $win.Add($mm.Groups[1].Value) }
  $fl.Add(("dl{0} {1} -> {2}" -f $n, $mix[$n % $mix.Count], ($fo -replace '.*com\.macang\.app/', '')))
}
$fl | ForEach-Object { L $_ }
$fl | Set-Content -LiteralPath (Join-Path $Out 'focus-tail.txt') -Encoding utf8
Start-Sleep -Seconds 2
$act2 = ((& $adb -s $S shell dumpsys activity activities) -join "`n")
$act2 | Set-Content -LiteralPath (Join-Path $Out 'act-tail.txt') -Encoding utf8
$r2 = Records $act2
$nat = @($r2.Values | Where-Object { $_ -eq 'NativeActivity' }).Count
$mai = @($r2.Values | Where-Object { $_ -eq 'MainActivity' }).Count
$uniqWin = @($win | Sort-Object -Unique).Count
$singleOK = if ($uniqWin -eq 1 -and $win.Count -eq 12 -and $mai -eq 0 -and $nat -ge 1) { 'OK' } else { 'NG' }
L ("矩阵后：窗口数=" + $uniqWin + "/" + $win.Count + "  NativeActivity 记录=" + $nat + "  MainActivity 记录=" + $mai)

# ---- 内存 / 崩溃 ----
$mem = ((& $adb -s $S shell dumpsys meminfo com.macang.app) | Select-String 'Native Heap' | Select-Object -First 1)
$fat = ((& $adb -s $S shell logcat -d -v brief) | Select-String 'FATAL EXCEPTION').Count
L ("mem " + ($mem -replace '\s+', ' '))
L ("fatal " + $fat)
$line = "RESULT_TAIL alias=$aliasOK single=$singleOK fatal=$fat"
$line | Tee-Object -FilePath (Join-Path $Out 'summary-tail.txt')
"RESULT_TAIL=" + $line
if ($aliasOK -eq 'OK' -and $singleOK -eq 'OK') { exit 0 }
exit 2
