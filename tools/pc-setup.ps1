# Gets one home PC ready for the PC Hub phone app, then shows a QR code to scan. Run it once on each PC.
# It turns on Windows' SSH server so that the phone's key can run one fixed command, shut down, and nothing else.
# It also turns off Fast Startup and turns on the network adapter's wake settings.
# For home desktop PCs only. It refuses to run on laptops and on PCs managed by an organisation.
# Don't copy this file to a PC. Run tools\build-setup.ps1, which packs it and everything it needs into one file.
#   "PC Hub setup.cmd"             set up
#   "PC Hub setup.cmd" remove      undo the SSH server, account and firewall rule
param([switch]$Remove)
$Command = 'C:\Windows\System32\shutdown.exe /s /f /t 0'
$ErrorActionPreference = 'Stop'
# <packed files go here>
$me = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $me.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) { throw 'Run this as administrator.' }
Start-Transcript -Path "$env:ProgramData\pc-hub-setup.log" -Force | Out-Null
try {
    $account = 'pchub'; $rule = 'PCHub-SSH'; $block = 'PCHub-SSH-Block'; $mark = '# Written by PC Hub'
    $ssh = "$env:ProgramData\ssh"; $config = "$ssh\sshd_config"; $keys = "$ssh\pchub_authorized_keys"
    $capability = 'OpenSSH.Server~~~~0.0.1.0'
    Add-Type -TypeDefinition $packed['rights.cs']
    if ((Test-Path $config) -and (Get-Content $config -TotalCount 1) -ne $mark) { throw 'This PC already has its own SSH server settings. Nothing was changed.' }

    if ($Remove) {
        Stop-Service sshd -Force -ErrorAction SilentlyContinue
        Remove-NetFirewallRule -Name $rule, $block -ErrorAction SilentlyContinue
        if ($user = Get-LocalUser $account -ErrorAction SilentlyContinue) {
            [PcHubRights]::Set($user.SID.Value, 'SeRemoteShutdownPrivilege', $false)
            Remove-LocalUser $account
        }
        Remove-Item -LiteralPath $keys, $config -Force -ErrorAction SilentlyContinue
        if (Test-Path "$env:ProgramFiles\OpenSSH\sshd.exe") { winget uninstall --id Microsoft.OpenSSH.Preview -e --silent --disable-interactivity }
        else { Remove-WindowsCapability -Online -Name $capability | Out-Null }
        'DONE: SSH server, account and firewall rule removed.'
        return
    }

    if ((Get-CimInstance Win32_ComputerSystem).PartOfDomain -or ((dsregcmd /status) -match 'AzureAdJoined\s*:\s*YES')) { throw 'An organisation manages this PC. PC Hub is for home PCs only, so nothing was changed.' }
    if (Get-CimInstance Win32_Battery) { throw 'This looks like a laptop. PC Hub is for home desktop PCs only, so nothing was changed.' }
    $publicKey = $packed['phone.pub'].Trim()
    if ($publicKey -notmatch '^(ssh-ed25519|ecdsa-sha2-nistp256) [A-Za-z0-9+/=]+( [\w@.-]+)?$') { throw 'That is not a phone key.' }

    # The server may start as soon as it is installed, so block the port and write the settings first.
    Remove-NetFirewallRule -Name $block -ErrorAction SilentlyContinue
    New-NetFirewallRule -Name $block -DisplayName 'PC Hub SSH setup (temporary block)' -Direction Inbound -Protocol TCP -LocalPort 22 -Action Block | Out-Null
    '1. Creating a limited account. Its random password is thrown away, so only the key works.'
    if (-not (Get-LocalUser $account -ErrorAction SilentlyContinue)) {
        $bytes = New-Object byte[] 48
        [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
        $password = ConvertTo-SecureString ('aA1!' + [Convert]::ToBase64String($bytes)) -AsPlainText -Force
        New-LocalUser $account -Password $password -PasswordNeverExpires -UserMayNotChangePassword -Description 'PC Hub phone app' | Out-Null
        Add-LocalGroupMember -SID 'S-1-5-32-545' -Member $account -ErrorAction SilentlyContinue # Users
    }
    # Windows counts an SSH sign-in as a remote one, and refuses to shut down for it without this right.
    [PcHubRights]::Set((Get-LocalUser $account).SID.Value, 'SeRemoteShutdownPrivilege', $true)

    '2. Writing the settings.'
    if (-not (Test-Path $ssh)) {
        New-Item -ItemType Directory $ssh | Out-Null
        icacls $ssh /inheritance:r /grant '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-11:(OI)(CI)RX' | Out-Null
    }
    $settings = @"
$mark
Port 22
AllowUsers $account
AuthenticationMethods publickey
PubkeyAuthentication yes
PasswordAuthentication no
KbdInteractiveAuthentication no
GSSAPIAuthentication no
AuthorizedKeysFile __PROGRAMDATA__/ssh/pchub_authorized_keys
AllowTcpForwarding no
AllowStreamLocalForwarding no
AllowAgentForwarding no
X11Forwarding no
PermitTunnel no
PermitTTY no
PermitUserEnvironment no
MaxAuthTries 3
MaxSessions 1
LoginGraceTime 20
ForceCommand $Command
"@
    [IO.File]::WriteAllText($config, $settings.Replace("`r`n", "`n") + "`n")
    [IO.File]::WriteAllText($keys, "restrict $publicKey`n")
    foreach ($file in $config, $keys) {
        icacls $file /inheritance:r /grant '*S-1-5-18:F' '*S-1-5-32-544:F' | Out-Null
        icacls $file /setowner '*S-1-5-32-544' | Out-Null
    }

    '3. Installing the SSH server from Microsoft. This can take a few minutes.'
    $builtIn = "$env:SystemRoot\System32\OpenSSH"; $separate = "$env:ProgramFiles\OpenSSH"
    if (-not (Test-Path "$builtIn\sshd.exe") -and -not (Test-Path "$separate\sshd.exe")) {
        try { Add-WindowsCapability -Online -Name $capability | Out-Null }
        catch {
            "   Windows' own copy is not available ($($_.Exception.Message.Split("`n")[0].Trim())). Using Microsoft's separate installer."
            winget install --id Microsoft.OpenSSH.Preview -e --source winget --silent --disable-interactivity --accept-source-agreements --custom 'ADDLOCAL=Server'
            if ($LASTEXITCODE) { throw "The installer failed with code $LASTEXITCODE." }
        }
    }
    $bin = if (Test-Path "$builtIn\sshd.exe") { $builtIn } else { $separate }
    if (-not (Test-Path "$bin\sshd.exe")) { throw 'The SSH server is still missing after installing.' }
    Stop-Service sshd -Force -ErrorAction SilentlyContinue
    & "$bin\ssh-keygen.exe" -A | Out-Null
    # ssh-keygen also gives the person running it access. The server refuses to start unless only Windows and administrators have it.
    Get-ChildItem $ssh -Filter 'ssh_host_*_key' | ForEach-Object {
        icacls $_.FullName /inheritance:r /grant:r '*S-1-5-18:F' '*S-1-5-32-544:F' | Out-Null
        icacls $_.FullName /remove "$([Security.Principal.WindowsIdentity]::GetCurrent().Name)" | Out-Null
        icacls $_.FullName /setowner '*S-1-5-32-544' | Out-Null
    }
    & "$bin\sshd.exe" -t
    if ($LASTEXITCODE) { throw 'The SSH settings are not valid, so the server was not started.' }

    '4. Opening the firewall to the home network only, then starting.'
    # Installers add rules that let any address in. Turn off every other rule that opens port 22.
    Get-NetFirewallPortFilter -Protocol TCP | Where-Object LocalPort -eq 22 | Get-NetFirewallRule |
        Where-Object { $_.Name -notin $rule, $block -and $_.Direction -eq 'Inbound' -and $_.Action -eq 'Allow' } | Disable-NetFirewallRule
    Remove-NetFirewallRule -Name $rule -ErrorAction SilentlyContinue
    New-NetFirewallRule -Name $rule -DisplayName 'PC Hub SSH (home network only)' -Direction Inbound -Protocol TCP -LocalPort 22 -RemoteAddress LocalSubnet -Action Allow -Program "$bin\sshd.exe" | Out-Null
    Set-Service sshd -StartupType Automatic
    Start-Service sshd
    Remove-NetFirewallRule -Name $block
    if ((Get-Service sshd).Status -ne 'Running') { throw 'The SSH server did not stay running.' }

    '5. Checking that this PC can be woken.'
    $power = 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Power'
    if ((Get-ItemProperty $power -ErrorAction SilentlyContinue).HiberbootEnabled -ne 0) {
        Set-ItemProperty $power HiberbootEnabled 0 -Type DWord
        '   Turned off Fast Startup, which stops some PCs waking after a shutdown.'
    }
    $route = Get-NetRoute -DestinationPrefix '0.0.0.0/0' | Sort-Object { $_.RouteMetric + (Get-NetIPInterface -InterfaceIndex $_.ifIndex -AddressFamily IPv4).InterfaceMetric } | Select-Object -First 1
    $adapter = Get-NetAdapter -InterfaceIndex $route.ifIndex
    $address = (Get-NetIPAddress -InterfaceIndex $route.ifIndex -AddressFamily IPv4 | Where-Object AddressState -eq 'Preferred' | Select-Object -First 1).IPAddress
    "   $($adapter.InterfaceDescription), driver $($adapter.DriverVersion) from $($adapter.DriverProvider)"
    if ($adapter.PhysicalMediaType -ne '802.3') { Write-Warning 'This PC is not using a network cable, so the phone probably cannot wake it.' }
    if ($adapter.InterfaceDescription -match '82579V' -and $adapter.DriverProvider -eq 'Microsoft') { Write-Warning "Microsoft's driver is back. This adapter only wakes with Intel's driver 12.15.31.4." }
    # These take effect at the next restart, so a Remote Desktop session is not cut off.
    $wanted = @{ '*WakeOnMagicPacket' = 1; '*EEE' = 0; 'EEELinkAdvertisement' = 0; 'EnablePME' = 1; 'ReduceSpeedOnPowerDown' = 0; 'S5WakeOnLan' = 1 }
    $restart = $false
    foreach ($setting in Get-NetAdapterAdvancedProperty -Name $adapter.Name | Where-Object { $wanted.ContainsKey("$($_.RegistryKeyword)") }) {
        $value = "$($wanted[$setting.RegistryKeyword])"
        if ("$($setting.RegistryValue)" -eq $value) { continue }
        Set-NetAdapterAdvancedProperty -Name $adapter.Name -RegistryKeyword $setting.RegistryKeyword -RegistryValue $value -NoRestart
        "   Changed $($setting.RegistryKeyword) from $($setting.RegistryValue) to $value."
        $restart = $true
    }
    if ($restart) { Write-Warning 'Restart this PC once before testing whether it wakes.' }
    if ((Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\Terminal Server').fDenyTSConnections -ne 0) { Write-Warning 'Remote Desktop is turned off on this PC.' }

    '6. Showing the QR code. Scan it with the + button in PC Hub, then close its window.'
    $hostKey = [Convert]::FromBase64String((Get-Content "$ssh\ssh_host_ecdsa_key.pub" -Raw).Split(' ')[1])
    $print = [Convert]::ToBase64String([Security.Cryptography.SHA256]::Create().ComputeHash($hostKey)).TrimEnd('=')
    # The phone fills this in, so only the password has to be typed. It belongs to whoever is at the screen, who may not be the administrator.
    $session = (Get-Process -Id $PID).SessionId
    $person = Get-Process explorer -IncludeUserName -ErrorAction SilentlyContinue | Where-Object SessionId -eq $session | Select-Object -First 1 -ExpandProperty UserName
    if (-not $person) { $person = [Security.Principal.WindowsIdentity]::GetCurrent().Name }
    $sid = (New-Object Security.Principal.NTAccount $person).Translate([Security.Principal.SecurityIdentifier]).Value
    $username = $person.Split('\')[-1]
    if ((Get-LocalUser -SID $sid -ErrorAction SilentlyContinue).PrincipalSource -eq 'MicrosoftAccount') {
        $email = Get-ChildItem "Registry::HKEY_USERS\$sid\Software\Microsoft\IdentityCRL\UserExtendedProperties" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty PSChildName
        if ($email -match '^[^@\s|]+@[^@\s|]+$') { $username = $email }
    }
    $text = 'PCHUB2', $env:COMPUTERNAME, $address, $adapter.MacAddress.Replace('-', ''), $print, $username -join '|'
    # Too long for the code, so it is typed on the phone instead.
    if ([Text.Encoding]::UTF8.GetByteCount($text) -gt 134) { $text = $text.Substring(0, $text.LastIndexOf('|') + 1) }
    Add-Type -TypeDefinition $packed['qr.cs']
    Add-Type -AssemblyName System.Windows.Forms, System.Drawing
    $cells = [PcHubQr]::Make($text); $cell = 12; $edge = 4 * $cell; $side = 41 * $cell + 2 * $edge
    $picture = New-Object Drawing.Bitmap $side, $side
    $pen = [Drawing.Graphics]::FromImage($picture); $pen.Clear([Drawing.Color]::White)
    for ($y = 0; $y -lt 41; $y++) { for ($x = 0; $x -lt 41; $x++) { if ($cells[$y, $x]) { $pen.FillRectangle([Drawing.Brushes]::Black, $edge + $x * $cell, $edge + $y * $cell, $cell, $cell) } } }
    $window = New-Object Windows.Forms.Form -Property @{ Text = "Scan with PC Hub: $env:COMPUTERNAME"; ClientSize = "$side, $side"; StartPosition = 'CenterScreen'; TopMost = $true; FormBorderStyle = 'FixedDialog'; MaximizeBox = $false }
    $window.Controls.Add((New-Object Windows.Forms.PictureBox -Property @{ Image = $picture; Dock = 'Fill' }))
    [void]$window.ShowDialog()
    'DONE: this PC is ready. Run this again to show the QR code again.'
} catch { "FAILED: $($_.Exception.Message)"; $_.ScriptStackTrace }
finally { Stop-Transcript | Out-Null }
