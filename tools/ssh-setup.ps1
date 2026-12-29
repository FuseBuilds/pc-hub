# Turns on Windows' SSH server so that one key can run one fixed command and nothing else.
# Run as administrator.
#   .\tools\ssh-setup.ps1 -PublicKeyFile <key.pub>    set up, with a harmless stand-in command
#   .\tools\ssh-setup.ps1 -Remove                     undo everything
param([string]$PublicKeyFile, [string]$Command = 'C:\Windows\System32\whoami.exe /user /priv', [switch]$Remove)
$ErrorActionPreference = 'Stop'
$log = Join-Path $PSScriptRoot '..\local\ssh-setup.log'
Start-Transcript -Path $log -Force | Out-Null
try {
    $me = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
    if (-not $me.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) { throw 'Run this as administrator.' }
    $account = 'pchub'; $rule = 'PCHub-SSH'; $block = 'PCHub-SSH-Block'; $mark = '# Written by PC Hub'
    $ssh = "$env:ProgramData\ssh"; $config = "$ssh\sshd_config"; $keys = "$ssh\pchub_authorized_keys"
    $capability = 'OpenSSH.Server~~~~0.0.1.0'

    if ((Test-Path $config) -and (Get-Content $config -TotalCount 1) -ne $mark) { throw 'This PC already has its own SSH server settings. Nothing was changed.' }

    if ($Remove) {
        Stop-Service sshd -Force -ErrorAction SilentlyContinue
        Remove-NetFirewallRule -Name $rule, $block -ErrorAction SilentlyContinue
        if (Get-LocalUser $account -ErrorAction SilentlyContinue) { Remove-LocalUser $account }
        Remove-Item -LiteralPath $keys, $config -Force -ErrorAction SilentlyContinue
        if (Test-Path "$env:ProgramFiles\OpenSSH\sshd.exe") { winget uninstall --id Microsoft.OpenSSH.Preview -e --silent --disable-interactivity }
        else { Remove-WindowsCapability -Online -Name $capability | Out-Null }
        'DONE: SSH server, account and firewall rule removed.'
        return
    }

    $publicKey = (Get-Content $PublicKeyFile -Raw).Trim()
    if ($publicKey -notmatch '^ssh-ed25519 [A-Za-z0-9+/=]+( [\w@.-]+)?$') { throw 'That is not an ed25519 public key.' }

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
    Get-Service sshd | Format-Table Name, Status, StartType -AutoSize | Out-String
    'DONE: ready to test.'
} catch { "FAILED: $($_.Exception.Message)"; $_.ScriptStackTrace }
finally { Stop-Transcript | Out-Null }
