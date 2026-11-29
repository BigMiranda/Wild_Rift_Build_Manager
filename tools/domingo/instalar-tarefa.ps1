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
$aos6 = New-ScheduledTaskTrigger -Weekly -DaysOfWeek Sunday -At 6:00am
$aoEntrar = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
$conf = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
  -ExecutionTimeLimit (New-TimeSpan -Hours 8) -MultipleInstances IgnoreNew

Register-ScheduledTask -TaskName "WR domingo" -Action $acao -Trigger $aos6, $aoEntrar -Settings $conf `
  -Description "Roda a fila docs/prompts/fila-domingo.md aos domingos, das 6:00 ate $Fim" -Force | Out-Null
Write-Host "Tarefa 'WR domingo' registrada para $repo (limite $Fim). Teste agora com:"
Write-Host "  powershell -File `"$script`" -Repo `"$repo`" -Forcar -Fim (Get-Date).AddMinutes(30).ToString('HH:mm')"
