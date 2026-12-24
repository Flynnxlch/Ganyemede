# Used by run.bat when no JDK 21 or newer was found. Asks for a JDK folder, and only after a Yes sets JAVA_HOME and PATH
# for the current Windows user (no admin rights). Prints the chosen folder, which run.bat then uses for this start.
param([string]$Reason = 'No Java was found on this PC.')
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
[System.Windows.Forms.Application]::EnableVisualStyles()

# The JDK in $Folder or one folder below it, or $null. A JRE has no javac.exe, so it doesn't count.
function Find-Jdk([string]$Folder) {
    $places = @($Folder) + @(Get-ChildItem -LiteralPath $Folder -Directory -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
    foreach ($p in $places) {
        $javac = Join-Path $p 'bin\javac.exe'
        if (Test-Path -LiteralPath $javac -PathType Leaf) {
            $major = 0
            try { if ((& $javac -version) -join '' -match '^javac (\d+)') { $major = [int]$Matches[1] } } catch { }
            if ($major -ge 21) { return $p.TrimEnd('\') }
        }
    }
    return $null
}

# Puts <jdk>\bin first in the user's PATH and sets JAVA_HOME. Everything already in PATH stays, %VARIABLES% included.
function Set-JdkForUser([string]$Jdk, [string]$SubKey = 'Environment') {
    $key = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey($SubKey)
    try {
        $keep = [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames
        $path = [string]$key.GetValue('Path', '', $keep)
        $bin = "$Jdk\bin"
        if (($path -split ';') -notcontains $bin) {
            $new = if ($path) { "$bin;$path" } else { $bin }
            $key.SetValue('Path', $new, [Microsoft.Win32.RegistryValueKind]::ExpandString)
        }
        $key.SetValue('JAVA_HOME', $Jdk, [Microsoft.Win32.RegistryValueKind]::String)
    } finally { $key.Close() }
    if ($SubKey -eq 'Environment') {
        # Same value again: this call also tells running programs, so new terminals see both changes.
        [Environment]::SetEnvironmentVariable('JAVA_HOME', $Jdk, 'User')
    }
}

function New-SetupForm([string]$Text) {
    $form = New-Object System.Windows.Forms.Form -Property @{
        Text = 'scrcpy GUI setup'; ClientSize = '520,215'; StartPosition = 'CenterScreen'; TopMost = $true
        FormBorderStyle = 'FixedDialog'; MaximizeBox = $false; MinimizeBox = $false
        Font = New-Object System.Drawing.Font('Segoe UI', 9.5)
    }
    $form.Controls.Add((New-Object System.Windows.Forms.Label -Property @{
        Location = '20,18'; Size = '480,130'
        Text = "$Text`n`nscrcpy GUI needs a JDK, version 21 or newer:`n" +
               "1. Open the download page and get the JDK 21 .zip for Windows x64.`n" +
               "2. Extract it to any folder you like.`n3. Choose that folder here."
    }))
    $x = 20
    foreach ($b in @(@('Choose JDK folder...', 'choose', 165), @('Download page', 'download', 135), @('Cancel', 'cancel', 100))) {
        $button = New-Object System.Windows.Forms.Button -Property @{ Text = $b[0]; Name = $b[1]; Location = "$x,162"; Size = "$($b[2]),34" }
        $form.Controls.Add($button)
        $x += $b[2] + 12
    }
    $form.Controls['cancel'].DialogResult = 'Cancel'
    $form.CancelButton = $form.Controls['cancel']
    $form.AcceptButton = $form.Controls['choose']
    return $form
}

if ($MyInvocation.InvocationName -eq '.') { return } # loaded by a test

$script:jdk = $null
$form = New-SetupForm $Reason
$form.Controls['download'].Add_Click({ Start-Process 'https://adoptium.net/temurin/releases/?version=21&os=windows&arch=x64&package=jdk' })
$form.Controls['choose'].Add_Click({
    $dialog = New-Object System.Windows.Forms.FolderBrowserDialog -Property @{ Description = 'Choose the JDK folder'; ShowNewFolderButton = $false }
    if ($dialog.ShowDialog($form) -ne 'OK') { return }
    $found = Find-Jdk $dialog.SelectedPath
    if ($found) {
        $script:jdk = $found
        $form.DialogResult = 'OK'
    } else {
        [void][System.Windows.Forms.MessageBox]::Show($form, "There is no JDK 21 or newer in:`n$($dialog.SelectedPath)`n`nChoose the extracted folder that contains `"bin`". A JRE is not enough.", 'scrcpy GUI setup', 'OK', 'Warning')
    }
})
if ($form.ShowDialog() -ne 'OK') { exit 1 }

$top = New-Object System.Windows.Forms.Form -Property @{ TopMost = $true }
$answer = [System.Windows.Forms.MessageBox]::Show($top, "Found a JDK in:`n$script:jdk`n`nSet JAVA_HOME to it and add it to the PATH of your Windows account? Your other PATH entries stay.`n`nNo: use it for this start only.", 'scrcpy GUI setup', 'YesNo', 'Question')
if ($answer -eq 'Yes') {
    try { Set-JdkForUser $script:jdk } catch {
        [void][System.Windows.Forms.MessageBox]::Show($top, "JAVA_HOME and PATH could not be changed:`n$($_.Exception.Message)`n`nThe JDK is used for this start only.", 'scrcpy GUI setup', 'OK', 'Warning')
    }
}
Write-Output $script:jdk
