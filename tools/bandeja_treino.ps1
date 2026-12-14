# Ícone na bandeja do Windows para o treino das IAs (Admin › Campanhas): mostra se a fila está rodando e deixa
# pausar ou encerrar o treino sem abrir o app.
#
# - Verde: treinando (a dica diz quem e a geração). Cinza: o backend está no ar, sem treinar. Vermelho: o backend
#   não responde.
# - Um aviso aparece quando o treino começa.
# - Menu (botão direito): abrir as campanhas, pausar agora, parar após o atual, retomar, e "Encerrar o treino e
#   desligar o backend" (pausa, espera o atual voltar à fila e fecha o backend do checkout que escuta na porta).
#
# tools/retomar_treino_ias.ps1 abre este ícone sempre que retoma o treino; só uma cópia roda por vez.
param([int]$Porta = 8080)

$ErrorActionPreference = 'Stop'
$created = $false
$mutex = New-Object System.Threading.Mutex($true, 'Local\WRBM-bandeja-treino', [ref]$created)
if (-not $created) {
    exit 0
}

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$api = "http://localhost:$Porta/api/ai-campaign"
$log = Join-Path $root 'backend\data\logs\retomar-treino.log'

function Write-Log([string]$text) {
    try {
        Add-Content -Path $log -Value ("{0:yyyy-MM-dd HH:mm:ss}  bandeja: {1}" -f (Get-Date), $text) -Encoding UTF8
    } catch { }
}

function New-DotIcon([System.Drawing.Color]$color) {
    $bmp = New-Object System.Drawing.Bitmap 16, 16
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.Clear([System.Drawing.Color]::Transparent)
    $brush = New-Object System.Drawing.SolidBrush $color
    $g.FillEllipse($brush, 1, 1, 14, 14)
    $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(200, 20, 20, 20)), 1
    $g.DrawEllipse($pen, 1, 1, 14, 14)
    $g.Dispose()
    return [System.Drawing.Icon]::FromHandle($bmp.GetHicon())
}

$icons = @{
    rodando = New-DotIcon ([System.Drawing.Color]::FromArgb(76, 196, 122))
    parado  = New-DotIcon ([System.Drawing.Color]::FromArgb(150, 150, 150))
    fora    = New-DotIcon ([System.Drawing.Color]::FromArgb(214, 72, 72))
}

$tray = New-Object System.Windows.Forms.NotifyIcon
$tray.Icon = $icons.fora
$tray.Text = 'Treino das IAs'
$tray.Visible = $true

$menu = New-Object System.Windows.Forms.ContextMenuStrip
$status = $menu.Items.Add('...')
$status.Enabled = $false
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$open = $menu.Items.Add('Abrir as campanhas')
$pause = $menu.Items.Add('Pausar agora')
$after = $menu.Items.Add('Parar após o atual')
$resume = $menu.Items.Add('Retomar o treino')
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$shutdown = $menu.Items.Add('Encerrar o treino e desligar o backend')
$quit = $menu.Items.Add('Fechar este ícone')
$tray.ContextMenuStrip = $menu

$script:state = $null
$script:wasRunning = $false

function Get-State {
    try {
        return Invoke-RestMethod -Uri $api -TimeoutSec 5
    } catch {
        return $null
    }
}

function Send-Command([string]$path) {
    try {
        Invoke-RestMethod -Method Post -Uri "$api/$path" -TimeoutSec 15 | Out-Null
        Write-Log "pedido $path"
    } catch {
        [System.Windows.Forms.MessageBox]::Show("O pedido falhou: $($_.Exception.Message)", 'Treino das IAs') | Out-Null
    }
    Update-Tray
}

function Update-Tray {
    $s = Get-State
    $script:state = $s
    if ($null -eq $s) {
        $tray.Icon = $icons.fora
        $text = "Backend fora do ar (porta $Porta)"
    } elseif ($s.running) {
        $tray.Icon = $icons.rodando
        $gen = if ($s.generations) { " $($s.generation)/$($s.generations)" } else { '' }
        $text = "Treinando $($s.currentOwner)$gen"
        if ($s.stopAfterCurrent) { $text += ' (para após o atual)' }
    } else {
        $tray.Icon = $icons.parado
        $pending = @($s.rows | Where-Object { $_.status -eq 'pendente' -or $_.status -eq 'pausado' }).Count
        $text = "Treino parado ($pending na fila)"
    }
    $status.Text = $text
    # the tooltip holds at most 63 characters
    $tip = "IAs: $text"
    $tray.Text = if ($tip.Length -gt 63) { $tip.Substring(0, 63) } else { $tip }
    $running = ($null -ne $s) -and $s.running
    $pause.Enabled = $running
    $after.Enabled = $running -and -not $s.stopAfterCurrent
    $resume.Enabled = ($null -ne $s) -and -not $running
    $shutdown.Enabled = $null -ne $s
    if ($running -and -not $script:wasRunning) {
        $tray.ShowBalloonTip(8000, 'Treino das IAs rodando', "$text. Botão direito no ícone para pausar ou encerrar.", 'Info')
    }
    $script:wasRunning = $running
}

function Stop-Backend {
    $answer = [System.Windows.Forms.MessageBox]::Show(
        "Pausar o treino (o atual volta para a fila) e desligar o backend da porta $Porta?",
        'Treino das IAs', 'YesNo', 'Question')
    if ($answer -ne 'Yes') { return }
    try { Invoke-RestMethod -Method Post -Uri "$api/pause" -TimeoutSec 15 | Out-Null } catch { }
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Seconds 2
        $s = Get-State
    } while ($s -and $s.running -and (Get-Date) -lt $deadline)
    $conn = Get-NetTCPConnection -LocalPort $Porta -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $conn) {
        Write-Log 'encerrar: nada escutando na porta'
        Update-Tray
        return
    }
    $proc = Get-CimInstance Win32_Process -Filter "ProcessId=$($conn.OwningProcess)"
    # only the app's backend (its classes on the command line, from this checkout or a worktree), never another program
    if (-not $proc -or -not $proc.CommandLine -or -not $proc.CommandLine.ToLower().Contains('backend\target\classes')) {
        [System.Windows.Forms.MessageBox]::Show("O processo na porta $Porta não é o backend do app; nada foi fechado.", 'Treino das IAs') | Out-Null
        return
    }
    $parent = Get-CimInstance Win32_Process -Filter "ProcessId=$($proc.ParentProcessId)" -ErrorAction SilentlyContinue
    Stop-Process -Id $proc.ProcessId -Force
    Write-Log "encerrar: backend (PID $($proc.ProcessId)) desligado"
    # the Maven that started it (spring-boot:run) ends with it; close it too if it lingers
    if ($parent -and $parent.CommandLine -and $parent.CommandLine.ToLower().Contains('maven')) {
        Start-Sleep -Seconds 2
        Stop-Process -Id $parent.ProcessId -Force -ErrorAction SilentlyContinue
    }
    Update-Tray
}

$open.add_Click({ Start-Process "http://localhost:$Porta/#/admin/campanhas" })
$pause.add_Click({ Send-Command 'pause' })
$after.add_Click({ Send-Command 'stop-after-current' })
$resume.add_Click({ Send-Command 'start' })
$shutdown.add_Click({ Stop-Backend })
$quit.add_Click({
    $timer.Stop()
    $tray.Visible = $false
    [System.Windows.Forms.Application]::Exit()
})
$tray.add_MouseClick({
    param($sender, $e)
    if ($e.Button -eq 'Left') {
        Update-Tray
        $tray.ShowBalloonTip(5000, 'Treino das IAs', $status.Text, 'Info')
    }
})

$timer = New-Object System.Windows.Forms.Timer
$timer.Interval = 15000
$timer.add_Tick({ Update-Tray })
$timer.Start()
Update-Tray
Write-Log 'ícone aberto'
[System.Windows.Forms.Application]::Run()
$tray.Dispose()
$mutex.ReleaseMutex()
