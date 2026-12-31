# 码仓真机验收矩阵（Windows / adb）
#
# 用途：装包 → 冷启动计时 → 逐页截图 → 深链矩阵 → 判焦点落在哪个 Activity，
#       结论用退出码表达，便于接 CI 或串进版本交付流程。
#
# 用法：
#   pwsh -File tools\verify\matrix.ps1 -Apk <apk> -Out <dir> [-Serial <sn>] [-SkipInstall] [-WaitMs 1200]
#
# 退出码：0 全部落原生；2 有路由落到 H5 或失败；1 前置条件不满足

param(
  [Parameter(Mandatory=$true)][string]$Apk,
  [Parameter(Mandatory=$true)][string]$Out,
  [string]$Serial = '',
  [switch]$SkipInstall,
  [int]$WaitMs = 1200,
  [string]$Package = 'com.macang.app'
)

$ErrorActionPreference = 'Stop'

# ---------- 前置：SDK 与设备 ----------
$sdk = $env:ANDROID_SDK
if (-not $sdk) { $sdk = 'D:\KotlinDev\android-sdk' }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if (-not (Test-Path -LiteralPath $adb)) { Write-Host "找不到 adb：$adb（用 -env ANDROID_SDK 指定 SDK）"; exit 1 }
if (-not (Test-Path -LiteralPath $Apk) -and -not $SkipInstall) { Write-Host "找不到 APK：$Apk"; exit 1 }

$devs = (& $adb devices) | Select-String -Pattern '\sdevice$'
if (-not $devs) { Write-Host '没有在线设备，先 adb devices 确认'; exit 1 }
if (-not $Serial) {
  if ($devs.Count -gt 1) { Write-Host '有多台设备，请用 -Serial 指定'; exit 1 }
  $Serial = ($devs[0].ToString() -split '\s+')[0]
}
function A { & $adb -s $Serial @args }

New-Item -ItemType Directory -Force -Path $Out | Out-Null

# v6.12.28 并入（自建设备实测教训）：同机上的自家 App 会抢前台 —— `com.vmb.auto`（验机工具包）、
# `com.vmb.liuying`（流萤）、`com.vmb.lanzou`（蓝奏云经典版）在模拟器/真机上常驻后，
# 深链虽然拉起码仓，但 mCurrentFocus 报成它们，矩阵会把整批判 FAIL（曾把 dump 采成 PlayerActivity）。
# 每个关键动作前先统一清掉这三个包，别指望焦点自愈。
$script:Noise = @('com.vmb.auto', 'com.vmb.liuying', 'com.vmb.lanzou')
function Calm {
  foreach ($p in $script:Noise) { A shell "am force-stop $p" 2>$null | Out-Null }
}


# ---------- 装包（默认先清数据，硬规则） ----------
if (-not $SkipInstall) {
  Write-Host "== 卸载旧包清数据 → 全新安装 =="
  A uninstall $Package | Out-Null
  A install -r -g $Apk | Out-Null
  $ver = (A shell "dumpsys package $Package | grep versionName") -join ''
  Write-Host "装机版本：$($ver.Trim())"
  Calm
}

# ---------- 冷启动 ----------
Write-Host "== 冷启动 =="
A shell "am force-stop $Package" | Out-Null
$t = (A shell "am start -W -n $Package/.NativeActivity") | Select-String -Pattern 'TotalTime'
Write-Host ($t.ToString().Trim())

# ---------- 前置：别的 App 不许抢前台 ----------
# v6.12.26 首次真机跑暴露：`com.vmb.auto`（验机工具包）常驻前台时，深链虽然拉起码仓，
# 但窗口焦点仍报成它，矩阵会把 28 条全判 FAIL。先确认焦点在目标包上。
function FocusLine { ((A shell "dumpsys window | grep mCurrentFocus") -join '').Trim() }
$fl = FocusLine
if ($fl -notmatch [regex]::Escape($Package)) {
  $other = [regex]::Match($fl, 'u0\s+([\w\.]+)/').Groups[1].Value
  Write-Host "焦点不在 $Package 上：$fl"
  if ($other) {
    Write-Host "先 force-stop 抢焦点的 $other + 清干扰包，再重试一次"
    Calm
    A shell "am force-stop $other" | Out-Null
    Start-Sleep -Milliseconds 800
    A shell "am start -n $Package/.NativeActivity" | Out-Null
    Start-Sleep -Milliseconds 1200
    $fl = FocusLine
  }
  if ($fl -notmatch [regex]::Escape($Package)) { Write-Host "焦点仍不在目标包上，中止：$fl"; exit 1 }
  Write-Host "已回到目标包：$fl"
}

# ---------- 矩阵 ----------
# 一级页面 + 仓库子页 + 账号页；每条一条深链，一张图
$routes = @(
  'macang://home',
  'macang://cloud',
  'macang://trend',
  'macang://stars',
  'macang://search',
  'macang://notifications',
  'macang://gists',
  'macang://packages',
  'macang://keys',
  'macang://status',
  'macang://myissues',
  'macang://cache',
  'macang://mine',
  'macang://settings',
  'macang://user/A-9420',
  'macang://user/A-9420/events',
  'macang://ghx/repo/A-9420/lanzou-classic',
  'macang://ghx/repo/A-9420/lanzou-classic/code',
  'macang://ghx/repo/A-9420/lanzou-classic/issues',
  'macang://ghx/repo/A-9420/lanzou-classic/pulls',
  'macang://ghx/repo/A-9420/lanzou-classic/releases',
  'macang://ghx/repo/A-9420/lanzou-classic/branches',
  'macang://ghx/repo/A-9420/lanzou-classic/labels',
  'macang://ghx/repo/A-9420/lanzou-classic/actions',
  'macang://ghx/repo/A-9420/lanzou-classic/insights',
  'macang://ghx/repo/A-9420/lanzou-classic/settings',
  'macang://ghx/repo/A-9420/lanzou-classic/collaborators',
  'macang://ghx/repo/A-9420/lanzou-classic/stargazers'
)

$focusLog = @()
$native = 0; $h5 = 0; $fail = 0
$i = 0
foreach ($r in $routes) {
  $i++
  $slug = ($r -replace '^macang://', '') -replace '[^a-zA-Z0-9]+', '-'
  Calm
  # -f 0x20 = FLAG_ACTIVITY_INCLUDE_STOPPED_PACKAGES：force-stop 过的包默认被排除，
  # 隐式 VIEW 会报 unable to resolve Intent（v6.12.27 自建设备实测踩到）
  A shell "am start -f 0x20 -a android.intent.action.VIEW -d $r -p $Package" | Out-Null
  Start-Sleep -Milliseconds $WaitMs
  $f = (A shell "dumpsys window | grep mCurrentFocus") -join ''
  $shot = Join-Path $Out ('{0:D2}-{1}.png' -f $i, $slug)
  & $adb -s $Serial exec-out screencap -p > $shot
  # v6.12.26 真机跑暴露：`dumpsys window` 报的是 `com.macang.app/com.macang.app.NativeActivity`
  # 而不是 `com.macang.app/.NativeActivity`，所以按「包名 + 类名后缀」判，不认简写形式。
  if ($f -match [regex]::Escape($Package) + '[/.]([\w\.]*\.)?NativeActivity') { $state = 'Native'; $native++ }
  elseif ($f -match [regex]::Escape($Package) + '[/.]([\w\.]*\.)?MainActivity') { $state = 'H5'; $h5++ }
  else { $state = 'FAIL'; $fail++ }
  $focusLog += "$r -> $state | $($f.Trim())"
  Write-Host ("{0:D2} {1} -> {2}" -f $i, $r, $state)
}

# ---------- 未命中深链：必须单实例、无端口 toast ----------
Write-Host "== 未命中深链 =="
1..8 | ForEach-Object {
  A shell "am start -f 0x20 -a android.intent.action.VIEW -d macang://nosuch/page$_ -p $Package" | Out-Null
  Start-Sleep -Milliseconds 500
}
$shells = (A shell "dumpsys window windows | grep 'Window #' | grep -c $Package") -join ''
Write-Host "包内窗口数：$($shells.Trim())（期望 <= 3：原生 + 一个 H5 壳 + 系统装饰）"

$focusLog | Set-Content -LiteralPath (Join-Path $Out 'focus.txt') -Encoding utf8
@("Native=$native", "H5=$h5", "Fail=$fail", "routes=$($routes.Count)") |
  Set-Content -LiteralPath (Join-Path $Out 'summary.txt') -Encoding utf8

Write-Host "== 结果 Native=$native H5=$h5 Fail=$fail / 共 $($routes.Count) =="
if ($native -eq $routes.Count) { exit 0 } else { exit 2 }
