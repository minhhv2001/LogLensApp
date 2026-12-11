param(
  [Parameter(Mandatory = $true)][string]$LogPath,
  [Parameter(Mandatory = $true)][ValidateSet('HRM','KPI','AOM','EAM','GPG','TOPUP','FINANCEL','HOLA FOOD')][string]$Project,
  [Parameter(Mandatory = $true)][string]$Service,
  [ValidateSet('Test','Production')][string]$Environment = 'Test',
  [string]$CodeAuthor = '',
  [string]$SourceHost = $env:COMPUTERNAME,
  [string]$Release = '',
  [string]$OccurredAt = '',
  [string]$EventId = [guid]::NewGuid().ToString(),
  [string]$ServerUrl = $(if ($env:LOGLENS_URL) { $env:LOGLENS_URL } else { 'http://127.0.0.1:8787' })
)
$ErrorActionPreference = 'Stop'
$taskLog = [IO.File]::ReadAllText((Resolve-Path -LiteralPath $LogPath).Path, [Text.Encoding]::UTF8)
if ([string]::IsNullOrWhiteSpace($taskLog) -or $taskLog.Length -gt 262144) { throw 'Log must contain 1 to 262144 characters.' }
$taskUri = [uri]$ServerUrl
if (-not $taskUri.IsAbsoluteUri -or $taskUri.Scheme -notin @('http','https') -or $taskUri.UserInfo -or $taskUri.Query -or $taskUri.Fragment) {
  throw 'Use an http/https server URL without credentials, query or fragment.'
}
$taskKey = if ($env:LOGLENS_INGEST_KEY) { $env:LOGLENS_INGEST_KEY } else { 'demo-ingest-key' }
$taskEvent = @{eventId=$EventId; project=$Project; service=$Service; environment=$Environment; log=$taskLog}
if ($CodeAuthor) { $taskEvent.codeAuthor = $CodeAuthor }
if ($SourceHost) { $taskEvent.sourceHost = $SourceHost }
if ($Release) { $taskEvent.release = $Release }
# Omit when unknown: do not invent a source timestamp for an old file.
if ($OccurredAt) { $taskEvent.occurredAt = $OccurredAt }
$taskBody = [Text.Encoding]::UTF8.GetBytes(($taskEvent | ConvertTo-Json -Compress))
Invoke-RestMethod -Method Post -Uri ($ServerUrl.TrimEnd('/') + '/api/events') `
  -Headers @{Authorization=('Bearer ' + $taskKey)} -ContentType 'application/json; charset=utf-8' `
  -Body $taskBody -TimeoutSec 30 -MaximumRedirection 0
