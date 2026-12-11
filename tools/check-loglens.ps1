$ErrorActionPreference = 'Stop'
$taskProject = Split-Path $PSScriptRoot -Parent
$taskOutput = Join-Path $taskProject 'build\loglens-tests'
New-Item -ItemType Directory -Path $taskOutput -Force | Out-Null
$taskJavac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$taskJava = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
& $taskJavac -encoding UTF-8 -d $taskOutput `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\LogAnalyzer.java') `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\Incident.java') `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\IncidentTracking.java') `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\IncidentAnalytics.java') `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\ProjectCatalog.java') `
  (Join-Path $taskProject 'app\src\main\java\vn\loglens\app\monitor\DemoData.java') `
  (Join-Path $taskProject 'tests\LogAnalyzerTest.java') `
  (Join-Path $taskProject 'tests\IncidentAnalyticsTest.java')
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }
& $taskJava -cp $taskOutput LogAnalyzerTest
if ($LASTEXITCODE -ne 0) { throw 'LogLensApp checks failed.' }
& $taskJava -cp $taskOutput IncidentAnalyticsTest
if ($LASTEXITCODE -ne 0) { throw 'Analytics checks failed.' }
