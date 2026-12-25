# SPDX-FileCopyrightText: 2026 Zefyro-N
# SPDX-License-Identifier: GPL-3.0-only
#
# 打包 Windows 便携版（app-image，自带 JRE，目标机无需安装 JDK）。
#
# 硬约束：
#   1. jpackage 必须用本机真实存在的 D:\Environment\java\current\bin\jpackage.exe
#      （PhotoSifter 脚本里硬编码的 C:\Program Files\Eclipse Adoptium\... 在本机不存在）
#   2. 产物校验 .so = 0、.dll >= 40 —— 出现 .so 说明构建环境是 WSL/Linux，产物在 Windows 启动不了
#   3. 先 Test-Path 校验再使用，缺什么就报错退出，不要静默继续

$ErrorActionPreference = 'Stop'

$Root       = Split-Path -Parent $MyInvocation.MyCommand.Path
$JdkBin     = 'D:\Environment\java\current\bin'
$JPackage   = Join-Path $JdkBin 'jpackage.exe'
$Jar        = Join-Path $Root 'target\dist\DSViz.jar'
$OutDir     = Join-Path $Root 'dist'
$AppName    = 'StructView'
$Manifest   = Join-Path $Root 'src\main\resources\app.manifest'
$Icon       = Join-Path $Root 'assets\StructViewLogo.ico'

Write-Host '=== Step 1: 环境校验 ===' -ForegroundColor Cyan
if (-not (Test-Path $JPackage))     { throw "jpackage 缺失：$JPackage" }
if (-not (Test-Path $Jar))          { throw "fat jar 缺失：$Jar（先跑 mvn -B clean package）" }
if (-not (Test-Path $Manifest))     { throw "manifest 缺失：$Manifest" }
# 图标：存在才用（TASK-0014 §五-5：不许硬编码不存在的路径）
$UseIcon = Test-Path $Icon
if ($UseIcon) { Write-Host "icon = $Icon ($([math]::Round((Get-Item $Icon).Length/1KB,1)) KB)" }
else { Write-Host 'icon = 缺失，按无图标打包（不影响启动）' -ForegroundColor Yellow }
Write-Host "jpackage = $JPackage"
& $JPackage --version

Write-Host '=== Step 2: 清理旧产物 ===' -ForegroundColor Cyan
if (Test-Path $OutDir) { Remove-Item -Recurse -Force $OutDir }

Write-Host '=== Step 3: jpackage 生成 app-image ===' -ForegroundColor Cyan
# 参数用数组拼，图标存在才追加（TASK-0014 §五-5：不许硬编码不存在的路径）
$JPArgs = @(
    '--type', 'app-image',
    '--name', $AppName,
    '--app-version', '0.1.0',
    '--input', (Join-Path $Root 'target\dist'),
    '--main-jar', 'DSViz.jar',
    '--main-class', 'com.dsviz.Launcher',
    '--dest', $OutDir,
    '--vendor', 'Zefyro-N',
    '--description', '构序 StructView — 数据结构虚拟实验演示平台'
)
if ($UseIcon) { $JPArgs += @('--icon', $Icon) }
# 不传 --win-console：app-image 默认就是窗口程序（带控制台的启动器会把黑窗口带出来）
& $JPackage @JPArgs
if ($LASTEXITCODE -ne 0) { throw 'jpackage 失败' }

Write-Host '=== Step 4: 产物校验 ===' -ForegroundColor Cyan
$Exe = Join-Path $OutDir "$AppName\$AppName.exe"
if (-not (Test-Path $Exe)) { throw "产物缺失：$Exe" }

$So  = @(Get-ChildItem -Recurse -File -Filter *.so  -Path (Join-Path $OutDir $AppName) -ErrorAction SilentlyContinue)
$Dll = @(Get-ChildItem -Recurse -File -Filter *.dll -Path (Join-Path $OutDir $AppName) -ErrorAction SilentlyContinue)
Write-Host ("exe = {0}" -f $Exe)
Write-Host ("so  = {0}（必须为 0）" -f $So.Count)
Write-Host ("dll = {0}（必须 >= 40）" -f $Dll.Count)

if ($So.Count -ne 0) {
    throw "产物含 $($So.Count) 个 .so —— 构建环境不是 Windows 原生（很可能是 WSL/Linux 打的包），在 Windows 上无法启动"
}
if ($Dll.Count -lt 40) {
    throw "产物只含 $($Dll.Count) 个 .dll（期望 >= 40）—— JavaFX 原生库可能没进包"
}

$Size = [math]::Round(((Get-ChildItem -Recurse -File -Path (Join-Path $OutDir $AppName) | Measure-Object Length -Sum).Sum / 1MB), 1)
Write-Host "=== 完成：$Exe（约 $Size MB）===" -ForegroundColor Green
