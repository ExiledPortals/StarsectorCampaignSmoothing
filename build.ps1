<#
.SYNOPSIS
  Compile Market Stagger against the game API, run its checks and write jars\MarketStagger.jar plus the runtime patcher in agent\.
#>
param(
    [string]$GameCore = 'E:\Dev\Starsector-0.98.5a-RC9\starsector-core',
    [string]$GameJava = 'E:\Dev\Starsector-0.98.5a-RC9\jre\bin\java.exe',
    [string]$OldestGameCore = 'E:\Dev\ExiledSector-parallel-work\libs\0.98a-RC8',
    [string]$AsmJar = "$env:USERPROFILE\.m2\repository\org\ow2\asm\asm\9.9.1\asm-9.9.1.jar"
)

$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Java\jdk-17\bin'
$root = $PSScriptRoot
$build = Join-Path $root 'build'
$jarsFolder = Join-Path $root 'jars'
$agentFolder = Join-Path $root 'agent'

function Invoke-Tool([string]$Tool, [string[]]$Arguments, [string]$FailureMessage) {
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) { throw $FailureMessage }
}

function Invoke-Javac([string]$ClassPath, [string]$OutputFolder, [string[]]$SourceFolders, [string[]]$ExtraOptions = @()) {
    New-Item -ItemType Directory -Force $OutputFolder | Out-Null
    $sources = $SourceFolders | ForEach-Object { Get-ChildItem (Join-Path $root $_) -Recurse -Filter *.java } | ForEach-Object FullName
    Invoke-Tool "$jdk\javac.exe" (@('--release', '17') + $ExtraOptions + @('-cp', $ClassPath, '-d', $OutputFolder) + $sources) "javac failed for $($SourceFolders -join ', ')"
}

function Test-ScriptLoaderRules([string]$ModJar) {
    $allowedJavaIo = @('java.io.BufferedInputStream', 'java.io.BufferedReader', 'java.io.FilterInputStream',
        'java.io.InputStreamReader', 'java.io.Reader', 'java.io.Serializable', 'java.io.InvalidClassException',
        'java.io.ObjectStreamException', 'java.io.InputStream', 'java.io.IOException', 'java.io.PrintStream',
        'java.io.PrintWriter', 'java.io.ByteArrayInputStream', 'java.io.FilterOutputStream', 'java.io.OutputStream',
        'java.io.Closeable', 'java.io.Flushable', 'java.io.StringReader', 'java.io.FileReader')
    $allowedReflect = @('java.lang.reflect.AnnotatedElement', 'java.lang.reflect.InvocationTargetException',
        'java.lang.reflect.Type', 'java.lang.reflect.GenericDeclaration')
    $jdepsOutput = & "$jdk\jdeps.exe" -verbose:class $ModJar
    if ($LASTEXITCODE -ne 0) { throw 'jdeps failed on the mod jar' }
    $referenced = $jdepsOutput | ForEach-Object { if ($_ -match '^\s+\S+\s+->\s+(\S+)') { $Matches[1] } } | Sort-Object -Unique
    if ($referenced -notcontains 'java.lang.Object') { throw 'jdeps listed no class dependencies for the mod jar' }
    $blocked = $referenced | Where-Object {
        (($_.StartsWith('java.io') -or $_.StartsWith('java.nio.file.File')) -and $allowedJavaIo -notcontains $_) -or
        $_.StartsWith('javax.script') -or $_.StartsWith('java.util.prefs') -or
        ($_.StartsWith('java.lang.reflect') -and $allowedReflect -notcontains $_) -or
        $_ -eq 'sun.reflect.misc.MethodUtil'
    }
    if ($blocked) { throw "The mod jar uses classes Starsector's script class loader blocks: $($blocked -join ', ')" }
}

Remove-Item -Recurse -Force $build, $agentFolder -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $build, $jarsFolder, $agentFolder | Out-Null
if (-not (Test-Path $AsmJar)) { throw "ASM not found at $AsmJar" }

$gameClassPath = (Get-ChildItem $GameCore -Filter *.jar | ForEach-Object FullName) -join ';'
$modClasses = Join-Path $build 'classes'
$agentClasses = Join-Path $build 'agent-classes'
$patcherClasses = Join-Path $build 'patcher-classes'
$testClasses = Join-Path $build 'test-classes'
$fixtureClasses = Join-Path $build 'fixture-classes'
$patcherTestClasses = Join-Path $build 'patcher-test-classes'

Invoke-Javac $gameClassPath $modClasses @('src') @('-Xlint:all')
Invoke-Javac $gameClassPath $agentClasses @('agent-src') @('-Xlint:all')
Invoke-Javac $AsmJar $patcherClasses @('patcher-src') @('-Xlint:all')
Invoke-Javac "$modClasses;$gameClassPath" $testClasses @('test')
Invoke-Javac $fixtureClasses $fixtureClasses @('test-fixtures')
Invoke-Javac "$patcherClasses;$AsmJar" $patcherTestClasses @('test-patcher')

$modJar = Join-Path $jarsFolder 'MarketStagger.jar'
Remove-Item -Force $modJar -ErrorAction SilentlyContinue
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', $modJar, '-C', $modClasses, '.') 'jar failed for the mod'

$agentManifest = Join-Path $build 'agent-manifest.txt'
[IO.File]::WriteAllText($agentManifest, "Agent-Class: marketstagger.agent.MarketStaggerAgent`nCan-Retransform-Classes: true`nCan-Redefine-Classes: false`n")
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', (Join-Path $agentFolder 'MarketStaggerAgent.jar'), '--manifest', $agentManifest, '-C', $agentClasses, '.') 'jar failed for the agent'
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', (Join-Path $agentFolder 'MarketStaggerPatcher.jar'), '-C', $patcherClasses, '.') 'jar failed for the patcher'
Copy-Item $AsmJar (Join-Path $agentFolder 'asm.jar')
Copy-Item (Join-Path $root 'third-party\ASM-LICENSE.txt') $agentFolder

Test-ScriptLoaderRules $modJar

Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses", 'marketstagger.StaggeredSchedulerTest') 'scheduler checks failed'
Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses", 'marketstagger.PrepatcherDetectorTest', 'false') 'Prepatcher detection checks failed without Prepatcher'
Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses;$fixtureClasses", 'marketstagger.PrepatcherDetectorTest', 'true') 'Prepatcher detection checks failed with Prepatcher'

$patchedGameJars = @(Join-Path $GameCore 'starfarer_obf.jar')
$oldestGameJar = Join-Path $OldestGameCore 'starfarer_obf.jar'
if (Test-Path $oldestGameJar) { $patchedGameJars += $oldestGameJar } else { Write-Warning "Skipping the oldest game build: $oldestGameJar not found" }
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'marketstagger.patcher.PlanetMarketPatchTest') + $patchedGameJars) 'planet market patch checks failed'

$proofClassPath = "$modClasses;$testClasses;$gameClassPath"
$gameVerificationFlags = @('-XX:+UnlockDiagnosticVMOptions', '-XX:-BytecodeVerificationLocal', '-XX:-BytecodeVerificationRemote')
$selfAttachOutput = & $GameJava @gameVerificationFlags '-Djdk.attach.allowAttachSelf=true' -cp $proofClassPath marketstagger.AttachProof $root
$selfAttachOutput | Write-Host
if ($LASTEXITCODE -ne 0 -or ($selfAttachOutput -match 'through a helper process')) { throw 'runtime attach proof failed when the game allows self-attach' }
$helperAttachOutput = & $GameJava @gameVerificationFlags -cp $proofClassPath marketstagger.AttachProof $root
$helperAttachOutput | Write-Host
if ($LASTEXITCODE -ne 0 -or -not ($helperAttachOutput -match 'through a helper process')) { throw 'runtime attach proof failed through the helper process' }

Write-Host "Built $modJar and the runtime patcher in $agentFolder"
