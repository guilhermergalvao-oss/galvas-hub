# ============================================================
#  Galvas Hub - ajudante do notebook (Windows)
#  Fica rodando escondido. Quando o celular conecta:
#   - pelo cabo USB  -> liga a porta via adb e abre o Hub
#   - pelo Wi-Fi     -> ouve o aviso do celular e abre o Hub
#  O Hub abre como uma janela de app (Edge em modo app).
# ============================================================
$ErrorActionPreference = 'SilentlyContinue'
$Port = 8765
$BeaconPort = 8766
$HubProfile = Join-Path $env:APPDATA 'GalvasHub\janela'

function Find-Adb {
    $roots = @((Join-Path $env:LOCALAPPDATA 'Android\Sdk'), $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT) | Where-Object { $_ }
    $c = $roots | ForEach-Object { Join-Path $_ 'platform-tools\adb.exe' } | Where-Object { Test-Path $_ }
    if ($c) { return @($c)[0] }
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Find-Edge {
    $c = @(
        "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe",
        "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe"
    ) | Where-Object { Test-Path $_ }
    if ($c) { return @($c)[0] }
    return $null
}

# A janela do Hub já está aberta?
function Hub-WindowOpen {
    $p = Get-CimInstance Win32_Process -Filter "Name='msedge.exe'" |
        Where-Object { $_.CommandLine -like '*GalvasHub\janela*' }
    return [bool]$p
}

function Open-Hub([string]$url) {
    if (Hub-WindowOpen) { return }
    $edge = Find-Edge
    if ($edge) {
        Start-Process $edge "--app=$url --user-data-dir=`"$HubProfile`" --window-size=1366,860 --no-first-run"
    } else {
        Start-Process $url
    }
}

function Hub-Alive([string]$base) {
    try {
        $r = Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 "$base/api/ping"
        return ($r.Content -like '*"hub"*')
    } catch { return $false }
}

$DataDir = Join-Path $env:APPDATA 'GalvasHub'
$PinFile = Join-Path $DataDir 'pin.txt'
$WallFile = Join-Path $DataDir 'fundo-versao.txt'

# Avisa o celular o endereço físico (MAC) deste notebook, para o botão "Ligar notebook" do app.
# Pelo cabo, o celular devolve o PIN: o ajudante guarda para também funcionar pelo Wi-Fi.
function Report-Pc([string]$base) {
    try {
        $macs = (Get-NetAdapter -Physical -ErrorAction Stop | Where-Object { $_.MacAddress } | ForEach-Object { $_.MacAddress }) -join ','
        $body = @{ macs = $macs; name = $env:COMPUTERNAME } | ConvertTo-Json -Compress
        $r = Invoke-RestMethod -TimeoutSec 3 -Method Post -ContentType 'application/json' -Body $body "$base/api/pc"
        if ($r.pin) { Set-Content -Path $PinFile -Value $r.pin -NoNewline }
    } catch { }
}

Add-Type -Namespace GalvasHub -Name Win -MemberDefinition @'
[DllImport("user32.dll", CharSet = CharSet.Unicode)]
public static extern int SystemParametersInfo(int uAction, int uParam, string lpvParam, int fuWinIni);
'@

# Papel de parede escolhido no celular -> vira o papel de parede do Windows.
$script:nextWallCheck = Get-Date
function Sync-Wall([string]$base) {
    if ((Get-Date) -lt $script:nextWallCheck) { return }
    $script:nextWallCheck = (Get-Date).AddSeconds(5)
    try {
        $pin = if (Test-Path $PinFile) { (Get-Content $PinFile -Raw).Trim() } else { '' }
        $st = Invoke-RestMethod -TimeoutSec 3 -Headers @{ 'X-Hub-Pin' = $pin } "$base/api/state"
        $v = [string]$st.wall
        if (-not $v -or $v -eq '0') { return }
        $last = if (Test-Path $WallFile) { (Get-Content $WallFile -Raw).Trim() } else { '' }
        if ($v -eq $last) { return }
        $img = Join-Path $DataDir "fundo-$v.jpg"
        Invoke-WebRequest -UseBasicParsing -TimeoutSec 15 -Headers @{ 'X-Hub-Pin' = $pin } -OutFile $img "$base/api/wallpaper"
        if ((Get-Item $img).Length -gt 1000) {
            # 20 = mudar papel de parede; 3 = salvar e avisar o Windows
            [GalvasHub.Win]::SystemParametersInfo(20, 0, $img, 3) | Out-Null
            Set-Content -Path $WallFile -Value $v -NoNewline
            Get-ChildItem $DataDir -Filter 'fundo-*.jpg' | Where-Object { $_.FullName -ne $img } | Remove-Item -Force
        }
    } catch { }
}

$adb = Find-Adb
$udp = New-Object System.Net.Sockets.UdpClient
$udp.Client.SetSocketOption([System.Net.Sockets.SocketOptionLevel]::Socket, [System.Net.Sockets.SocketOptionName]::ReuseAddress, $true)
$udp.Client.Bind((New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, $BeaconPort)))
$udp.Client.ReceiveTimeout = 1500

$usbWasOn = $false
$wifiSeen = @{}   # ip -> hora do último aviso

while ($true) {
    # ---------- cabo USB ----------
    $usbOn = $false
    if ($adb) {
        # lista os aparelhos; com o emulador aberto junto, o adb precisa saber qual usar.
        # Prefere o celular de verdade; se o Hub não responder nele, tenta os outros (emulador).
        $serials = @((& $adb devices) | Select-String "`tdevice$" | ForEach-Object { ($_.Line -split "`t")[0] })
        $serials = @($serials | Where-Object { $_ -notlike 'emulator-*' }) + @($serials | Where-Object { $_ -like 'emulator-*' })
        foreach ($sn in $serials) {
            & $adb -s $sn forward "tcp:$Port" "tcp:$Port" | Out-Null
            if (Hub-Alive "http://127.0.0.1:$Port") { $usbOn = $true; break }
        }
    }
    if ($usbOn -and -not $usbWasOn) { Open-Hub "http://127.0.0.1:$Port"; Report-Pc "http://127.0.0.1:$Port" }
    if ($usbOn) { Sync-Wall "http://127.0.0.1:$Port" }
    $usbWasOn = $usbOn

    # ---------- Wi-Fi ----------
    try {
        $ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
        $bytes = $udp.Receive([ref]$ep)
        $msg = [Text.Encoding]::UTF8.GetString($bytes)
        if ($msg.StartsWith('GALVASHUB|')) {
            $parts = $msg.Split('|')
            $ip = $parts[1]; $p = $parts[2]
            $isNew = -not $wifiSeen.ContainsKey($ip) -or ((Get-Date) - $wifiSeen[$ip]).TotalSeconds -gt 20
            $wifiSeen[$ip] = Get-Date
            if ($isNew) { Report-Pc "http://${ip}:$p" }
            if (-not $usbOn) { Sync-Wall "http://${ip}:$p" }
            if ($isNew -and -not $usbOn) { Open-Hub "http://${ip}:$p" }
        }
    } catch { }

    Start-Sleep -Milliseconds 500
}
