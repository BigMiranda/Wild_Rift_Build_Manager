# Rotina diária: com o computador ligado entre as 6h e as 20h, deixa os recursos do app trabalhando para melhorar as
# simulações, e para tudo às 20h. O que foi feito fica guardado: no dia seguinte continua de onde parou.
#
# Roda pelo Agendador de Tarefas (tools/agendar_rotina_diaria.ps1): ao entrar no Windows, às 6h e às 20h (a das 20h só
# garante a parada se a rotina do dia tiver caído).
#
# Os trabalhos, nesta ordem (cada um só recomeça quando os dados do jogo mudam: ficha, item, runa, feitiço, objetivo,
# ou quando as regras da luta mudam):
#   remedir     mede de novo as IAs em uso quando as regras da luta mudam (seed/regras_luta.yml); não treina
#   ias         treina só as IAs que ficaram velhas; a nova só entra se vencer a validação (Admin › Campanhas)
#   perfis      as lutas dos perfis de ameaça de todos os campeões
#   respostas   as respostas medidas a cada perfil (no fim reescreve seed/respostas_<patch>.yml)
#   tabelas     os confrontos por rota do draft e a calibração dele na partida inteira
#   calibracao  o simulador contra as partidas reais (conjunto de ajuste; o de teste nunca roda aqui)
#   partidas    partidas simuladas em lotes; a cada tantas, ajusta a probabilidade de vitória e reaprende (até o teto)
# Ao lado deles, com poucos núcleos: o impacto dos itens nas partidas reais (itens).
#
# Pausar: pelo ícone da bandeja ou pelo treino no app; fica pausada até retomar ou até o computador ligar de novo.
# O backend fica com prioridade baixa durante o trabalho, e o computador não suspende sozinho enquanto há trabalho.
# Estado em backend/data/rotina/estado.json; cada passo em backend/data/logs/rotina-diaria.log.
param(
    [string]$Inicio = '06:00',
    [string]$Fim = '20:00',
    [int]$Porta = 8080,
    [int]$FolgaMinutos = 10,
    [int]$EsperaMinutos = 10,
    [int]$Lote = 60,
    [int]$AjustarACada = 1000,
    [int]$TetoPartidas = 6000,
    [string]$Dados,
    [string[]]$So,
    [int]$Passo = 15,
    [switch]$SemSubir,
    [switch]$SemBandeja
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'backend'
if (-not $Dados) { $Dados = Join-Path $backend 'data\rotina' }
$logs = Join-Path $backend 'data\logs'
New-Item -ItemType Directory -Force $Dados, $logs | Out-Null
$log = if ($SemSubir) { Join-Path $Dados 'rotina-diaria.log' } else { Join-Path $logs 'rotina-diaria.log' }
$stateFile = Join-Path $Dados 'estado.json'
$pauseFile = Join-Path $Dados 'pausada'
$api = "http://localhost:$Porta/api"
$today = (Get-Date).Date
$start = $today.Add([TimeSpan]::Parse($Inicio))
$end = $today.Add([TimeSpan]::Parse($Fim))

function Write-Log([string]$text) {
    Add-Content -Path $log -Value ("{0:yyyy-MM-dd HH:mm:ss}  {1}" -f (Get-Date), $text) -Encoding UTF8
}

# the API answers in UTF-8 without saying so: Windows PowerShell would read the accents wrong
function Invoke-Api([string]$method, [string]$path, $body, [int]$timeout = 60) {
    $a = @{ Method = $method; Uri = "$api/$path"; TimeoutSec = $timeout; UseBasicParsing = $true }
    if ($null -ne $body) {
        $a.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json $body -Depth 6 -Compress))
        $a.ContentType = 'application/json'
    }
    $r = Invoke-WebRequest @a
    $text = [Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())
    if ($text) { return ConvertFrom-Json $text }
}

function Test-Backend {
    try { Invoke-Api GET 'ai-campaign' $null 20 | Out-Null; return $true } catch { return $false }
}

function Get-BackendPid {
    $c = Get-NetTCPConnection -LocalPort $Porta -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($c) { return [int]$c.OwningProcess }
    return 0
}

function Set-Priority([string]$class) {
    try { (Get-Process -Id (Get-BackendPid)).PriorityClass = $class } catch { }
}

# ---------------------------------------------------------------- what is kept between days

$state = @{ feitos = @{}; itensComecado = ''; partidasBase = -1; partidasAjuste = 0; passadasIas = 0; passadasDe = '' }
if (Test-Path $stateFile) {
    try {
        $old = ConvertFrom-Json ([IO.File]::ReadAllText($stateFile))
        foreach ($k in @('itensComecado', 'partidasBase', 'partidasAjuste', 'passadasIas', 'passadasDe')) {
            if ($null -ne $old.$k) { $state[$k] = $old.$k }
        }
        if ($old.feitos) { $old.feitos.PSObject.Properties | ForEach-Object { $state.feitos[$_.Name] = $_.Value } }
    } catch { Write-Log "estado.json ilegível, começando do zero: $($_.Exception.Message)" }
}

function Save-State([string]$situation, [string]$text) {
    $o = $state.Clone()
    $o.situacao = $situation      # trabalhando | pausada | esperando | parada
    $o.texto = $text
    $o.visto = (Get-Date).ToString('s')
    $tmp = "$stateFile.tmp"
    [IO.File]::WriteAllText($tmp, (ConvertTo-Json $o -Depth 5))
    Move-Item -Force $tmp $stateFile
}

# the game data the running backend uses: when it changes, what was measured with it is measured again
function Get-DataHash {
    $dir = Join-Path $backend 'target\classes\seed'
    $names = 'kits', 'campeoes', 'combate', 'loja', 'efeitos_itens', 'runas', 'feiticos', 'objetivos', 'mapa', 'macro', 'regras_loja', 'regras_luta'
    $all = Get-ChildItem $dir -Filter '*.yml' | Where-Object { $_.BaseName -replace '_\d+_\d+[a-z]?$', '' -in $names } | Sort-Object Name
    $text = ($all | ForEach-Object { $_.Name + (Get-FileHash $_.FullName -Algorithm SHA256).Hash }) -join '|'
    $sha = [Security.Cryptography.SHA256]::Create()
    return ([BitConverter]::ToString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($text))) -replace '-', '').Substring(0, 12)
}

# ---------------------------------------------------------------- the jobs

$script:job = $null          # the job on the way: @{ name; id; text }
$script:items = $false       # the items' impact running at the side
$script:failed = @{}         # jobs that failed today are left for the next start

function Get-MinutesLeft { return ($end - (Get-Date)).TotalMinutes }

function Set-Done([string]$name) {
    $state.feitos[$name] = $hash
    Write-Log "$name`: pronto"
}

function Test-Wanted([string]$name) {
    return (-not $So -or $So -contains $name) -and -not $script:failed[$name] -and $state.feitos[$name] -ne $hash
}

$lanes = 'Barão', 'Selva', 'Meio', 'Dragão', 'Suporte'

# Rodada 33: the trunks' state and the hash of the tracks (null on a backend from before the round)
function Get-TrunkHash {
    try { return Invoke-Api GET 'trilho/troncos/hash' $null 300 } catch { return $null }
}

function Start-Next {
    $left = Get-MinutesLeft
    if ($left -le $FolgaMinutos) { return }
    if (Test-Wanted 'remedir') {
        # the AIs in use measured with older fight rules, measured again before anything trains against them (no training)
        $s = Invoke-Api POST 'ai-campaign/remedir' $null 300
        if (-not $s.running) { if ($s.error) { Set-Failed 'remedir' $s.error } else { Set-Done 'remedir' }; return }
        $script:job = @{ name = 'remedir'; text = "remedir as IAs: $($s.total) bancos" }
    } elseif (Test-Wanted 'ias') {
        $s = Invoke-Api GET 'ai-campaign'
        $waiting = @($s.rows | Where-Object { $_.status -in 'pendente', 'pausado' }).Count
        if ($s.running) {
            # already training (asked on the screen): follow it
        } elseif ($waiting -gt 0) {
            Invoke-Api POST 'ai-campaign/start' | Out-Null
        } else {
            if ($state.passadasDe -ne $hash) { $state.passadasDe = $hash; $state.passadasIas = 0 }
            # a new class AI sends the champions that failed from the old one again; a few passes are enough
            if ($state.passadasIas -ge 3) { Set-Done 'ias'; return }
            $state.passadasIas = [int]$state.passadasIas + 1
            $name = "Rotina $((Get-Date).ToString('dd/MM'))"
            $rows = @(Invoke-Api POST 'ai-campaign' @{ name = $name; budget = 'completo' } 1800 | ForEach-Object { $_ } | Where-Object { $_ })
            $waiting = $rows.Count
            if ($waiting -eq 0) { Set-Done 'ias'; return }
        }
        $script:job = @{ name = 'ias'; text = "IAs: $waiting na fila" }
    } elseif (Test-Wanted 'perfis') {
        $all = @(Invoke-Api GET 'champions' | ForEach-Object { $_ } | ForEach-Object { $_.nome })
        $j = Invoke-Api POST 'perfis-ameaca/rodar' @{ campeoes = $all; orcamento = 'rapido'; so_provavel = $false } 300
        $script:job = @{ name = 'perfis'; id = $j.id; text = 'perfis de ameaça' }
    } elseif (Test-Wanted 'respostas') {
        $j = Invoke-Api POST 'respostas/rodar' @{ orcamento = 'rapido' } 300
        $script:job = @{ name = 'respostas'; id = $j.id; text = 'respostas aos perfis' }
    } elseif (Test-Wanted 'tabelas') {
        $lane = $lanes | Where-Object { $state.feitos["tabelas:$_"] -ne $hash } | Select-Object -First 1
        if ($lane) {
            Invoke-Api POST "draft/tabelas?calibrar=false&rotas=$([Uri]::EscapeDataString($lane))" | Out-Null
            $script:job = @{ name = 'tabelas'; lane = $lane; text = "tabelas do draft: $lane" }
        } else {
            Invoke-Api POST 'draft/calibracao-partida' | Out-Null
            $script:job = @{ name = 'tabelas'; text = 'calibração do draft' }
        }
    } elseif ((Test-Wanted 'calibracao') -and $left -gt 90) {
        # it has no stop: only with time to spare
        $j = Invoke-Api POST 'partidas-importadas/calibracao' @{ conjunto = 'ajuste' }
        $script:job = @{ name = 'calibracao'; id = $j.id; text = 'calibração com as partidas reais' }
    } elseif ((-not $So -or $So -contains 'troncos') -and -not $script:failed['troncos'] -and
              ($trunks = Get-TrunkHash) -and $state.feitos['troncos'] -ne "$hash|$($trunks.hash)") {
        # Rodada 33: the trunks by the track, again when the real matches change an item's frequency (only the
        # champions whose track changed are measured again)
        Invoke-Api POST 'trilho/troncos' @{ sugestao = $true } 300 | Out-Null
        $script:job = @{ name = 'troncos'; text = 'troncos pelo trilho' }
    } elseif ((-not $So -or $So -contains 'partidas') -and -not $script:failed['partidas']) {
        $d = (Invoke-Api GET 'vitoria' $null 120).dados
        $n = [int]$d.partidas_simuladas
        if ($state.feitos['partidas'] -ne $hash) { $state.feitos['partidas'] = $hash; $state.partidasBase = $n; $state.partidasAjuste = $n }
        $cap = $n - $state.partidasBase -ge $TetoPartidas
        if (($n - $state.partidasAjuste -ge $AjustarACada -or ($cap -and $n -gt $state.partidasAjuste)) -and $left -gt $FolgaMinutos + 15) {
            Save-State 'trabalhando' 'ajustando a probabilidade de vitória e reaprendendo'
            $t = Get-Date
            Invoke-Api POST 'vitoria/ajustar' $null 900 | Out-Null
            Invoke-Api POST 'aprendizado/reaprender' $null 1800 | Out-Null
            $state.partidasAjuste = $n
            Write-Log "partidas: $n guardadas; probabilidade ajustada e aprendizado refeito em $([int]((Get-Date) - $t).TotalSeconds) s"
            return
        }
        if ($cap) { return }
        Invoke-Api POST "vitoria/gerar?partidas=$Lote" | Out-Null
        $script:job = @{ name = 'partidas'; text = "partidas simuladas ($($n - $state.partidasBase) de $TetoPartidas)" }
    }
    if ($script:job -and $script:job.name -ne 'partidas') { Write-Log "$($script:job.name): começou ($($script:job.text))" }
}

# reads the job on the way; ends it when it is done
function Update-Job {
    $j = $script:job
    switch ($j.name) {
        'remedir' {
            $s = Invoke-Api GET 'ai-campaign/remedir'
            $j.text = "remedir as IAs: $($s.done) de $($s.total) (abaixo das regras: $($s.below) de $($s.measured))"
            if (-not $s.running) {
                $script:job = $null   # the next pass asks whether something is left
                if ($s.error) { Set-Failed 'remedir' $s.error } else { Write-Log $j.text }
            }
        }
        'ias' {
            $s = Invoke-Api GET 'ai-campaign'
            $waiting = @($s.rows | Where-Object { $_.status -in 'pendente', 'pausado' }).Count
            if ($s.running) {
                $j.text = "IAs: $($s.currentOwner) ($waiting na fila)"
            } elseif ($waiting -gt 0) {
                # nobody here stopped it: the user paused it on the screen or in the tray
                $script:job = $null
                if (-not $script:ending) { Set-Pause 'o treino foi pausado no app' }
            } else {
                $script:job = $null   # the next pass asks whether something is still old
            }
        }
        { $_ -in 'perfis', 'respostas' } {
            $path = if ($j.name -eq 'perfis') { 'perfis-ameaca' } else { 'respostas' }
            $s = Invoke-Api GET "$path/lotes/$($j.id)"
            $j.text = if ($j.name -eq 'perfis') { "perfis de ameaça: $($s.done) de $($s.total)" } else { "respostas aos perfis: $($s.done) de $($s.total)" }
            if ($s.state -ne 'rodando') {
                $script:job = $null
                if ($s.state -eq 'pronto') {
                    if ($s.failed) { Write-Log "$($j.name): $($s.failed) lutas falharam" }
                    Set-Done $j.name
                } elseif ($s.state -eq 'erro') { Set-Failed $j.name $s.error }
            }
        }
        'tabelas' {
            $s = Invoke-Api GET 'draft/tabelas'
            if (-not $s.running) {
                $script:job = $null
                if ($s.error) { Set-Failed 'tabelas' $s.error }
                elseif ($s.stage -eq 'cancelado') { }
                elseif ($j.lane) { Set-Done "tabelas:$($j.lane)" }
                else { Set-Done 'tabelas' }
            } elseif ($s.total) { $j.progress = " ($($s.done) de $($s.total))" }
        }
        'calibracao' {
            $s = Invoke-Api GET "partidas-importadas/calibracao/tarefa/$($j.id)"
            if ($s.state -eq 'pronto') { $script:job = $null; Set-Done 'calibracao' }
            elseif ($s.state -eq 'erro') { $script:job = $null; Set-Failed 'calibracao' $s.error }
        }
        'troncos' {
            $s = Get-TrunkHash
            if (-not $s) { $script:job = $null; Set-Failed 'troncos' 'o backend não respondeu'; return }
            $j.text = "troncos pelo trilho: $($s.tarefa.done) de $($s.tarefa.total)"
            if (-not $s.tarefa.running) {
                $script:job = $null
                if ($s.tarefa.state -eq 'erro') { Set-Failed 'troncos' $s.tarefa.error }
                elseif ($s.tarefa.state -eq 'pronto') { $state.feitos['troncos'] = "$hash|$($s.hash)"; Write-Log 'troncos: pronto' }
            }
        }
        'partidas' {
            $s = (Invoke-Api GET 'vitoria' $null 120).geracao
            if (-not $s.running) {
                $script:job = $null
                if ($s.error) { Set-Failed 'partidas' $s.error }
            }
        }
    }
}

function Set-Failed([string]$name, [string]$why) {
    $script:failed[$name] = $true
    Write-Log "$name`: falhou ($why); fica para a próxima vez que a rotina começar"
}

function Set-Pause([string]$why) {
    [IO.File]::WriteAllText($pauseFile, $why)
    Write-Log "pausada: $why"
}

# the items' impact: "start" on a running job only reads it; with nothing missing it ends at once
function Update-Items {
    if (-not (Test-Wanted 'itens') -or (Get-MinutesLeft) -le $FolgaMinutos) { return }
    $redo = $state.itensComecado -ne $hash
    $s = Invoke-Api POST "partidas-reais/relatorios/itens-simulados?refazer=$($redo.ToString().ToLower())"
    if ($redo) { $state.itensComecado = $hash; Write-Log "itens: começou ($($s.total) partidas)" }
    $script:items = $true
    if ($s.error) { $script:items = $false; Set-Failed 'itens' $s.error }
    elseif ($s.total -eq 0) { $script:items = $false; Set-Done 'itens' }
}

# asks everything to stop; what is done stays and the rest goes back to its queue
function Stop-Jobs {
    foreach ($p in 'ai-campaign/pause', 'ai-campaign/remedir/parar', 'draft/tabelas/cancelar', 'partidas-reais/relatorios/itens-simulados/parar') {
        # "pause" on a stopped queue would hold the next start
        if ($p -eq 'ai-campaign/pause' -and -not (Invoke-Api GET 'ai-campaign').running) { continue }
        try { Invoke-Api POST $p | Out-Null } catch { Write-Log "parar: $p falhou ($($_.Exception.Message))" }
    }
    foreach ($path in 'perfis-ameaca', 'respostas') {
        foreach ($l in @(Invoke-Api GET "$path/lotes" | ForEach-Object { $_ } | Where-Object { $_.state -eq 'rodando' })) {
            Invoke-Api POST "$path/lotes/$($l.id)/parar" | Out-Null
        }
    }
    if ((Get-TrunkHash).tarefa.running) { Invoke-Api POST 'trilho/troncos/parar' | Out-Null }
    $script:items = $false
}

# what is still running, by name
function Get-Running {
    $out = @()
    if ((Invoke-Api GET 'ai-campaign').running) { $out += 'ias' }
    if ((Invoke-Api GET 'ai-campaign/remedir').running) { $out += 'remedir' }
    foreach ($path in 'perfis-ameaca', 'respostas') {
        if (@(Invoke-Api GET "$path/lotes" | ForEach-Object { $_ } | Where-Object { $_.state -eq 'rodando' }).Count) { $out += $path }
    }
    if ((Invoke-Api GET 'draft/tabelas').running) { $out += 'tabelas' }
    if ((Invoke-Api GET 'vitoria' $null 120).geracao.running) { $out += 'partidas' }
    if ((Get-TrunkHash).tarefa.running) { $out += 'troncos' }
    if ((Invoke-Api POST 'partidas-reais/relatorios/itens-simulados/parar').running) { $out += 'itens' }
    return $out
}

function Stop-Everything {
    if (-not (Test-Backend)) { Write-Log 'parada: o backend não está no ar'; return }
    Stop-Jobs
    $limit = (Get-Date).AddMinutes(10)
    do {
        $on = @(Get-Running)
        if ($on.Count) { Start-Sleep -Seconds 5 }
    } while ($on.Count -and (Get-Date) -lt $limit)
    Set-Priority 'Normal'
    if ($on.Count) { Write-Log "parada pedida, mas ainda rodando depois de 10 min: $($on -join ', ')" } else { Write-Log 'tudo parado' }
}

# ---------------------------------------------------------------- the day

$created = $false
$mutex = New-Object System.Threading.Mutex($true, "Local\WRBM-rotina-diaria-$Porta", [ref]$created)
if (-not $created) { exit 0 }
$now = Get-Date
if ($now -lt $start -or $now -ge $end) {
    # the 20h trigger: only makes sure nothing was left running
    if ($now -ge $end -and ($now - $end).TotalMinutes -lt 5 -and (Test-Backend) -and @(Get-Running).Count) {
        Write-Log 'fim do horário com trabalho rodando: parando'
        Stop-Everything
        Save-State 'parada' 'fora do horário'
    }
    exit 0
}

Remove-Item $pauseFile -ErrorAction SilentlyContinue   # a pause lasts until the computer is turned on again
if (-not (Test-Backend)) {
    if ($SemSubir) { Write-Log 'sem backend: nada feito'; exit 1 }
    $busy = Get-BackendPid
    if ($busy) {
        # something holds the port but the API does not answer: leave it to the user
        Write-Log "a porta $Porta está ocupada (PID $busy) e a API não responde: nada feito"
        exit 1
    }
    Write-Log "subindo o backend na porta $Porta"
    $out = Join-Path $logs 'backend-rotina.log'
    Start-Process -FilePath 'cmd.exe' -WorkingDirectory $backend -WindowStyle Hidden `
        -ArgumentList '/c', "set SERVER_PORT=$Porta&& .\mvnw.cmd spring-boot:run > `"$out`" 2>&1"
    $limit = (Get-Date).AddMinutes($EsperaMinutos)
    while (-not (Test-Backend)) {
        if ((Get-Date) -gt $limit) { Write-Log "o backend não respondeu em $EsperaMinutos min (veja $out)"; exit 1 }
        Start-Sleep -Seconds 5
    }
}
$known = 0
$hash = ''
Write-Log "rotina começou (até $Fim)"
if (-not $SemBandeja) {
    # the tray icon: shows the work and pauses it (one copy only; it exits by itself when one is open)
    Start-Process -FilePath 'powershell.exe' -WindowStyle Hidden `
        -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-STA', '-WindowStyle', 'Hidden', '-File', "`"$(Join-Path $PSScriptRoot 'bandeja_treino.ps1')`"", '-Porta', $Porta
}

# the computer does not sleep by itself while there is work
Add-Type -Namespace Wrbm -Name Power -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint f);'
function Set-Awake([bool]$on) {
    $f = if ($on) { [uint32]'0x80000001' } else { [uint32]'0x80000000' }
    [Wrbm.Power]::SetThreadExecutionState($f) | Out-Null
}

$errors = 0
$stopped = $false            # the jobs were already stopped by the pause
$script:ending = $false      # the last minutes: nothing new starts
while ((Get-Date) -lt $end.AddMinutes(-1)) {
    try {
        $now = Get-BackendPid
        if (-not $now -or -not (Test-Backend)) {
            # closed by the user or restarting: wait for it, never bring it back against their will
            $known = 0
            $script:job = $null
            $script:items = $false
            Set-Awake $false
            Save-State 'esperando' 'o backend está fora do ar'
            Start-Sleep -Seconds $Passo
            continue
        }
        if ($now -ne $known) {
            $known = $now
            $script:job = $null
            $h = Get-DataHash
            if ($h -ne $hash) { $hash = $h; $script:failed = @{}; Write-Log "dados do jogo: $hash" }
            Set-Priority 'BelowNormal'
        }
        if (Test-Path $pauseFile) {
            if (-not $stopped) { Stop-Jobs; $script:job = $null; $stopped = $true; Set-Priority 'Normal'; Set-Awake $false }
            Save-State 'pausada' ([IO.File]::ReadAllText($pauseFile))
            # resumed on the screen: the routine goes on too
            if ((Get-Date) -gt (Get-Item $pauseFile).LastWriteTime.AddMinutes(1) -and (Invoke-Api GET 'ai-campaign').running) {
                Remove-Item $pauseFile
            }
            Start-Sleep -Seconds $Passo
            continue
        }
        if ($stopped) { $stopped = $false; Write-Log 'retomada'; Set-Priority 'BelowNormal' }
        if ((Get-MinutesLeft) -le $FolgaMinutos -and -not $script:ending) {
            $script:ending = $true
            # the AI on the way ends if it can; what takes long per step stops now
            if ($script:job -and $script:job.name -eq 'ias') { Invoke-Api POST 'ai-campaign/stop-after-current' | Out-Null }
            if ($script:items) { Invoke-Api POST 'partidas-reais/relatorios/itens-simulados/parar' | Out-Null; $script:items = $false }
        }
        Update-Items
        if ($script:job) { Update-Job }
        if (-not $script:job -and -not (Test-Path $pauseFile)) { Start-Next }
        $busyNow = $script:job -or $script:items
        Set-Awake ([bool]$busyNow)
        if ($script:job) { Save-State 'trabalhando' "$($script:job.text)$($script:job.progress)" }
        elseif ($script:items) { Save-State 'trabalhando' 'impacto dos itens nas partidas reais' }
        else { Save-State 'esperando' 'nada novo para melhorar agora' }
        $errors = 0
    } catch {
        $errors++
        Write-Log "erro: $($_.Exception.Message) (linha $($_.InvocationInfo.ScriptLineNumber))"
        # the same step failing over and over is left for the next start
        if ($errors -ge 5) { Write-Log 'cinco erros seguidos: esperando 10 min'; Start-Sleep -Seconds 600; $errors = 0 }
    }
    Start-Sleep -Seconds $Passo
}
Write-Log "chegou às $Fim`: parando"
try { Stop-Everything } catch { Write-Log "parada falhou: $($_.Exception.Message)" }
Set-Awake $false
Save-State 'parada' 'fora do horário'
