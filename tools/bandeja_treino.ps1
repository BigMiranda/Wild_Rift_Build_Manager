# Ícone na bandeja do Windows para a rotina diária (tools/rotina_diaria.ps1) e o treino das IAs (Admin › Campanhas):
# mostra o que está rodando e deixa pausar ou encerrar sem abrir o app.
#
# - Verde: trabalhando (a dica diz em quê). Cinza: o backend está no ar, sem trabalhar. Vermelho: o backend não responde.
# - Um aviso aparece quando o trabalho começa.
# - Menu (botão direito): abrir as campanhas, pausar agora (a rotina inteira, até retomar ou ligar o computador de novo),
#   parar após a IA atual, retomar, e "Encerrar o trabalho e desligar o backend" (pausa, espera parar e fecha o backend
#   do checkout que escuta na porta).
#
# tools/rotina_diaria.ps1 abre este ícone sempre que começa; só uma cópia roda por vez.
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
$log = Join-Path $root 'backend\data\logs\rotina-diaria.log'
$routineDir = Join-Path $root 'backend\data\rotina'
$pauseFile = Join-Path $routineDir 'pausada'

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
$tray.Text = 'Rotina diária'
$tray.Visible = $true

$menu = New-Object System.Windows.Forms.ContextMenuStrip
$status = $menu.Items.Add('...')
$status.Enabled = $false
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$open = $menu.Items.Add('Abrir as campanhas')
$pause = $menu.Items.Add('Pausar agora')
$after = $menu.Items.Add('Parar após a IA atual')
$resume = $menu.Items.Add('Retomar')
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$shutdown = $menu.Items.Add('Encerrar o trabalho e desligar o backend')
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

# the daily routine's state, or null when it is not running (it writes every few seconds; a long step, a few minutes)
function Get-Routine {
    try {
        $f = Join-Path $routineDir 'estado.json'
        $o = ConvertFrom-Json ([IO.File]::ReadAllText($f))
        if ($o.situacao -eq 'parada' -or (Get-Item $f).LastWriteTime -lt (Get-Date).AddMinutes(-10)) { return $null }
        return $o
    } catch {
        return $null
    }
}

# holds the routine (it stops its jobs within seconds) and the training
function Suspend-Work {
    New-Item -ItemType Directory -Force $routineDir | Out-Null
    [IO.File]::WriteAllText($pauseFile, 'pausada pelo ícone')
    Write-Log 'pausar'
    $s = Get-State
    if ($s -and $s.running) { Send-Command 'pause' } else { Update-Tray }
}

# the routine goes on by itself; without it, only the training does
function Resume-Work {
    Remove-Item $pauseFile -ErrorAction SilentlyContinue
    Write-Log 'retomar'
    if ($null -eq (Get-Routine)) { Send-Command 'start' } else { Update-Tray }
}

function Send-Command([string]$path) {
    try {
        Invoke-RestMethod -Method Post -Uri "$api/$path" -TimeoutSec 15 | Out-Null
        Write-Log "pedido $path"
    } catch {
        [System.Windows.Forms.MessageBox]::Show("O pedido falhou: $($_.Exception.Message)", 'Wild Rift Build Manager') | Out-Null
    }
    Update-Tray
}

function Update-Tray {
    $s = Get-State
    $script:state = $s
    $r = Get-Routine
    $paused = $r -and (Test-Path $pauseFile)
    if ($null -eq $s) {
        $tray.Icon = $icons.fora
        $text = "Backend fora do ar (porta $Porta)"
    } elseif ($s.running) {
        $tray.Icon = $icons.rodando
        $gen = if ($s.generations) { " $($s.generation)/$($s.generations)" } else { '' }
        $text = "Treinando $($s.currentOwner)$gen"
        if ($s.stopAfterCurrent) { $text += ' (para após o atual)' }
    } elseif ($r -and $r.situacao -eq 'trabalhando' -and -not $paused) {
        $tray.Icon = $icons.rodando
        $text = $r.texto
    } elseif ($paused) {
        $tray.Icon = $icons.parado
        $text = 'Pausada'
    } elseif ($r) {
        $tray.Icon = $icons.parado
        $text = $r.texto
    } else {
        $tray.Icon = $icons.parado
        $pending = @($s.rows | Where-Object { $_.status -eq 'pendente' -or $_.status -eq 'pausado' }).Count
        $text = "Treino parado ($pending na fila)"
    }
    $status.Text = $text
    # the tooltip holds at most 63 characters
    $tip = "Wild Rift: $text"
    $tray.Text = if ($tip.Length -gt 63) { $tip.Substring(0, 63) } else { $tip }
    $training = ($null -ne $s) -and $s.running
    $running = $training -or (($null -ne $s) -and $r -and $r.situacao -eq 'trabalhando' -and -not $paused)
    $pause.Enabled = $running
    $after.Enabled = $training -and -not $s.stopAfterCurrent
    $resume.Enabled = ($null -ne $s) -and -not $running
    $shutdown.Enabled = $null -ne $s
    if ($running -and -not $script:wasRunning) {
        $tray.ShowBalloonTip(8000, 'Melhorando as simulações', "$text. Botão direito no ícone para pausar ou encerrar.", 'Info')
    }
    $script:wasRunning = $running
}

function Stop-Backend {
    $answer = [System.Windows.Forms.MessageBox]::Show(
        "Pausar o trabalho (o que estava no meio volta para a fila) e desligar o backend da porta $Porta?",
        'Wild Rift Build Manager', 'YesNo', 'Question')
    if ($answer -ne 'Yes') { return }
    New-Item -ItemType Directory -Force $routineDir | Out-Null
    [IO.File]::WriteAllText($pauseFile, 'encerrada pelo ícone')
    $s = Get-State
    if ($s -and $s.running) { try { Invoke-RestMethod -Method Post -Uri "$api/pause" -TimeoutSec 15 | Out-Null } catch { } }
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Seconds 2
        $s = Get-State
        $r = Get-Routine
    } while ($s -and ($s.running -or ($r -and $r.situacao -eq 'trabalhando')) -and (Get-Date) -lt $deadline)
    $conn = Get-NetTCPConnection -LocalPort $Porta -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $conn) {
        Write-Log 'encerrar: nada escutando na porta'
        Update-Tray
        return
    }
    $proc = Get-CimInstance Win32_Process -Filter "ProcessId=$($conn.OwningProcess)"
    # only the app's backend (its classes on the command line, from this checkout or a worktree), never another program
    if (-not $proc -or -not $proc.CommandLine -or -not $proc.CommandLine.ToLower().Contains('backend\target\classes')) {
        [System.Windows.Forms.MessageBox]::Show("O processo na porta $Porta não é o backend do app; nada foi fechado.", 'Wild Rift Build Manager') | Out-Null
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
$pause.add_Click({ Suspend-Work })
$after.add_Click({ Send-Command 'stop-after-current' })
$resume.add_Click({ Resume-Work })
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
        $tray.ShowBalloonTip(5000, 'Wild Rift Build Manager', $status.Text, 'Info')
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
