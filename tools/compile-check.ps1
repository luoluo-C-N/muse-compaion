# Muse 小宠物：本地编译检查
#
# 仓库是纯 Java 手工构建（android/build.sh），没有 Gradle，改完代码只能等 CI 才知道能不能编。
# 这个脚本把那一轮等待搬到本地：
#   1. 找到 javac 与 android.jar 时，生成一份占位 R.java，做真实编译（会报未定义变量、类型错误）。
#   2. 找不到 Android SDK 时，退化成逐文件语法检查（只报括号、分号、语句这类硬错）。
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File tools/compile-check.ps1
#   powershell -ExecutionPolicy Bypass -File tools/compile-check.ps1 -Strict   # 缺 SDK 直接失败，不降级
#
# 退出码：0 = 通过；1 = 有错；2 = 环境不具备且指定了 -Strict。

param(
    [switch]$Strict
)

$ErrorActionPreference = "Stop"

$repo = Split-Path -Parent $PSScriptRoot
$androidDir = Join-Path $repo "android"
$srcDir = Join-Path $androidDir "src"
$resDir = Join-Path $androidDir "res"
$workDir = Join-Path $env:TEMP "muse-compile-check"

function Find-Javac {
    if ($env:JAVA_HOME) {
        $p = Join-Path $env:JAVA_HOME "bin\javac.exe"
        if (Test-Path $p) { return $p }
    }
    $p = Join-Path $repo "toolchain\jdk\bin\javac.exe"
    if (Test-Path $p) { return $p }
    $cmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Find-AndroidJar {
    $roots = @()
    if ($env:ANDROID_HOME) { $roots += $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { $roots += $env:ANDROID_SDK_ROOT }
    $roots += (Join-Path $repo "toolchain\sdk")
    $roots += (Join-Path $env:LOCALAPPDATA "Android\Sdk")
    foreach ($root in $roots) {
        if (-not $root) { continue }
        $platforms = Join-Path $root "platforms"
        if (-not (Test-Path $platforms)) { continue }
        $jar = Get-ChildItem $platforms -Directory |
            Sort-Object Name -Descending |
            ForEach-Object { Join-Path $_.FullName "android.jar" } |
            Where-Object { Test-Path $_ } |
            Select-Object -First 1
        if ($jar) { return $jar }
    }
    return $null
}

# 按 res 目录扫出一份占位 R.java：只为让 javac 认得出 R.drawable.xxx 这类引用。
# 真正的资源表仍由 aapt2 在 build.sh 里生成，这里不参与打包。
function New-RStub {
    param([string]$ResDir, [string]$OutDir)

    $groups = @{
        drawable = New-Object System.Collections.Generic.HashSet[string]
        mipmap   = New-Object System.Collections.Generic.HashSet[string]
        layout   = New-Object System.Collections.Generic.HashSet[string]
        id       = New-Object System.Collections.Generic.HashSet[string]
        string   = New-Object System.Collections.Generic.HashSet[string]
        color    = New-Object System.Collections.Generic.HashSet[string]
        dimen    = New-Object System.Collections.Generic.HashSet[string]
        style    = New-Object System.Collections.Generic.HashSet[string]
        bool     = New-Object System.Collections.Generic.HashSet[string]
        integer  = New-Object System.Collections.Generic.HashSet[string]
    }

    if (Test-Path $ResDir) {
        foreach ($dir in Get-ChildItem $ResDir -Directory) {
            $kind = $dir.Name.Split("-")[0]
            if ($kind -eq "drawable" -or $kind -eq "mipmap" -or $kind -eq "layout") {
                foreach ($f in Get-ChildItem $dir.FullName -File) {
                    $name = $f.Name.Split(".")[0]
                    if ($name -and -not $name.StartsWith(".")) { [void]$groups[$kind].Add($name) }
                }
            }
            # 布局里的 @+id/xxx 就是代码里 R.id.xxx 的来源
            if ($kind -eq "layout") {
                foreach ($f in Get-ChildItem $dir.FullName -File -Filter *.xml) {
                    $text = Get-Content -Raw -Encoding UTF8 $f.FullName
                    foreach ($m in [regex]::Matches($text, '@\+id/([A-Za-z0-9_]+)')) {
                        [void]$groups["id"].Add($m.Groups[1].Value)
                    }
                }
            }
        }
        $valuesDir = Join-Path $ResDir "values"
        if (Test-Path $valuesDir) {
            foreach ($f in Get-ChildItem $valuesDir -File -Filter *.xml) {
                $text = Get-Content -Raw -Encoding UTF8 $f.FullName
                foreach ($m in [regex]::Matches($text, '<(string|color|dimen|style|bool|integer)[^>]*\bname="([^"]+)"')) {
                    $kind = $m.Groups[1].Value
                    $name = $m.Groups[2].Value.Replace(".", "_")
                    if ($groups.ContainsKey($kind)) { [void]$groups[$kind].Add($name) }
                }
            }
        }
    }

    $pkgDir = Join-Path $OutDir "com\luo\musepet"
    New-Item -ItemType Directory -Force -Path $pkgDir | Out-Null
    $sb = New-Object System.Text.StringBuilder
    [void]$sb.AppendLine("package com.luo.musepet;")
    [void]$sb.AppendLine("// 自动生成的占位 R：仅供本地编译检查，不参与构建。")
    [void]$sb.AppendLine("public final class R {")
    foreach ($kind in @("drawable", "mipmap", "layout", "id", "string", "color", "dimen", "style", "bool", "integer")) {
        $names = $groups[$kind] | Sort-Object
        if (-not $names) { continue }
        [void]$sb.AppendLine("    public static final class $kind {")
        $i = 0x7f000000
        foreach ($name in $names) {
            [void]$sb.AppendLine("        public static final int $name = $i;")
            $i++
        }
        [void]$sb.AppendLine("    }")
    }
    [void]$sb.AppendLine("    private R() {}")
    [void]$sb.AppendLine("}")
    $out = Join-Path $pkgDir "R.java"
    [System.IO.File]::WriteAllText($out, $sb.ToString(), (New-Object System.Text.UTF8Encoding $true))
    return $out
}

if (-not (Test-Path $srcDir)) {
    Write-Host "找不到源码目录：$srcDir" -ForegroundColor Red
    exit 1
}
if ($workDir -and (Test-Path $workDir)) { Remove-Item $workDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $workDir | Out-Null

$javac = Find-Javac
if (-not $javac) {
    Write-Host "没找到 javac，请装 JDK 或设置 JAVA_HOME。" -ForegroundColor Red
    exit 2
}

$sources = Get-ChildItem $srcDir -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
$androidJar = Find-AndroidJar

if ($androidJar) {
    # ---------- 真实编译 ----------
    Write-Host "== 真实编译 == javac: $javac"
    Write-Host "== 真实编译 == android.jar: $androidJar"
    $stub = New-RStub -ResDir $resDir -OutDir (Join-Path $workDir "gen")
    $listFile = Join-Path $workDir "sources.txt"
    $all = @($sources) + @($stub)
    [System.IO.File]::WriteAllLines($listFile, $all, (New-Object System.Text.UTF8Encoding $false))
    $classes = Join-Path $workDir "classes"
    New-Item -ItemType Directory -Force -Path $classes | Out-Null
    # javac 把诊断写到 stderr，PowerShell 会把它当异常；这里临时放宽，改为看退出码
    $ErrorActionPreference = "Continue"
    $output = & $javac -encoding UTF-8 -source 17 -target 17 -proc:none -nowarn `
        -J-Duser.language=en -J-Duser.country=US `
        -classpath $androidJar -d $classes "@$listFile" 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) {
        Write-Host $output
        Write-Host "编译失败。" -ForegroundColor Red
        exit 1
    }
    if ($output.Trim()) { Write-Host $output }
    Write-Host "编译通过（$($sources.Count) 个源文件）。" -ForegroundColor Green
    Remove-Item $workDir -Recurse -Force
    exit 0
}

if ($Strict) {
    Write-Host "没有 Android SDK（android.jar），无法真实编译；按要求不降级。" -ForegroundColor Red
    exit 2
}

# ---------- 语法检查 ----------
# 没有 android.jar 时，所有 android.* 引用都会报「找不到符号」，这些不是我们要找的问题。
# 只保留语法层面的硬错：括号、分号、语句不完整、文件截断。
Write-Host "== 语法检查 == 未找到 android.jar，降级为逐文件语法检查（只报语法硬错）"
$syntaxPattern = 'expected|illegal|reached end of file|not a statement|invalid method|class, interface|需要|非法|未结束|不是语句|应为|无效的方法|类、接口'
$badFiles = 0
$ErrorActionPreference = "Continue"   # javac 的诊断走 stderr，别被当成脚本异常
foreach ($file in $sources) {
    $output = & $javac -encoding UTF-8 -proc:none -J-Duser.language=en -J-Duser.country=US `
        -d $workDir $file 2>&1 | Out-String
    $hits = @()
    foreach ($line in ($output -split "`r?`n")) {
        if ($line -match '^(.*\.java):(\d+): error: (.*)$') {
            $msg = $Matches[3]
            if ($msg -match $syntaxPattern) { $hits += $line.Trim() }
        }
    }
    if ($hits.Count -gt 0) {
        $badFiles++
        Write-Host ($hits -join "`n") -ForegroundColor Red
    }
}
Remove-Item $workDir -Recurse -Force
if ($badFiles -gt 0) {
    Write-Host "语法检查未通过：$badFiles 个文件有硬错。" -ForegroundColor Red
    exit 1
}
Write-Host "语法检查通过（$($sources.Count) 个源文件，仅语法层面）。" -ForegroundColor Green
exit 0
