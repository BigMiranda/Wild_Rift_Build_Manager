# rodar-domingo.ps1 - roda a fila de prompts (docs/prompts/fila-domingo.md) quando o PC liga no domingo, ate o limite.
# Uso: powershell -NoProfile -ExecutionPolicy Bypass -File tools\domingo\rodar-domingo.ps1 -Repo "C:\...\Wild_Rift_Build_Manager"
# Opcoes: -Inicio "00:00" -Fim "12:59" -Push (envia os commits ao GitHub no fim) -Forcar (ignora dia e horario, para testar)
param(
  [Parameter(Mandatory = $true)][string]$Repo,
  [string]$Inicio = "00:00",
  [string]$Fim = "12:59",
  [switch]$Push,
  [switch]$Forcar
)

$ErrorActionPreference = "Stop"
$agora = Get-Date
$hoje = $agora.Date
$ini = $hoje.Add([TimeSpan]::Parse($Inicio))
$lim = $hoje.Add([TimeSpan]::Parse($Fim))

if (-not $Forcar) {
  if ($agora.DayOfWeek -ne [DayOfWeek]::Sunday) { exit 0 }
  if ($agora -lt $ini -or $agora -ge $lim.AddMinutes(-25)) { exit 0 }
}

Set-Location $Repo
New-Item -ItemType Directory -Force (Join-Path $Repo "data\domingo") | Out-Null

# Trava: nao roda duas vezes ao mesmo tempo (entrar no Windows de novo no mesmo domingo retoma a fila).
$trava = Join-Path $Repo ("data\domingo\" + $hoje.ToString("yyyy-MM-dd") + ".lock")
if ((Test-Path $trava) -and -not $Forcar) {
  $pidAnterior = Get-Content $trava -ErrorAction SilentlyContinue
  if ($pidAnterior -and (Get-Process -Id $pidAnterior -ErrorAction SilentlyContinue)) { exit 0 }
}

$log = Join-Path $Repo ("data\domingo\" + $agora.ToString("yyyy-MM-dd_HHmm") + ".log")

# Manter o PC acordado enquanto roda.
Add-Type -Namespace Wr -Name Energia -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint f);'
[Wr.Energia]::SetThreadExecutionState([uint32]"0x80000001") | Out-Null   # ES_CONTINUOUS | ES_SYSTEM_REQUIRED

$env:WR_FIM = $Fim
$cmd = Get-Command claude.exe, claude.cmd -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $cmd) { "[$(Get-Date -Format s)] claude nao encontrado no PATH" | Out-File -Append -Encoding utf8 $log; exit 1 }
$claude = $cmd.Source
$pedido = "Leia e siga docs/prompts/prompt-mestre-domingo.md. O horario limite de hoje e $Fim (variavel WR_FIM)."
$argumentos = @(
  "-p", "`"$pedido`"",
  "--permission-mode", "acceptEdits",
  "--allowedTools", "`"Bash,Read,Edit,Write,Glob,Grep`""
)

"[$(Get-Date -Format s)] inicio; limite $Fim" | Out-File -Append -Encoding utf8 $log
$proc = Start-Process -FilePath $claude -ArgumentList $argumentos -WorkingDirectory $Repo -NoNewWindow -PassThru `
  -RedirectStandardOutput "$log.saida.txt" -RedirectStandardError "$log.erros.txt"
$null = $proc.Handle   # guarda o handle para o ExitCode ficar disponivel no fim
$proc.Id | Out-File -Encoding ascii $trava

$segundos = [int][Math]::Max(1, ($lim - (Get-Date)).TotalSeconds)
$terminou = $proc.WaitForExit($segundos * 1000)
if (-not $terminou) {
  "[$(Get-Date -Format s)] limite atingido; encerrando a arvore de processos" | Out-File -Append -Encoding utf8 $log
  & taskkill /PID $proc.Id /T /F | Out-Null
}
"[$(Get-Date -Format s)] fim; codigo $($proc.ExitCode)" | Out-File -Append -Encoding utf8 $log
$saida = (Get-Content "$log.saida.txt", "$log.erros.txt" -Raw -ErrorAction SilentlyContinue) -join "`n"
if ($saida -match "API Error: 401|Failed to authenticate") {
  "[$(Get-Date -Format s)] ERRO: falha de autenticacao do claude. Abra um terminal, rode 'claude' e faca /login." | Out-File -Append -Encoding utf8 $log
}

if ($Push) {
  $ramo = (git rev-parse --abbrev-ref HEAD).Trim()
  git push origin $ramo 2>&1 | Out-File -Append -Encoding utf8 $log
}

[Wr.Energia]::SetThreadExecutionState([uint32]"0x80000000") | Out-Null   # libera o PC para suspender
