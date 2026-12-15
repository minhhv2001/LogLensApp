$ErrorActionPreference = 'Stop'
$taskProject = Split-Path $PSScriptRoot -Parent
if ($env:JAVA_HOME) {
  $taskJava = Join-Path $env:JAVA_HOME 'bin\java.exe'
  if (-not (Test-Path -LiteralPath $taskJava -PathType Leaf)) { throw 'JAVA_HOME does not contain bin\java.exe. Configure the JDK on this machine.' }
} else {
  $taskJavaCommand = Get-Command java -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $taskJavaCommand) { throw 'Java was not found. Configure JAVA_HOME or add the JDK bin directory to PATH.' }
  $taskJava = $taskJavaCommand.Source
}
Push-Location $taskProject
try {
  mvn -f server/pom.xml package
  if ($LASTEXITCODE -ne 0) { throw 'Server build failed.' }
  & $taskJava -jar server/target/loglensapp-server-1.0.0-jar-with-dependencies.jar
} finally { Pop-Location }
