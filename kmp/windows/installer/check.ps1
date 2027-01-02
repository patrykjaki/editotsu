# Installs, starts, updates and removes the app, as a person would, and looks each time at what is there.
#   powershell -ExecutionPolicy Bypass -File check.ps1 out\Editotsu-2.0.0-windows-x64-setup.exe
# It uses settings of its own, and doesn't touch a copy that is installed already: then it stops. With -newer it updates to another one.
param([Parameter(Mandatory)][string]$setup, [string]$newer = $setup)
$ErrorActionPreference = 'Stop'
$setup = (Resolve-Path $setup).Path
$newer = (Resolve-Path $newer).Path
$listed = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\Editotsu'
$classes = 'HKCU:\Software\Classes'
$shortcut = Join-Path ([Environment]::GetFolderPath('Programs')) 'Editotsu.lnk'
if ((Test-Path $listed) -or (Test-Path $shortcut)) { throw 'Editotsu is installed here. Remove it first.' }

$work = Join-Path ([IO.Path]::GetTempPath()) "editotsu check $PID"
# With a space, an apostrophe and letters that aren't English, like some people's names.
$folder = Join-Path $work "Zo$([char]0xEB)'s Editotsu"
$null = New-Item -ItemType Directory $work
# Where the app keeps its settings, for what is started from here.
$env:APPDATA = Join-Path $work 'settings'
$null = New-Item -ItemType Directory $env:APPDATA
$failed = 0

function Check($what, $right) {
    if ($right) { "ok: $what" } else { "NOT: $what"; $script:failed++ }
}
function Run($program, $words) {
    $it = Start-Process $program -ArgumentList $words -PassThru
    $null = $it.Handle
    if (-not $it.WaitForExit(300000)) { $it.Kill(); throw "$program doesn't end" }
    $it.ExitCode
}
function Command($link) { (Get-Item "$classes\$link\shell\open\command" -ErrorAction SilentlyContinue | ForEach-Object { $_.GetValue('') }) }
function Start-App {
    $it = Start-Process "$folder\Editotsu.exe" -PassThru
    $null = $it.Handle
    foreach ($i in 1..120) { Start-Sleep -Milliseconds 500; $it.Refresh(); if ($it.HasExited -or $it.MainWindowHandle -ne 0) { break } }
    # Time for the sidebar, which comes after the window.
    Start-Sleep 8
    $it
}
Add-Type -ReferencedAssemblies System.Drawing @'
using System; using System.Collections.Generic; using System.Drawing; using System.Runtime.InteropServices;
public static class Window {
    [DllImport("user32")] static extern bool SetProcessDpiAwarenessContext(IntPtr how);
    [DllImport("user32")] static extern uint GetDpiForWindow(IntPtr window);
    [DllImport("user32")] static extern bool GetWindowRect(IntPtr window, out Box box);
    [DllImport("user32")] static extern bool PrintWindow(IntPtr window, IntPtr to, uint how);
    struct Box { public int Left, Top, Right, Bottom; }
    // How many colours the page has, beside the sidebar and below the title bar: WinUI draws those, and the app the rest.
    public static int Colours(IntPtr window) {
        SetProcessDpiAwarenessContext((IntPtr)(-4));
        Box box; GetWindowRect(window, out box);
        var scale = GetDpiForWindow(window) / 96.0;
        var found = new HashSet<int>();
        using (var picture = new Bitmap(box.Right - box.Left, box.Bottom - box.Top)) {
            using (var pen = Graphics.FromImage(picture)) { var to = pen.GetHdc(); PrintWindow(window, to, 2); pen.ReleaseHdc(to); }
            for (var y = (int)(60 * scale); y < picture.Height - 20 * scale; y += 3)
                for (var x = (int)(300 * scale); x < picture.Width - 20 * scale; x += 3) found.Add(picture.GetPixel(x, y).ToArgb());
        }
        return found.Count;
    }
}
'@
function Remove-App {
    # It copies itself away and goes on from there, so its own end says nothing.
    $null = Run "$folder\Uninstall.exe" '/S'
    foreach ($i in 1..120) { if (-not (Test-Path $listed) -and -not (Test-Path $folder)) { break }; Start-Sleep -Milliseconds 500 }
}

$before = @{}
foreach ($link in 'editotsu', 'dantotsu', 'aniyomi', 'tachiyomi', 'mihon') { $before[$link] = Command $link }
try {
    # Another app has one of the links.
    $taken = -not $before['mihon']
    if ($taken) { $null = New-Item "$classes\mihon\shell\open\command" -Force -Value '"C:\other.exe" "%1"' }

    '== installing'
    Check 'the installer ends well' ((Run $setup "/S /D=$folder") -eq 0)
    Check 'program, Java and libmpv are there' ((Test-Path "$folder\Editotsu.exe") -and (Test-Path "$folder\java\bin\server\jvm.dll") -and (Test-Path "$folder\resources\libmpv-2.dll"))
    "the libraries: $(@(Get-ChildItem "$folder\app").Count)"
    Check 'the licences are there' ((Test-Path "$folder\licences\LICENSE.md") -and (Test-Path "$folder\java\legal"))
    $entry = Get-ItemProperty $listed
    Check "Windows lists $($entry.DisplayName) $($entry.DisplayVersion), $([math]::Round($entry.EstimatedSize / 1024)) MB" ($entry.DisplayVersion -and $entry.EstimatedSize -gt 100000)
    Check 'the program says the same version' ((Get-Item "$folder\Editotsu.exe").VersionInfo.ProductVersion -eq $entry.DisplayVersion)
    $item = (New-Object -ComObject Shell.Application).NameSpace((Split-Path $shortcut)).ParseName((Split-Path $shortcut -Leaf))
    Check 'the shortcut carries the identity' ($item -and $item.ExtendedProperty('System.AppUserModel.ID') -eq 'ani.editotsu.desktop')
    Check 'the shortcut leads to the program' ((New-Object -ComObject WScript.Shell).CreateShortcut($shortcut).TargetPath -eq "$folder\Editotsu.exe")
    $ours = "`"$folder\Editotsu.exe`" `"%1`""
    Check "the app's links are its own" ((Command 'editotsu') -eq $ours)
    if (-not $before['dantotsu']) { Check 'a free repository link too' ((Command 'dantotsu') -eq $ours) }
    if ($taken) { Check "another app's link stays with it" ((Command 'mihon') -eq '"C:\other.exe" "%1"') }

    '== starting'
    $app = Start-App
    Check 'the window is open' (-not $app.HasExited -and $app.MainWindowHandle -ne 0)
    # An empty window has one colour, or a few. Writing alone has more, from its soft edges.
    $colours = 0
    foreach ($i in 1..20) { $colours = [Window]::Colours($app.MainWindowHandle); if ($colours -gt 30) { break }; Start-Sleep 1 }
    Check "the app draws its page, in $colours colours" ($colours -gt 30)
    $log = Get-Content "$folder\editotsu.log" -Raw
    Check 'the log has no errors' ($log -notmatch '(?m)^(Java|WinUI|Error|Title bar): ')
    if ($log) { ($log -split "`n" | Select-Object -Last 15) -join "`n" }
    Check 'the settings are in a place of their own' (Test-Path "$env:APPDATA\Editotsu")

    '== updating while it is open'
    Set-Content "$env:APPDATA\Editotsu\mine.txt" 'mine'
    Set-Content "$folder\mine.txt" 'mine'
    # Without the folder: it has to find the old one.
    Check 'the installer ends well' ((Run $newer '/S') -eq 0)
    Check 'the app was closed' $app.HasExited
    Check "Windows lists $((Get-ItemProperty $listed).DisplayVersion) in the same folder" ((Get-ItemProperty $listed).InstallLocation -eq $folder -and (Get-Item "$folder\Editotsu.exe").VersionInfo.ProductVersion -eq (Get-ItemProperty $listed).DisplayVersion)
    "the libraries: $(@(Get-ChildItem "$folder\app").Count)"
    Check 'settings stay' (Test-Path "$env:APPDATA\Editotsu\mine.txt")
    $app = Start-App
    Check 'it starts again' (-not $app.HasExited -and $app.MainWindowHandle -ne 0)

    '== updating as the app does it'
    $env:EDITOTSU_FOLDER = $folder
    Check 'the installer ends well, without a question' ((Run $newer '/UPDATE') -eq 0)
    $env:EDITOTSU_FOLDER = $null
    Check 'the app was closed' $app.HasExited
    Check "somebody's own file stays" (Test-Path "$folder\mine.txt")
    Check 'settings stay' (Test-Path "$env:APPDATA\Editotsu\mine.txt")
    foreach ($i in 1..60) { $app = Get-Process Editotsu -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq "$folder\Editotsu.exe" -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1; if ($app) { break }; Start-Sleep 1 }
    Check 'the new one opens by itself' ([bool]$app)
    $null = $app.Handle
    Start-Sleep 8

    '== removing while it is open'
    $null = Run "$folder\Uninstall.exe" '/S'
    foreach ($i in 1..120) { if (-not (Test-Path $listed)) { break }; Start-Sleep -Milliseconds 500 }
    Start-Sleep 1
    Check 'the app was closed' $app.HasExited
    Check "only somebody's own file is left" ((Get-ChildItem $folder -Recurse -File | ForEach-Object Name) -join ',' -eq 'mine.txt')
    Check 'settings stay' (Test-Path "$env:APPDATA\Editotsu\mine.txt")
    Check 'shortcut and entry are gone' (-not (Test-Path $shortcut) -and -not (Test-Path $listed))
    Check 'its links are gone' (-not (Command 'editotsu'))
    if ($taken) { Check "another app's link is still there" ((Command 'mihon') -eq '"C:\other.exe" "%1"') }
} finally {
    Get-Process Editotsu -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq "$folder\Editotsu.exe" } | Stop-Process -Force
    if (Test-Path $listed) { Remove-Item "$folder\mine.txt" -ErrorAction SilentlyContinue; Remove-App }
    if ($taken) { Remove-Item "$classes\mihon" -Recurse -ErrorAction SilentlyContinue }
    # An older copy had the app's link.
    if ($before['editotsu'] -and -not (Command 'editotsu')) {
        $null = New-Item "$classes\editotsu\shell\open\command" -Force -Value $before['editotsu']
        Set-ItemProperty "$classes\editotsu" '(default)' 'URL:Editotsu'
        Set-ItemProperty "$classes\editotsu" 'URL Protocol' ''
    }
    Start-Sleep 1
    Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
}
if ($failed) { "$failed things are wrong"; exit 1 }
'the installer works'
