$ErrorActionPreference = 'Stop'
$taskProject = Split-Path $PSScriptRoot -Parent
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Users\minhm\.jdks\ms-17.0.19' }
Push-Location $taskProject
try {
  mvn -f server/pom.xml package
  if ($LASTEXITCODE -ne 0) { throw 'Server build failed.' }
  & (Join-Path $env:JAVA_HOME 'bin\java.exe') -jar server/target/loglensapp-server-1.0.0-jar-with-dependencies.jar
} finally { Pop-Location }
