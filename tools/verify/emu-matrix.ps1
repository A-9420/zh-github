# 云设备验机（自建 AVD，不占真机）
# 起设备（没起就起）→ 卸装清数据 → 壳层冷启 → 深链逐路由落地 → 12 次深链单实例 → 内存/崩溃 → 证据
# 判绿凭据：末尾 RESULT 行 + 退出码 0

param(
  [Parameter(Mandatory = $true)][string]$Apk,
  [string]$Out = "$env:TEMP\macang-emu-evidence",
  [string]$Avd = 'abpro',
  [int]$Port = 5554,
  [switch]$SkipInstall
)

$ErrorActionPreference = 'Continue'
$sdk = if ($env:ANDROID_SDK) { $env:ANDROID_SDK } else { 'D:\KotlinDev\android-sdk' }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$emu = Join-Path $sdk 'emulator\emulator.exe'
$S = "emulator-$Port"

if (-not (Test-Path -LiteralPath $adb)) { Write-Host "缺 adb：$adb"; exit 1 }
if (-not (Test-Path -LiteralPath $Apk)) { Write-Host "缺 APK：$Apk"; exit 1 }

# v6.12.29 定责结论：包会在中途「消失」的真凶是**同一台设备上跑了两份本脚本**——
# 一份在装、另一份正处在它的第一步 uninstall，互删。加单实例锁，第二份直接拒绝。
$lockFile = Join-Path $env:TEMP "macang-emu-$Port.lock"
if (Test-Path -LiteralPath $lockFile) {
  $oldPid = (Get-Content -LiteralPath $lockFile -ErrorAction SilentlyContinue | Select-Object -First 1)
  if ($oldPid -and (Get-Process -Id $oldPid -ErrorAction SilentlyContinue)) {
    Write-Host "已有验机进程在跑（pid $oldPid），本机同设备只允许一份；退出。"
    exit 3
  }
}
$PID | Set-Content -LiteralPath $lockFile -Encoding utf8
New-Item -ItemType Directory -Force -Path $Out | Out-Null
$log = Join-Path $Out 'run.log'
if (Test-Path -LiteralPath $log) { Remove-Item -LiteralPath $log -Force }
function L($m) { $m | Tee-Object -FilePath $log -Append }

# 关键：同一 ActivityRecord 会在 dumpsys 里出现 8 次，必须按记录 id 去重
function Records($txt) {
  $h = @{}
  foreach ($m in [regex]::Matches($txt, 'ActivityRecord\{([0-9a-f]+) u0 com\.macang\.app/\.([A-Za-z]+)')) {
    $h[$m.Groups[1].Value] = $m.Groups[2].Value
  }
  return $h
}
function Calm() {
  foreach ($k in @('com.vmb.auto','com.vmb.liuying','com.vmb.lanzou')) { & $adb -s $S shell am force-stop $k 2>$null | Out-Null }
}
# v6.12.28 实跑撞到：设备上这台机的包会被置成 DISABLED（`pm list packages -d` 能看到），
# 之后任何 `am start` 都报 unable to resolve / Activity class does not exist，看着像路由挂了。
# 每次起包前自愈一次：被禁用就 pm enable，起不来就带显式组件再试一次。
function Ensure() {
  $dis = ((& $adb -s $S shell "pm list packages -d") -join "`n")
  if ($dis -match 'com\.macang\.app') {
    & $adb -s $S shell pm enable com.macang.app | Out-Null
    L "自愈：包被置为 DISABLED，已 pm enable"
    Start-Sleep -Milliseconds 800
  }
}
function StartApp([string]$uri) {
  Ensure
  $out = ((& $adb -s $S shell "am start -f 0x20 -a android.intent.action.VIEW -d $uri -p com.macang.app") -join ' ')
  if ($out -match 'unable to resolve|does not exist') {
    L ("起包失败，带显式组件重试：" + $out.Trim())
    Ensure
    & $adb -s $S shell "am start -f 0x20 -n com.macang.app/.NativeActivity -a android.intent.action.VIEW -d $uri" | Out-Null
  }
}
function FocusOf() {
  $w = ((& $adb -s $S shell dumpsys window) -join "`n") -split "`n"
  return ($w | Select-String 'mCurrentFocus' | Select-Object -First 1).ToString().Trim()
}
# v6.12.29 实跑撞到：切页瞬间 mCurrentFocus 会短暂为 null（截到空值就误判成落桌面）。
# 判焦点一律走重试版，最多等 3 秒。
function FocusRetry([int]$tries = 6) {
  for ($n = 0; $n -lt $tries; $n++) {
    $f = FocusOf
    if ($f -and $f -match 'com\.macang\.app') { return $f }
    Start-Sleep -Milliseconds 500
  }
  return (FocusOf)
}
# 焦点到了不代表首帧绘出：判断截图是不是纯黑/无内容（自绘界面首帧偶尔要等 1~8 秒）
function Painted([string]$path) {
  try {
    Add-Type -AssemblyName System.Drawing -ErrorAction SilentlyContinue
    $bmp = [System.Drawing.Bitmap]::FromFile($path)
    $sum = 0; $n = 0; $mx = 0; $mn = 255
    for ($y = 150; $y -lt ($bmp.Height - 150); $y += 60) {
      for ($x = 0; $x -lt $bmp.Width; $x += 60) {
        $c = $bmp.GetPixel($x, $y); $v = [int](($c.R + $c.G + $c.B) / 3)
        $sum += $v; $n++; if ($v -gt $mx) { $mx = $v }; if ($v -lt $mn) { $mn = $v }
      }
    }
    $bmp.Dispose()
    $avg = $sum / [Math]::Max(1, $n)
    return ($avg -gt 25 -and ($mx - $mn) -gt 30)
  } catch { return $true }
}

# ---- 1 设备：没起就自己起 ----
if (-not (((& $adb devices) -join "`n") -match [regex]::Escape($S))) {
  L "起设备 $Avd（$S）…"
  Start-Process -FilePath $emu -ArgumentList @('-avd', $Avd, '-port', $Port, '-no-window', '-no-audio', '-no-boot-anim', '-gpu', 'swiftshader_indirect') -WindowStyle Hidden
  $deadline = (Get-Date).AddMinutes(6)
  do {
    Start-Sleep -Seconds 5
    $boot = ((& $adb -s $S shell getprop sys.boot_completed 2>$null) -join '').Trim()
  } while ($boot -ne '1' -and (Get-Date) -lt $deadline)
  if ($boot -ne '1') { L "设备 6 分钟内未开机完成"; L "RESULT device=NG"; exit 1 }
}
$rel = ((& $adb -s $S shell getprop ro.build.version.release) -join '').Trim()
$abi = ((& $adb -s $S shell getprop ro.product.cpu.abi) -join '').Trim()
$wm = ((& $adb -s $S shell wm size) -join '').Trim()
$dn = ((& $adb -s $S shell wm density) -join '').Trim()
L ("设备就绪：Android $rel / $abi / $wm / $dn")
"Android $rel`nABI $abi`n$wm`n$dn" | Set-Content -LiteralPath (Join-Path $Out 'device.txt') -Encoding utf8

# ---- 2 装包（硬规则：先卸清数据再装）----
if (-not $SkipInstall) {
  & $adb -s $S shell am force-stop com.macang.app | Out-Null
  & $adb -s $S uninstall com.macang.app 2>&1 | ForEach-Object { L ("uninstall: " + $_) }
  & $adb -s $S install -r -g $Apk 2>&1 | ForEach-Object { L ("install: " + $_) }
  & $adb -s $S shell dumpsys package com.macang.app | Select-String 'versionName|versionCode' | ForEach-Object { L ("ver " + $_.Line.Trim()) }
}

# ---- 3 壳层冷启 ----
Calm
& $adb -s $S logcat -c
$t = (Measure-Command { & $adb -s $S shell am start -W -n com.macang.app/.MainActivity | Out-Null }).TotalMilliseconds
Start-Sleep -Seconds 4
$shot0 = Join-Path $Out '01-launch.png'
for ($w = 0; $w -lt 10; $w++) {
  & $adb -s $S exec-out screencap -p > $shot0
  if (Painted $shot0) { break }
  Start-Sleep -Seconds 1
}
$focusMain = FocusOf
$launchOK = if ($focusMain -match 'com\.macang\.app') { 'OK' } else { 'NG' }
L ("壳层冷启 用时(ms)=" + [int]$t + "  " + $focusMain)

# ---- 4 深链逐路由落地（每路由 force-stop 后首启，必须落原生页）----
$routes = [ordered]@{
  'repo'     = 'macang://ghx/repo/A-9420/zh-github'
  'mine'     = 'macang://mine'
  'settings' = 'macang://settings'
  'trending' = 'macang://trending'
  'crash'    = 'macang://crash'      # v6.12.28 新增：崩馈日志详情页深链
  # v6.12.29：别名收口成 HEADS 表后，多补三条「重构容易误伤」的单段路由
  'stars'         = 'macang://stars'
  'notifications' = 'macang://notifications'
  'sshkeys'       = 'macang://ssh-keys'
}
$landing = @{}
$i = 0
foreach ($k in $routes.Keys) {
  $i++
  & $adb -s $S shell am force-stop com.macang.app | Out-Null
  Calm
  Start-Sleep -Seconds 2
  StartApp $routes[$k]
  # v6.12.29 实跑：冷启个别路由会卡在开屏图超过 6 秒（截图截到 splash、焦点 null 被误判），
  # 改成「等焦点落到 NativeActivity，最多 20 秒」再截图取判据。
  $deadline = (Get-Date).AddSeconds(20)
  do {
    Start-Sleep -Milliseconds 800
    $fw = FocusOf
  } while (($fw -notmatch 'com\.macang\.app') -and ((Get-Date) -lt $deadline))
  Start-Sleep -Milliseconds 1200
  # 焦点到了不代表首帧已绘出：再等画面不是纯黑（最多 10 秒），否则证据是黑图
  $shot = Join-Path $Out ("3{0}-route-{1}.png" -f $i, $k)
  for ($w = 0; $w -lt 10; $w++) {
    & $adb -s $S exec-out screencap -p > $shot
    if (Painted $shot) { break }
    Start-Sleep -Seconds 1
  }
  $act = ((& $adb -s $S shell dumpsys activity activities) -join "`n")
  $recs = Records $act
  $fo = FocusRetry
  $rk = @($recs.Values)
  # v6.12.29 实跑：个别路由窗口焦点会短暂停在 mCurrentFocus=null（活动记录已是唯一 NativeActivity），
  # 此时按「恰好 1 条 NativeActivity 记录」判落地，并标注「空焦点」，不算误判。
  $landing[$k] = if ($fo -match 'NativeActivity') { 'native' }
                  elseif ($fo -match 'mCurrentFocus=null' -and $rk.Count -eq 1 -and $rk[0] -eq 'NativeActivity') { 'native' }
                  else { 'shell' }
  $foTxt = if ($fo -match 'mCurrentFocus=null' -and $landing[$k] -eq 'native') { '(空焦点)' } else { ($fo -replace '.*com\.macang\.app/', '') }
  L ("路由 $k -> 焦点 " + $foTxt + "  落地=" + $landing[$k] + "  记录数=" + $recs.Count)
}
$routeOK = if (@($landing.Values | Where-Object { $_ -ne 'native' }).Count -eq 0) { 'OK' } else { 'NG' }

# ---- 4b 返回键逐级退页（v6.12.28 首次取到直接证据）----
# 自绘界面里 uiautomator 只有容器节点，退回是否逐级只能看「焦点还落在哪个 Activity + 截图」。
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Calm
Start-Sleep -Seconds 2
StartApp 'macang://ghx/repo/A-9420/zh-github/releases'
Start-Sleep -Seconds 6
& $adb -s $S exec-out screencap -p > (Join-Path $Out '40-back-0-start.png')
$backLog = @()
for ($b = 1; $b -le 3; $b++) {
  & $adb -s $S shell input keyevent 4 | Out-Null
  Start-Sleep -Milliseconds 1500
  & $adb -s $S exec-out screencap -p > (Join-Path $Out ("4{0}-back-{1}.png" -f $b, $b))
  $fo2 = FocusOf
  $alive = ((& $adb -s $S shell pidof com.macang.app) -join '').Trim()
  $backLog += ("back{0} -> 焦点 {1}  pid {2}" -f $b, ($fo2 -replace '.*com\.macang\.app/',''), $alive)
  L $backLog[$backLog.Count - 1]
}
$backLog | Set-Content -LiteralPath (Join-Path $Out 'back-chain.txt') -Encoding utf8
# 判据：三次返回后进程仍在、焦点仍在本包（不闪退、不掉桌面）
$afterBack = FocusOf
$backOK = if ($backLog[-1] -match 'NativeActivity|MainActivity') { 'OK' } else { 'NG' }

# ---- 4c 页面取证（自绘界面 uiautomator 只能拿到容器节点，判据一律以截图 + 焦点 Activity 为准；
#      dump 只作为「有没有文字节点」的附加信息记录，不做阻断判据）----
function DumpXml($name) {
  & $adb -s $S shell uiautomator dump /data/local/tmp/d.xml 2>&1 | Out-Null
  $x = ((& $adb -s $S shell "cat /data/local/tmp/d.xml") -join "`n")
  $x | Set-Content -LiteralPath (Join-Path $Out $name) -Encoding utf8
  return $x
}
# 登录页（清装后还没令牌）：要看到「粘贴」「显示明文」「登录」三个文案 + 令牌框掩码
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Calm
Ensure
Start-Sleep -Seconds 2
& $adb -s $S shell am start -f 0x20 -n com.macang.app/.NativeActivity | Out-Null
Start-Sleep -Seconds 5
& $adb -s $S exec-out screencap -p > (Join-Path $Out '50-login.png')
$loginXml = DumpXml '51-login.xml'
$loginKeys = @()
foreach ($k in @('粘贴', '显示明文', '登录')) { if ($loginXml -match [regex]::Escape($k)) { $loginKeys += $k } }
$loginFocus = FocusOf
L ("登录页：焦点 " + ($loginFocus -replace '.*com\.macang\.app/','') + "  dump 文本命中 " + ($loginKeys -join '/'))
$loginOK = if ($loginFocus -match 'NativeActivity') { 'OK' } else { 'NG' }

# 崩溃日志页（macang://crash）：焦点必须落原生 + 截图留证（页面标题由人眼复核）
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Calm
Start-Sleep -Seconds 2
StartApp 'macang://crash'
Start-Sleep -Seconds 5
& $adb -s $S exec-out screencap -p > (Join-Path $Out '60-crashpage.png')
$crashXml = DumpXml '61-crashpage.xml'
$crashFocus = FocusOf
$crashHit = if ($crashFocus -match 'NativeActivity') { 'OK' } else { 'NG' }
L ("crash 页：焦点 " + ($crashFocus -replace '.*com\.macang\.app/','') + "  → " + $crashHit)

# ---- 5 12 次深链单实例（D7）----
$mix = @('macang://ghx/repo/A-9420/zh-github', 'macang://mine', 'macang://settings')
$f = New-Object System.Collections.Generic.List[string]
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Calm
Ensure
Start-Sleep -Seconds 2
StartApp $mix[0]
Start-Sleep -Seconds 6
for ($n = 0; $n -lt 12; $n++) {
  Calm
  StartApp ($mix[$n % $mix.Count])
  Start-Sleep -Milliseconds 600
  $f.Add(("dl{0} {1} -> {2}" -f $n, $mix[$n % $mix.Count], (FocusOf -replace '.*com\.macang\.app/','')))
  L ($f[$f.Count - 1])
}
Start-Sleep -Seconds 3
$act2 = ((& $adb -s $S shell dumpsys activity activities) -join "`n")
$act2 | Set-Content -LiteralPath (Join-Path $Out 'act-matrix.txt') -Encoding utf8
$f | Set-Content -LiteralPath (Join-Path $Out 'focus.txt') -Encoding utf8
$r2 = Records $act2
$nat = @($r2.Values | Where-Object { $_ -eq 'NativeActivity' }).Count
$mai = @($r2.Values | Where-Object { $_ -eq 'MainActivity' }).Count
$appPid = ((& $adb -s $S shell pidof com.macang.app) -join '').Trim()
L ("矩阵后：NativeActivity 实例=" + $nat + "  MainActivity 实例=" + $mai + "  pid=" + $appPid)
& $adb -s $S exec-out screencap -p > (Join-Path $Out '11-after-matrix.png')
& $adb -s $S shell dumpsys meminfo com.macang.app | Select-String 'Native Heap:|Dalvik Heap:' | ForEach-Object { L ("mem " + $_.Line.Trim()) }

# ---- 6 崩溃 ----
$fatal = (& $adb -s $S logcat -d) | Select-String 'FATAL EXCEPTION|VerifyError|ClassNotFound|NoSuchMethod'
$fatal | ForEach-Object { L ("fatal " + $_.Line) }
$crash = if ($fatal) { @($fatal).Count } else { 0 }

# ---- 7 判定 ----
# 单实例判据必须同时满足「恰好 1 个 NativeActivity + 0 个 MainActivity + 进程活着」，
# 否则包被禁用导致什么都不在时会被误判成 OK（v6.12.28 首跑就踩到）
$singleOK = if ($nat -eq 1 -and $mai -eq 0 -and $appPid) { 'OK' } else { 'NG' }
$sum = "RESULT launch=$launchOK route=$routeOK single=$singleOK crash=$crash back=$backOK crashpage=$crashHit login=$loginOK"
$sum | Set-Content -LiteralPath (Join-Path $Out 'summary.txt') -Encoding utf8
"route repo=$($landing['repo']) mine=$($landing['mine']) settings=$($landing['settings']) trending=$($landing['trending']) crash=$($landing['crash']) stars=$($landing['stars']) notif=$($landing['notifications']) keys=$($landing['sshkeys'])" |
  Add-Content -LiteralPath (Join-Path $Out 'summary.txt') -Encoding utf8
L $sum
L "设备保持运行；关闭：adb -s $S emu kill"
Remove-Item -LiteralPath $lockFile -Force -ErrorAction SilentlyContinue
if ($launchOK -eq 'OK' -and $routeOK -eq 'OK' -and $singleOK -eq 'OK' -and $crash -eq 0 -and $backOK -eq 'OK' -and $crashHit -eq 'OK' -and $loginOK -eq 'OK') { exit 0 } else { exit 2 }
