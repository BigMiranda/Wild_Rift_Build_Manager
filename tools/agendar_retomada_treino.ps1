# Agenda tools/retomar_treino_ias.ps1 no Agendador de Tarefas do Windows, para o usuário atual: ao entrar no Windows
# (o computador ligou) e todo dia às 6h (o computador ficou ligado a noite toda). O próprio script confere a janela
# (fora das 21h às 6h). Rodar de novo substitui a tarefa; -Remover a apaga.
param([switch]$Remover)

$ErrorActionPreference = 'Stop'
$name = 'Wild Rift Build Manager - retomar treino das IAs'
if ($Remover) {
    Unregister-ScheduledTask -TaskName $name -Confirm:$false
    Write-Output "Tarefa removida: $name"
    exit 0
}
$script = Join-Path $PSScriptRoot 'retomar_treino_ias.ps1'
$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$script`""
$user = "$env:USERDOMAIN\$env:USERNAME"
$triggers = @(
    (New-ScheduledTaskTrigger -AtLogOn -User $user),
    (New-ScheduledTaskTrigger -Daily -At '06:00')
)
# a little after logging in, so the network and the disk have settled
$triggers[0].Delay = 'PT1M'
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable `
    -ExecutionTimeLimit (New-TimeSpan -Minutes 30) -MultipleInstances IgnoreNew
$principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
Register-ScheduledTask -TaskName $name -Action $action -Trigger $triggers -Settings $settings -Principal $principal `
    -Description 'Retoma a fila de treino das IAs (Admin > Campanhas) fora das 21h-6h; log em backend/data/logs/retomar-treino.log' `
    -Force | Out-Null
Write-Output "Tarefa agendada: $name"
