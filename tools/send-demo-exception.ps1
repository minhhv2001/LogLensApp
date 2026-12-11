$ErrorActionPreference = 'Stop'
$taskProject = Split-Path $PSScriptRoot -Parent
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Users\minhm\.jdks\ms-17.0.19' }
& (Join-Path $env:JAVA_HOME 'bin\java.exe') -cp (Join-Path $taskProject 'server\target\loglensapp-server-1.0.0-jar-with-dependencies.jar') vn.loglens.server.DemoProducer
if ($LASTEXITCODE -ne 0) { throw 'Could not send demo exception.' }
