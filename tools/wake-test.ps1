# Tests waking a PC after a full shutdown. Start this, then have someone shut the PC down at the PC.
#   .\tools\wake-test.ps1 -Address <ip> -Mac <aa-bb-cc-dd-ee-ff>
param([Parameter(Mandatory)][string]$Address, [Parameter(Mandatory)][string]$Mac, [int]$WaitMinutes = 30, [int]$OffSeconds = 60)
$ErrorActionPreference = 'Stop'
function Test-Pc {
    if ((New-Object Net.NetworkInformation.Ping).Send($Address, 800).Status -eq 'Success') { return $true }
    $c = New-Object Net.Sockets.TcpClient
    try { $c.ConnectAsync($Address, 3389).Wait(800) -and $c.Connected } catch { $false } finally { $c.Dispose() }
}
function Send-Wake {
    $macBytes = [byte[]]($Mac -split '[-:]' | ForEach-Object { [Convert]::ToByte($_, 16) })
    $packet = [byte[]](,0xFF * 6 + $macBytes * 16)
    # Send from the adapter on the PC's own network, or a VPN adapter might take the broadcast.
    $prefix = $Address -replace '\.\d+$', ''
    $local = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object IPAddress -like "$prefix.*" | Select-Object -First 1).IPAddress
    $udp = New-Object Net.Sockets.UdpClient (New-Object Net.IPEndPoint ([Net.IPAddress]::Parse($local), 0))
    $udp.EnableBroadcast = $true
    foreach ($to in "$prefix.255", '255.255.255.255') { foreach ($port in 9, 7) { [void]$udp.Send($packet, $packet.Length, $to, $port) } }
    $udp.Dispose()
    "$(Get-Date -Format T) Wake packet sent ($($packet.Length) bytes)"
}
if (-not (Test-Pc)) { throw 'The PC is not answering, so there is nothing to test. Is it on?' }
"$(Get-Date -Format T) The PC is on. Waiting for it to be shut down."
$deadline = (Get-Date).AddMinutes($WaitMinutes); $offSince = $null
while ($true) {
    if ((Get-Date) -gt $deadline) { 'RESULT: not shut down in time. No wake packet was sent.'; exit 2 }
    if (Test-Pc) { $offSince = $null } elseif (-not $offSince) { $offSince = Get-Date; "$(Get-Date -Format T) Stopped answering" }
    elseif (((Get-Date) - $offSince).TotalSeconds -ge $OffSeconds) { break }
    Start-Sleep -Seconds 1
}
"$(Get-Date -Format T) Silent for $OffSeconds seconds, so treating it as off"
$sent = Get-Date
for ($try = 1; $try -le 4; $try++) {
    Send-Wake
    $until = (Get-Date).AddSeconds(45)
    while ((Get-Date) -lt $until) {
        if (Test-Pc) { "RESULT: awake $([int]((Get-Date) - $sent).TotalSeconds) seconds after the first packet"; exit 0 }
        Start-Sleep -Seconds 1
    }
}
'RESULT: did not wake within 3 minutes'; exit 1
