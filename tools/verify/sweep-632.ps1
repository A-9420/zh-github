param([string]$Apk,[string]$Out='C:\Users\Admin\AppData\Local\Temp\macang-verify\emu143')
$adb='D:\KotlinDev\android-sdk\platform-tools\adb.exe'
$s='emulator-5558'
New-Item -ItemType Directory -Force -Path $Out > $null
function Calm { foreach($p in @('com.vmb.liuying','com.vmb.auto','com.vmb.lanzou')){ & $adb -s $s shell am force-stop $p 2>$null } }
function Focus { (& $adb -s $s shell dumpsys window 2>$null | Select-String 'mCurrentFocus' | Select-Object -First 1).ToString().Trim() }
function Painted($f){ try{ $b=[System.IO.File]::ReadAllBytes($f); if($b.Length -lt 60000){return $false}; return $true }catch{ return $false } }
Calm
'-- 卸载旧版清数据 --'
& $adb -s $s uninstall com.macang.app 2>$null
& $adb -s $s install -r $Apk 2>$null
& $adb -s $s shell pm list packages -d 2>$null | Select-String 'macang'
& $adb -s $s shell settings put global hide_error_dialogs 1 2>$null
$routes=@(
@{a='home';u='macang://home';e='仓库 tab 根页'},
@{a='mine';u='macang://mine';e='我的 tab 根页'},
@{a='cloud';u='macang://cloud';e='云端 tab 根页'},
@{a='settings';u='macang://settings';e='外观与主题'},
@{a='login';u='macang://login';e='登录页（令牌框 + 粘贴/显示明文）'},
@{a='trend';u='macang://trend';e='热门页'},
@{a='hot';u='macang://hot';e='热门页'},
@{a='trending';u='macang://trending';e='热门页（D10/T26 的写法）'},
@{a='new';u='macang://new';e='新建仓库页'},
@{a='stars';u='macang://stars';e='我的星标'},
@{a='search';u='macang://search';e='搜索页'},
@{a='notifications';u='macang://notifications';e='通知页'},
@{a='crash';u='macang://crash';e='崩溃日志详情页'},
@{a='crashlog';u='macang://crashlog';e='崩溃日志详情页'},
@{a='crash-log';u='macang://crash-log';e='崩溃日志详情页'},
@{a='updates';u='macang://updates';e='版本信息页'},
@{a='gists';u='macang://gists';e='代码片段列表'},
@{a='packages';u='macang://packages';e='包管理页'},
@{a='keys';u='macang://keys';e='SSH 密钥页'},
@{a='ssh-keys';u='macang://ssh-keys';e='SSH 密钥页'},
@{a='cache';u='macang://cache';e='缓存管理页'},
@{a='caches';u='macang://caches';e='缓存管理页'},
@{a='status';u='macang://status';e='仓库状态页'},
@{a='myissues';u='macang://myissues';e='我的问题'},
@{a='my-issues';u='macang://my-issues';e='我的问题'},
@{a='debugunlock';u='macang://debug/unlock';e='解锁调试区并进设置页（v6.12.30）'},
@{a='debugcrash';u='macang://debug/crash';e='3 秒后造崩（v6.12.30，验机专用）'},
@{a='commit_diff';u='macang://ghx/repo/A-9420/zh-github/commit/0000000/diff';e='提交逐行差异（取不到就如实报错）'},
@{a='pull_diff';u='macang://ghx/repo/A-9420/zh-github/pull/1/diff';e='合并请求差异 + 合并按钮'},
@{a='run_detail';u='macang://ghx/repo/A-9420/zh-github/actions/1';e='运行作业与步骤'},
@{a='readme';u='macang://ghx/repo/A-9420/zh-github/readme';e='README 全文渲染'},
@{a='insights_graph';u='macang://ghx/repo/A-9420/zh-github/insights/graph';e='洞察四图（条形图）'},
@{a='milestone_edit';u='macang://ghx/repo/A-9420/zh-github/milestones/edit';e='新建里程碑表单'},
@{a='repo_danger';u='macang://ghx/repo/A-9420/zh-github/danger';e='危险区（归档/删除）'},
@{a='people_all';u='macang://ghx/repo/A-9420/zh-github/collaborators/all';e='协作者全量分页'},
@{a='org_panel';u='macang://ghx/org/A-9420';e='组织面板'},
@{a='search_all';u='macang://ghx/search/macang';e='搜索三档合一'},
@{a='notify_all';u='macang://ghx/notifications/all';e='通知三档切换'},
@{a='keys_edit';u='macang://settings/keys/edit';e='公钥增删'},
@{a='gist_full';u='macang://ghx/gist/00000000000000000000000000000000/full';e='Gist 全文（id 无效时应报错不崩）'},
@{a='user_activity';u='macang://ghx/user/A-9420/activity';e='用户动态时间线'}
)
$rows=@()
foreach($r in $routes){
  & $adb -s $s shell am force-stop com.macang.app 2>$null
  Start-Sleep -Milliseconds 500
  & $adb -s $s shell am start -a android.intent.action.VIEW -d $r.u 2>$null | Out-Null
  Start-Sleep -Seconds 8
  $f=Focus
  $shot=Join-Path $Out ($r.a + '.png')
  & $adb -s $s exec-out screencap -p > $shot
  $ok = ($f -like '*com.macang.app*') -and (Painted $shot)
  $rows += [pscustomobject]@{alias=$r.a;uri=$r.u;focus=$f;painted=(Painted $shot);ok=$ok}
}
$rows | Format-Table -AutoSize | Out-String -Width 200 | Set-Content -LiteralPath (Join-Path $Out 'sweep.txt') -Encoding utf8
$bad = $rows | Where-Object { -not $_.ok }
"总 $($rows.Count) 条，NG $($bad.Count) 条"
$bad | Format-Table -AutoSize | Out-String -Width 200
$bad.alias -join ','  | Set-Content -LiteralPath (Join-Path $Out 'ng.txt') -Encoding utf8
