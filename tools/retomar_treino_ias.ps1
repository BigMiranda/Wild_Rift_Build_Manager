# Retoma o treino das IAs (Admin › Campanhas) quando o computador liga, fora do horário das 21h às 6h.
#
# Roda pelo Agendador de Tarefas (tools/agendar_retomada_treino.ps1): ao entrar no Windows e todo dia às 6h.
# - Fora da janela (antes das 6h ou a partir das 21h), não faz nada.
# - Se o backend não responde na porta, sobe o backend do checkout (mvnw spring-boot:run), escondido, com o log em
#   backend/data/logs/backend-treino.log, e espera ele responder.
# - Então pede "Retomar" à fila (POST /api/ai-campaign/start: as linhas pausadas voltam para a fila e o trabalho segue).
# - Depois abre o ícone da bandeja (tools/bandeja_treino.ps1): mostra o treino rodando e deixa pausar ou encerrar.
# Cada passo vai para backend/data/logs/retomar-treino.log.
param(
    [int]$Inicio = 6,
    [int]$Fim = 21,
    [int]$Porta = 8080,
    [int]$EsperaMinutos = 10,
    [switch]$Forcar
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'backend'
$logs = Join-Path $backend 'data\logs'
New-Item -ItemType Directory -Force $logs | Out-Null
$log = Join-Path $logs 'retomar-treino.log'
$api = "http://localhost:$Porta/api/ai-campaign"

function Write-Log([string]$text) {
    Add-Content -Path $log -Value ("{0:yyyy-MM-dd HH:mm:ss}  {1}" -f (Get-Date), $text) -Encoding UTF8
}

function Test-Backend {
    try {
        Invoke-RestMethod -Uri $api -TimeoutSec 15 | Out-Null
        return $true
    } catch {
        return $false
    }
}

$hour = (Get-Date).Hour
if (-not $Forcar -and ($hour -lt $Inicio -or $hour -ge $Fim)) {
    Write-Log "fora da janela ($Inicio h - $Fim h): nada feito"
    exit 0
}

if (-not (Test-Backend)) {
    $busy = Get-NetTCPConnection -LocalPort $Porta -State Listen -ErrorAction SilentlyContinue
    if ($busy) {
        # something holds the port but the API does not answer: leave it to the user
        Write-Log "a porta $Porta está ocupada (PID $($busy[0].OwningProcess)) e a API não responde: nada feito"
        exit 1
    }
    Write-Log "subindo o backend na porta $Porta"
    $out = Join-Path $logs 'backend-treino.log'
    Start-Process -FilePath 'cmd.exe' -WorkingDirectory $backend -WindowStyle Hidden `
        -ArgumentList '/c', "set SERVER_PORT=$Porta&& .\mvnw.cmd spring-boot:run > `"$out`" 2>&1"
    $deadline = (Get-Date).AddMinutes($EsperaMinutos)
    while (-not (Test-Backend)) {
        if ((Get-Date) -gt $deadline) {
            Write-Log "o backend não respondeu em $EsperaMinutos min (veja $out)"
            exit 1
        }
        Start-Sleep -Seconds 10
    }
    Write-Log "backend no ar"
}

try {
    Invoke-RestMethod -Method Post -Uri "$api/start" -TimeoutSec 30 | Out-Null
    $rows = Invoke-RestMethod -Uri $api -TimeoutSec 30
    Write-Log "treino retomado (rodando: $($rows.running); $(@($rows.rows | Where-Object { $_.status -eq 'pendente' }).Count) na fila)"
} catch {
    Write-Log "o pedido de retomar falhou: $($_.Exception.Message)"
    exit 1
}

# the tray icon: shows the training and stops it (one copy only; it exits by itself when one is open)
Start-Process -FilePath 'powershell.exe' -WindowStyle Hidden `
    -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-STA', '-WindowStyle', 'Hidden', '-File', "`"$(Join-Path $PSScriptRoot 'bandeja_treino.ps1')`"", '-Porta', $Porta
