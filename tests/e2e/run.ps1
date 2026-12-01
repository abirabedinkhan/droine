# End-to-end: build an installer from the fixture, install it silently, drive the app headless,
# compare a screenshot, and uninstall. Touches nothing outside a temporary folder.
# Usage: pwsh tests/e2e/run.ps1 [-Bless]
param([switch]$Bless)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path "$PSScriptRoot/../..").Path
$work = Join-Path ([IO.Path]::GetTempPath()) "droine-e2e-$PID"
$droine = if ($env:DROINE_DIST) { "$env:DROINE_DIST/droine.exe" } else { "$repo/.tools/home/droine.exe" }
$env:DROINE_ROOT = "$work/root"
$env:DROINE_DATA = "$work/root/data"
$env:DROINE_NO_SHELL = '1'
$env:DROINE_SHELL_DIR = $work
Remove-Item Env:DROINE_HOME -ErrorAction Ignore
New-Item -ItemType Directory -Force $work | Out-Null

function Assert($ok, $what) { if (-not $ok) { throw "FAILED: $what" }; Write-Host "ok   $what" }
function Run($exe, [string[]]$arguments) {
    $p = Start-Process $exe $arguments -Wait -PassThru -WindowStyle Hidden
    Assert ($p.ExitCode -eq 0) "$(Split-Path $exe -Leaf) $arguments"
}
function App([string]$script, [string]$package = 'dev.droine.demo') {
    $env:DROINE_HEADLESS = $script
    $rt = (Get-ChildItem "$work/root/runtime" -Directory | Select-Object -First 1).FullName
    Run "$rt/droine-host.exe" @("`"$work/root/apps/$package`"")
    Remove-Item Env:DROINE_HEADLESS
    Get-Content "$work/root/data/$package/logcat.log" -Raw
}

try {
    & $droine build "$repo/tests/fixtures/demo.apk" -o $work --report "$work/report.json"
    Assert ($LASTEXITCODE -eq 0) 'droine build'
    $r = Get-Content "$work/report.json" -Raw | ConvertFrom-Json
    Assert ($r.untranslated.Count -eq 0 -and $r.missing_apis.Count -eq 0) 'report is clean'

    $setup = "$work/demo_installer.exe"
    Run $setup @('/S')
    Assert (Test-Path "$work/root/apps/dev.droine.demo/app.jar") 'app installed'
    Assert (Test-Path "$work/root/apps/dev.droine.demo/app.ico") 'icon converted'
    $lnk = (New-Object -ComObject WScript.Shell).CreateShortcut("$work/Droine Demo.lnk")
    Assert ((Test-Path $lnk.TargetPath) -and $lnk.TargetPath -like '*droine-host.exe') 'shortcut resolves to the host'
    Assert ($lnk.Arguments -like '*dev.droine.demo*' -and $lnk.IconLocation -like '*app.ico*') 'shortcut arguments and icon'

    # Real window: it must appear with the app's title and close cleanly.
    $h = Start-Process $lnk.TargetPath $lnk.Arguments -PassThru
    foreach ($i in 1..60) { $h.Refresh(); if ($h.MainWindowTitle) { break }; Start-Sleep -Milliseconds 250 }
    Start-Sleep 3; $h.Refresh()
    Assert ($h.MainWindowTitle -eq 'Droine Demo') "window title is '$($h.MainWindowTitle)'"
    $null = $h.CloseMainWindow()
    Assert ($h.WaitForExit(10000) -and $h.ExitCode -eq 0) 'window closes cleanly'

    $t = [Diagnostics.Stopwatch]::StartNew()
    $log = App "frame;shot:$work/main.png;quit;wait:500"
    Write-Host "     start to first frame and exit: $($t.ElapsedMilliseconds) ms"
    Assert ($log -match 'resumed dev.droine.demo.MainActivity') 'reached onResume'
    Assert ($log -match 'info=asset text ok, 3 items, Blue, app=1') 'assets, plurals, arrays, Application'
    Assert ($log -match 'background ok') 'threads and runOnUiThread'
    Assert ($log -match 'onDestroy main') 'clean shutdown'

    $log = App "frame;tap:200,226;text:Ada;tap:100,286;tap:100,286;tap:100,286;shot:$work/dialog.png;tap:305,397;tap:300,286;scroll:200,400,-3;shot:$work/list.png;tap:200,300;drag:170,399,370,399;tap:60,335;tap:340,28;tap:391,28;shot:$work/menu.png;tap:100,366;shot:$work/end.png;key:4;wait:500"
    Assert ($log -match 'status=Hello, Ada! Tapped 3 times') 'typing and tapping'
    Assert ($log -match 'dialog ok') 'dialog button'
    Assert ($log -match 'resumed dev.droine.demo.ListScreen') 'second activity'
    Assert ($log -match 'result=picked Item \d+') 'activity result from scrolled list'
    Assert ($log -match 'seek=10') 'seek bar drag'
    Assert ($log -match 'menu=Reset' -and $log -match 'menu=About') 'action bar item and overflow menu'
    Assert ($log -match 'last activity finished') 'back key finishes the app'

    $log = App "frame;quit;wait:500"
    Assert ($log -match 'Tapped 3 times') 'SharedPreferences persisted'

    & $droine build "$repo/tests/fixtures/demo.apk" -o "$work/shared" --runtime shared | Out-Null
    Run "$work/shared/demo_installer.exe" @('/S')
    Assert ((Get-Item "$work/shared/demo_installer.exe").Length -lt 5MB) 'shared installer is small and upgrades in place'

    # A damaged installer must refuse to run.
    $b = [IO.File]::ReadAllBytes("$work/shared/demo_installer.exe")
    $b[$b.Length - 2000] = $b[$b.Length - 2000] -bxor 1
    [IO.File]::WriteAllBytes("$work/bad.exe", $b)
    $p = Start-Process "$work/bad.exe" '/S' -Wait -PassThru -WindowStyle Hidden
    Assert ($p.ExitCode -ne 0) 'damaged installer rejected'

    Copy-Item "$work/main.png" "$work/got.png"
    $golden = "$repo/tests/e2e/main.golden.png"
    if ($Bless) { Copy-Item "$work/main.png" $golden -Force; Copy-Item "$work/*.png" "$repo/out" -Force }
    Add-Type -AssemblyName System.Drawing.Common -ErrorAction Ignore
    Add-Type -AssemblyName System.Drawing -ErrorAction Ignore
    $a = [Drawing.Bitmap]::new($golden); $g = [Drawing.Bitmap]::new("$work/got.png")
    Assert ($a.Size -eq $g.Size) 'screenshot size'
    $diff = 0; $n = 0
    for ($y = 0; $y -lt $a.Height; $y += 2) { for ($x = 0; $x -lt $a.Width; $x += 2) {
        $p = $a.GetPixel($x, $y); $q = $g.GetPixel($x, $y); $n++
        if ([Math]::Abs($p.R - $q.R) + [Math]::Abs($p.G - $q.G) + [Math]::Abs($p.B - $q.B) -gt 48) { $diff++ }
    } }
    $a.Dispose(); $g.Dispose()
    Assert ($diff / $n -lt 0.01) "screenshot matches golden ($diff of $n samples differ)"

    Run "$work/root/apps/dev.droine.demo/uninstall.exe" @('/uninstall', 'dev.droine.demo', '/S')
    foreach ($i in 1..40) { if (-not (Test-Path "$work/root/apps/dev.droine.demo")) { break }; Start-Sleep -Milliseconds 250 }
    Assert (-not (Test-Path "$work/root/apps/dev.droine.demo")) 'uninstalled'
    Assert (-not (Test-Path "$work/Droine Demo.lnk")) 'shortcut removed'
    Assert (Test-Path "$work/root/data/dev.droine.demo") 'data kept'
    # ARM64 native code through the interpreter, from an installed app.
    & $droine build "$repo/tests/fixtures/nativedemo.apk" -o $work | Out-Null
    Assert ($LASTEXITCODE -eq 0) 'build app with arm64-v8a library'
    Run "$work/nativedemo_installer.exe" @('/S')
    $log = App "frame;quit;wait:500" 'dev.droine.nativedemo'
    foreach ($want in 'OnLoad ok 7', 'add=42', 'many=4252.0', 'from ARM64 \(64 bits, pi=3.1416\)', 'doubled=\[2, -4, 60\]', 'callbacks=pre81.0',
        'fields=4.5 3.25', 'fail=boom', 'registered=6 squared is 36', 'eglGetDisplay is not implemented', 'notThere=UnsatisfiedLinkError', 'sync=2199023255553', 'thread=true') {
        Assert ($log -match $want) "native: $want"
    }
    # The same app with an armeabi-v7a library: the 32-bit ARM engine.
    & $droine build "$repo/tests/fixtures/nativedemo32.apk" -o $work | Out-Null
    Assert ($LASTEXITCODE -eq 0) 'build app with armeabi-v7a library'
    Run "$work/nativedemo32_installer.exe" @('/S')
    # Only this run's output counts.
    Remove-Item "$work/root/data/dev.droine.nativedemo/logcat.log" -ErrorAction Ignore
    $log = App "frame;quit;wait:500" 'dev.droine.nativedemo'
    foreach ($want in 'OnLoad ok 7', 'add=42', 'many=4252.0', 'from ARM \(32 bits, pi=3.1416\)', 'doubled=\[2, -4, 60\]', 'callbacks=pre81.0',
        'fields=4.5 3.25', 'fail=boom', 'registered=6 squared is 36', 'eglGetDisplay is not implemented', 'notThere=UnsatisfiedLinkError', 'sync=2199023255553', 'thread=true') {
        Assert ($log -match $want) "native 32-bit: $want"
    }
    Write-Host 'e2e passed'
} finally {
    Remove-Item -Recurse -Force $work -ErrorAction Ignore
}
