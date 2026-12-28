<#
.SYNOPSIS
  Compile Campaign Smoothing against the game API, run its checks and write jars\CampaignSmoothing.jar plus the runtime patcher in agent\.
#>
param(
    [string]$GameInstall = 'E:\Dev\Starsector Installs\Starsector-0.98.5a-RC10',
    [string[]]$OtherGameInstalls = @(
        'E:\Dev\Starsector Installs\Starsector-0.98.5a-RC9',
        'E:\Dev\Starsector Installs\Starsector-0.98.5a-RC8\Starsector',
        'E:\Dev\Starsector Installs\Starsector-0.98.5a',
        'E:\Dev\Starsector Installs\Starsector'),
    [string]$AsmJar = "$env:USERPROFILE\.m2\repository\org\ow2\asm\asm\9.9.1\asm-9.9.1.jar"
)

$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Java\jdk-17\bin'
$root = $PSScriptRoot
$build = Join-Path $root 'build'
$jarsFolder = Join-Path $root 'jars'
$agentFolder = Join-Path $root 'agent'
$testedInstalls = @($GameInstall) + @($OtherGameInstalls | Where-Object {
    if (Test-Path (Join-Path $_ 'starsector-core\starfarer_obf.jar')) { $true } else { Write-Warning "Skipping the game install $_ : not found"; $false }
})

function Get-GameClassPath([string]$Install) {
    (Get-ChildItem (Join-Path $Install 'starsector-core') -Filter *.jar | ForEach-Object FullName) -join ';'
}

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

$gameClassPath = Get-GameClassPath $GameInstall
$modClasses = Join-Path $build 'classes'
$agentClasses = Join-Path $build 'agent-classes'
$patcherClasses = Join-Path $build 'patcher-classes'
$testClasses = Join-Path $build 'test-classes'
$fixtureClasses = Join-Path $build 'fixture-classes'
$patcherTestClasses = Join-Path $build 'patcher-test-classes'
$agentTestClasses = Join-Path $build 'agent-test-classes'

Invoke-Javac $gameClassPath $modClasses @('src') @('-Xlint:all')
Invoke-Javac $gameClassPath $agentClasses @('agent-src') @('-Xlint:all')
Invoke-Javac $AsmJar $patcherClasses @('patcher-src') @('-Xlint:all')
Invoke-Javac "$modClasses;$gameClassPath" $testClasses @('test')
Invoke-Javac $fixtureClasses $fixtureClasses @('test-fixtures')
Invoke-Javac "$patcherClasses;$AsmJar;$gameClassPath" $patcherTestClasses @('test-patcher')
Invoke-Javac "$agentClasses;$gameClassPath" $agentTestClasses @('test-agent')

$modJar = Join-Path $jarsFolder 'CampaignSmoothing.jar'
Remove-Item -Force $modJar -ErrorAction SilentlyContinue
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', $modJar, '-C', $modClasses, '.') 'jar failed for the mod'

$agentManifest = Join-Path $build 'agent-manifest.txt'
[IO.File]::WriteAllText($agentManifest, "Agent-Class: campaignsmoothing.agent.CampaignSmoothingAgent`nCan-Retransform-Classes: true`nCan-Redefine-Classes: false`n")
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', (Join-Path $agentFolder 'CampaignSmoothingAgent.jar'), '--manifest', $agentManifest, '-C', $agentClasses, '.') 'jar failed for the agent'
Invoke-Tool "$jdk\jar.exe" @('--create', '--file', (Join-Path $agentFolder 'CampaignSmoothingPatcher.jar'), '-C', $patcherClasses, '.') 'jar failed for the patcher'
Copy-Item $AsmJar (Join-Path $agentFolder 'asm.jar')
Copy-Item (Join-Path $root 'third-party\ASM-LICENSE.txt') $agentFolder

Test-ScriptLoaderRules $modJar

Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses", 'campaignsmoothing.StaggeredSchedulerTest') 'scheduler checks failed'
Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses", 'campaignsmoothing.PrepatcherDetectorTest', 'false') 'Prepatcher detection checks failed without Prepatcher'
Invoke-Tool "$jdk\java.exe" @('-cp', "$modClasses;$testClasses;$fixtureClasses", 'campaignsmoothing.PrepatcherDetectorTest', 'true') 'Prepatcher detection checks failed with Prepatcher'

Invoke-Tool "$jdk\java.exe" @('-Dcampaignsmoothing.planetMarkets.ticksPerCycle=8', '-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.PlanetMarketHookTest') 'planet market hook checks failed'
Invoke-Tool "$jdk\java.exe" @('-Dcampaignsmoothing.fastForward.maxStepSeconds=0.0333', '-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.FastForwardHookTest') 'fast-forward hook checks failed'
Invoke-Tool "$jdk\java.exe" @('-Dcampaignsmoothing.distantEntities.stepsPerUpdate=4', '-Dcampaignsmoothing.distantEntities.nearRange=1000.0', '-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.DistantEntityHookTest') 'distant entity hook checks failed'
Invoke-Tool "$jdk\java.exe" @('-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.CommRelayHookTest') 'comm relay hook checks failed'
Invoke-Tool "$jdk\java.exe" @('-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.HoverCheckHookTest') 'hover check hook checks failed'
Invoke-Tool "$jdk\java.exe" @('-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.FrameProfilerTest') 'frame profiler checks failed'
Invoke-Tool "$jdk\java.exe" @('-Dcampaignsmoothing.planetMarkets.ticksPerCycle=8', '-Dcampaignsmoothing.fastForward.maxStepSeconds=0.0333', '-Dcampaignsmoothing.distantEntities.stepsPerUpdate=4', '-cp', "$agentClasses;$agentTestClasses;$gameClassPath", 'campaignsmoothing.agent.FeatureSwitchesTest') 'feature switch checks failed'

for ($installIndex = 1; $installIndex -lt $testedInstalls.Count; $installIndex++) {
    Invoke-Javac (Get-GameClassPath $testedInstalls[$installIndex]) (Join-Path $build "compat-classes\$installIndex") @('src', 'agent-src')
}

$patchedGameJars = @($testedInstalls | ForEach-Object { Join-Path $_ 'starsector-core\starfarer_obf.jar' })
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.PlanetMarketPatchTest') + $patchedGameJars) 'planet market patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.MarketListPatchTest') + $patchedGameJars) 'market list patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.FastForwardPatchTest') + $patchedGameJars) 'fast-forward patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.DistantEntityPatchTest') + $patchedGameJars) 'distant entity patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.CommRelayPatchTest') + $patchedGameJars) 'comm relay patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.FleetUpdatePatchTest') + $patchedGameJars) 'fleet update patch checks failed'
Invoke-Tool "$jdk\java.exe" (@('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses", 'campaignsmoothing.patcher.HoverCheckPatchTest') + $patchedGameJars) 'hover check patch checks failed'
$gameVerificationFlags = @('-XX:+UnlockDiagnosticVMOptions', '-XX:-BytecodeVerificationLocal', '-XX:-BytecodeVerificationRemote')
Invoke-Tool "$jdk\java.exe" ($gameVerificationFlags + @('-cp', "$modClasses;$testClasses;$agentClasses;$patcherClasses;$AsmJar;$gameClassPath", 'campaignsmoothing.SharedNamesTest', "$root\data\config\LunaSettings.csv")) 'shared name checks failed'
Invoke-Tool "$jdk\java.exe" ($gameVerificationFlags + @('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses;$agentClasses", 'campaignsmoothing.patcher.ObfuscatedNameRelinkTest') + $patchedGameJars) 'obfuscated name relink checks failed'

foreach ($install in $testedInstalls) {
    Invoke-Tool "$jdk\java.exe" ($gameVerificationFlags + @('-cp', "$patcherClasses;$AsmJar;$patcherTestClasses;$agentClasses;$(Get-GameClassPath $install)", 'campaignsmoothing.patcher.MarketListEditTest')) "market list edit checks failed on $install"
    Write-Host "Runtime attach proof on $install"
    $installJava = Join-Path $install 'jre\bin\java.exe'
    $proofClassPath = "$modClasses;$testClasses;$(Get-GameClassPath $install)"
    $selfAttachOutput = & $installJava @gameVerificationFlags '-Djdk.attach.allowAttachSelf=true' -cp $proofClassPath campaignsmoothing.AttachProof $root
    $selfAttachOutput | Write-Host
    if ($LASTEXITCODE -eq 0 -and ($selfAttachOutput -match 'loads in-process instead')) { continue }
    if ($LASTEXITCODE -ne 0 -or ($selfAttachOutput -match 'through a helper process')) { throw "runtime attach proof failed on $install when the game allows self-attach" }
    $helperAttachOutput = & $installJava @gameVerificationFlags -cp $proofClassPath campaignsmoothing.AttachProof $root
    $helperAttachOutput | Write-Host
    if ($LASTEXITCODE -ne 0 -or -not ($helperAttachOutput -match 'through a helper process')) { throw "runtime attach proof failed on $install through the helper process" }
}

Write-Host "Built $modJar and the runtime patcher in $agentFolder"
