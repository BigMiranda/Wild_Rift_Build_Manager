# Agenda tools/rotina_diaria.ps1 no Agendador de Tarefas do Windows, para o usuário atual: ao entrar no Windows (o
# computador ligou), todo dia às 6h (ficou ligado a noite toda) e às 20h (garante a parada). O próprio script confere o
# horário. Substitui a tarefa antiga, que só retomava o treino das IAs. Rodar de novo substitui a tarefa; -Remover a apaga.
param([switch]$Remover)

$ErrorActionPreference = 'Stop'
$name = 'Wild Rift Build Manager - rotina diária'
$before = 'Wild Rift Build Manager - retomar treino das IAs'
if (Get-ScheduledTask -TaskName $before -ErrorAction SilentlyContinue) {
    Unregister-ScheduledTask -TaskName $before -Confirm:$false
    Write-Output "Tarefa antiga removida: $before"
}
if ($Remover) {
    Unregister-ScheduledTask -TaskName $name -Confirm:$false
    Write-Output "Tarefa removida: $name"
    exit 0
}
$script = Join-Path $PSScriptRoot 'rotina_diaria.ps1'
$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$script`""
$user = "$env:USERDOMAIN\$env:USERNAME"
$triggers = @(
    (New-ScheduledTaskTrigger -AtLogOn -User $user),
    (New-ScheduledTaskTrigger -Daily -At '06:00'),
    (New-ScheduledTaskTrigger -Daily -At '20:00')
)
# a little after logging in, so the network and the disk have settled
$triggers[0].Delay = 'PT1M'
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable `
    -ExecutionTimeLimit (New-TimeSpan -Hours 15) -MultipleInstances IgnoreNew
$principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
Register-ScheduledTask -TaskName $name -Action $action -Trigger $triggers -Settings $settings -Principal $principal `
    -Description 'Melhora as simulações com o computador ligado entre 6h e 20h (IAs, perfis, draft, partidas); log em backend/data/logs/rotina-diaria.log' `
    -Force | Out-Null
Write-Output "Tarefa agendada: $name"
