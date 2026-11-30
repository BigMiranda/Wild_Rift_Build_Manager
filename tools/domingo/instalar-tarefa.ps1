# instalar-tarefa.ps1 - registra a tarefa "WR domingo" no Agendador de Tarefas do Windows (usuario atual).
# Uso, da raiz do repositorio: powershell -NoProfile -ExecutionPolicy Bypass -File tools\domingo\instalar-tarefa.ps1
# Opcoes: -Push (o script envia os commits ao GitHub no fim), -Fim "12:59"
param([switch]$Push, [string]$Fim = "12:59")

$repo = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$script = Join-Path $repo "tools\domingo\rodar-domingo.ps1"
$extra = ""
if ($Push) { $extra = " -Push" }
$arg = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$script`" -Repo `"$repo`" -Fim `"$Fim`"$extra"

$acao = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $arg -WorkingDirectory $repo
# Um gatilho so: ao entrar no Windows. O script roda apenas aos domingos, se faltar mais de 25 min para o limite.
$aoEntrar = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
$conf = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
  -ExecutionTimeLimit (New-TimeSpan -Hours 8) -MultipleInstances IgnoreNew

Register-ScheduledTask -TaskName "WR domingo" -Action $acao -Trigger $aoEntrar -Settings $conf `
  -Description "Ao entrar no Windows no domingo, roda a fila docs/prompts/fila-domingo.md ate $Fim" -Force | Out-Null
Write-Host "Tarefa 'WR domingo' registrada para $repo (limite $Fim). Teste agora com:"
Write-Host "  powershell -File `"$script`" -Repo `"$repo`" -Forcar -Fim (Get-Date).AddMinutes(30).ToString('HH:mm')"
