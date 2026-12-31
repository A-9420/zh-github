# 云设备验机（自建 AVD，不占真机）· v6.12.30
# 起设备（没起就起）→ 设备级互斥锁 → 卸装清数据（全程盯包是否还在）→ 壳层冷启 → 深链逐路由落地
# → 调试区自助（解锁 / 粘贴自证 / 造崩复验）→ routes.json 全别名回归 → 12 次深链单实例 → 内存/崩溃 → 证据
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

# v6.12.30：这台宿主上还有别的会话在起/关自己的 AVD（emu34 / lyver），我这台 abpro 会被连带清掉。
# 传 -Port 0 表示「谁在线就用谁」：从 adb 里挑第一台在线模拟器，避免死磕某个固定端口。
if ($Port -eq 0) {
  $m = [regex]::Match(((& $adb devices) -join "`n"), 'emulator-(\d+)\s+device')
  if ($m.Success) { $Port = [int]$m.Groups[1].Value; $S = "emulator-$Port"; Write-Host ("自动选中在线设备 " + $S) }
}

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
# v6.12.30：本地锁只能挡同一台电脑；同一台 AVD 可能被两台机器（两台电脑 / 云主机）同时跑，
# 所以再挂一把设备级锁：锁文件在设备 `/data/local/tmp/`，内容是「时间戳 + 主机名」，
# 30 分钟内有效（脚本正常结束会删掉，异常退出靠过期自愈，不靠人肉清理）。
$devLock = '/data/local/tmp/macang-verify.lock'
$hostTag = ($env:COMPUTERNAME + '/' + $PID)
$dl = ((& $adb -s $S shell "cat $devLock 2>/dev/null") -join '').Trim()
if ($dl) {
  $parts = $dl -split '\s+'
  $okAge = $true
  if ($parts.Count -ge 1) {
    try { $epoch = [int64]$parts[0]; $age = ([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() - $epoch); $okAge = $age -gt 1800 } catch { $okAge = $true }
  }
  if (-not $okAge) {
    Write-Host ("设备上已有验机锁（" + $dl + "），30 分钟内视为占用中；退出。要强跑先 adb shell rm " + $devLock)
    Remove-Item -LiteralPath $lockFile -Force -ErrorAction SilentlyContinue
    exit 3
  }
  & $adb -s $S shell "rm -f $devLock" | Out-Null
}
$epochNow = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
& $adb -s $S shell "echo '$epochNow $hostTag' > $devLock" | Out-Null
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
# v6.12.30：掉包（包从设备上消失）是这台 AVD 上踩过的最坑现象（技术债 T30），
# 关键步骤前后各查一次 pm path，掉了就把「掉包点 + 当时前台包 + 同期 logcat」一次打全。
function PathOf() { return (((& $adb -s $S shell "pm path com.macang.app") -join '')).Trim() }
function WatchPkg([string]$tag) {
  $p = PathOf
  if ([string]::IsNullOrWhiteSpace($p)) {
    $fo = FocusOf
    $lg = ((& $adb -s $S logcat -d -v brief) | Select-String 'deletePackageX|Removing package|am_kill.*macang' | Select-Object -Last 6) -join ' | '
    L ("掉包@$tag  前台=" + ($fo -replace '.*u0 ', '') + "  日志=" + $lg)
    return $false
  }
  return $true
}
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

# v6.12.30：冷启后 systemui 偶发 ANR，ANR 弹窗抢焦点会把整轮判成 shell；设备刚起时 adb 还会「短暂可见但服务没起」，
# 此时 install/am 会报 device not found 或 Can't find service。先等 shell + activity 服务真就绪、再治弹窗，然后才开跑。
$ready = $false
for ($n = 0; $n -lt 40; $n++) {
  $ok = ((& $adb -s $S shell "echo ok" 2>$null) -join '').Trim()
  $svc = ((& $adb -s $S shell "service check activity" 2>$null) -join '').Trim()
  if ($ok -eq 'ok' -and $svc -match 'found') { $ready = $true; break }
  Start-Sleep -Seconds 3
}
if (-not $ready) { L "设备服务未就绪（adb 可见但 activity 服务缺失）；请重跑"; exit 2 }
L "设备服务就绪"
& $adb -s $S shell "settings put global hide_error_dialogs 1" | Out-Null
$fo0 = FocusOf
if ($fo0 -match 'Not Responding|Application Error') {
  & $adb -s $S shell "am force-stop com.android.systemui" | Out-Null
  Start-Sleep -Seconds 6
}
& $adb -s $S shell "am start -a android.intent.action.MAIN -c android.intent.category.HOME" | Out-Null
Start-Sleep -Seconds 3
L ("环境：hide_error_dialogs=" + (((& $adb -s $S shell "settings get global hide_error_dialogs") -join '').Trim()) + "  焦点=" + ((FocusOf) -replace '.*u0 ', ''))
L ("环境体检：" + $(if ((FocusOf) -match 'Not Responding') { 'NG' } else { 'OK' }))

# ---- 2 装包（硬规则：先卸清数据再装）----
if (-not $SkipInstall) {
  & $adb -s $S shell am force-stop com.macang.app | Out-Null
  & $adb -s $S uninstall com.macang.app 2>&1 | ForEach-Object { L ("uninstall: " + $_) }
  & $adb -s $S install -r -g $Apk 2>&1 | ForEach-Object { L ("install: " + $_) }
  & $adb -s $S shell dumpsys package com.macang.app | Select-String 'versionName|versionCode' | ForEach-Object { L ("ver " + $_.Line.Trim()) }
  if (-not (WatchPkg '装包后')) { L "RESULT install=NG"; exit 2 }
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
$dropAt = ''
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
  if (-not (WatchPkg "路由 $k 之后")) { $dropAt = $k; break }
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
Start-Sleep -Seconds 4
$sb = Join-Path $Out '40-back-0-start.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $sb; if (Painted $sb) { break }; Start-Sleep -Seconds 1 }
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
$s50 = Join-Path $Out '50-login.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $s50; if (Painted $s50) { break }; Start-Sleep -Seconds 1 }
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
$s60 = Join-Path $Out '60-crashpage.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $s60; if (Painted $s60) { break }; Start-Sleep -Seconds 1 }
$crashXml = DumpXml '61-crashpage.xml'
$crashFocus = FocusOf
$crashHit = if ($crashFocus -match 'NativeActivity') { 'OK' } else { 'NG' }
L ("crash 页：焦点 " + ($crashFocus -replace '.*com\.macang\.app/','') + "  → " + $crashHit)


# ---- 4d 调试区自助（v6.12.30 新增，补 T22/T19 那类「只能人肉点」的坑）----
# 顺序：深链解锁调试区 → 深链触发「填入测试令牌」（App 自写剪贴板 → 读回 → 清洗空白 → 回填，
# 结果写 logcat 一行 paste-check=OK/NG）→ 深链造崩 → 等 App 自己退出 → 深链 macang://crash 读崩溃页。
& $adb -s $S shell am force-stop com.macang.app | Out-Null
Calm
Start-Sleep -Seconds 2
StartApp 'macang://debug/unlock'
Start-Sleep -Seconds 3
$s45 = Join-Path $Out '45-debug-unlock.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $s45; if (Painted $s45) { break }; Start-Sleep -Seconds 1 }
$unlockFocus = FocusOf
L ("调试区解锁：焦点 " + ($unlockFocus -replace '.*com\.macang\.app/',''))

& $adb -s $S logcat -c
StartApp 'macang://debug/paste'
Start-Sleep -Seconds 5
$s46 = Join-Path $Out '46-debug-paste.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $s46; if (Painted $s46) { break }; Start-Sleep -Seconds 1 }
$pasteLine = ((& $adb -s $S logcat -d -s MACANG-DBG) | Select-String 'paste-check' | Select-Object -Last 1)
$pasteOK = if ($pasteLine -match 'paste-check=OK') { 'OK' } else { 'NG' }
L ("剪贴板链路自证：" + ($pasteLine -replace '.*MACANG-DBG\s*:\s*','').Trim() + "  → " + $pasteOK)

# 造崩：3 秒后崩，等它自己掉（pidof 为空 + 焦点不再是本包）
StartApp 'macang://debug/crash'
$crashWait = (Get-Date).AddSeconds(25)
do {
  Start-Sleep -Seconds 2
  $alive = ((& $adb -s $S shell pidof com.macang.app) -join '').Trim()
} while ($alive -and (Get-Date) -lt $crashWait)
$crashLogSize = ((& $adb -s $S shell "run-as com.macang.app ls -l /data/data/com.macang.app/files/crash.log 2>/dev/null") -join '').Trim()
$aliveTxt = '仍活着（NG）'
if (-not $alive) { $aliveTxt = '已退出' }
$crashSizeTxt = '取不到（非 debuggable 属正常）'
if ($crashLogSize) { $crashSizeTxt = $crashLogSize }
L ("造崩：进程 " + $aliveTxt + "  crash.log=" + $crashSizeTxt)

# 复验：深链进崩溃日志页（本版新入口，和 v6.12.28 的 macang://crash 是同一条）
StartApp 'macang://crash'
Start-Sleep -Seconds 4
$s47 = Join-Path $Out '47-crashpage-after-crash.png'
for ($w = 0; $w -lt 10; $w++) { & $adb -s $S exec-out screencap -p > $s47; if (Painted $s47) { break }; Start-Sleep -Seconds 1 }
$afterFocus = FocusOf
$crashAfter = if ($afterFocus -match 'NativeActivity') { 'OK' } else { 'NG' }
L ("造崩后崩溃日志页：焦点 " + ($afterFocus -replace '.*com\.macang\.app/','') + "  → " + $crashAfter)

# ---- 4e 路由别名表全量回归（v6.12.30：别名表改动漏测会静默退化成网页壳）----
$routesFile = Join-Path $PSScriptRoot 'routes.json'
$aliasNG = @()
if (Test-Path -LiteralPath $routesFile) {
  $rj = Get-Content -LiteralPath $routesFile -Raw -Encoding utf8 | ConvertFrom-Json
  L ("别名回归：共 " + $rj.routes.Count + " 条（routes.json " + $rj.version + "）")
  # 整轮预算有限：清场只在开跑前做一次，单条最多等 10 秒，避免 27 条把整轮拖到被系统掐断
  Calm
  foreach ($rt in $rj.routes) {
    if ($rt.alias -like 'debug*') { continue }   # 调试入口在 4d 单独验（会改状态/造崩）
    & $adb -s $S shell am force-stop com.macang.app | Out-Null
    Start-Sleep -Milliseconds 300
    StartApp $rt.uri
    $dl = (Get-Date).AddSeconds(10)
    $landed = $false
    do {
      Start-Sleep -Milliseconds 500
      $f = FocusOf
      if ($f -match 'NativeActivity') { $landed = $true; break }
      # 切页瞬间 mCurrentFocus 会短暂为 null（stars/gists 这类冷启慢的页面尤甚）：
      # 焦点空不代表没落地，再到 ActivityRecord 里核一次「只有 NativeActivity、没有 MainActivity」
      if (-not $f -or $f -match 'null') {
        $ar = ((& $adb -s $S shell dumpsys activity activities) -join "`n")
        $rr = Records $ar
        $n1 = @($rr.Values | Where-Object { $_ -eq 'NativeActivity' }).Count
        $n0 = @($rr.Values | Where-Object { $_ -eq 'MainActivity' }).Count
        if ($n1 -ge 1 -and $n0 -eq 0) { $landed = $true; break }
      }
    } while ((Get-Date) -lt $dl)
    if (-not $landed) { $aliasNG += ($rt.alias + '→' + ($f -replace '.*u0 ','')) }
  }
  $aliasOK = if ($aliasNG.Count -eq 0) { 'OK' } else { 'NG' }
  L ("别名回归结果：" + $aliasOK + "  漏测/回落：" + ($aliasNG -join ' ; '))
} else {
  $aliasOK = 'NG'
  L "缺 tools/verify/routes.json，别名回归未跑"
}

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
$sum = "RESULT launch=$launchOK route=$routeOK single=$singleOK crash=$crash back=$backOK crashpage=$crashHit login=$loginOK paste=$pasteOK alias=$aliasOK"
$sum | Set-Content -LiteralPath (Join-Path $Out 'summary.txt') -Encoding utf8
"route repo=$($landing['repo']) mine=$($landing['mine']) settings=$($landing['settings']) trending=$($landing['trending']) crash=$($landing['crash']) stars=$($landing['stars']) notif=$($landing['notifications']) keys=$($landing['sshkeys'])" |
  Add-Content -LiteralPath (Join-Path $Out 'summary.txt') -Encoding utf8
L $sum
L "设备保持运行；关闭：adb -s $S emu kill"
Remove-Item -LiteralPath $lockFile -Force -ErrorAction SilentlyContinue
$allOK = ($launchOK -eq 'OK' -and $routeOK -eq 'OK' -and $singleOK -eq 'OK' -and $crash -eq 0 -and $backOK -eq 'OK'
          -and $crashHit -eq 'OK' -and $loginOK -eq 'OK' -and $pasteOK -eq 'OK' -and $aliasOK -eq 'OK'
          -and $crashAfter -eq 'OK' -and -not $alive -and -not $dropAt)
if (-not $allOK -and $dropAt) { L ("掉包发生点：路由 " + $dropAt) }
& $adb -s $S shell "rm -f $devLock" | Out-Null
if ($allOK) { exit 0 } else { exit 2 }
