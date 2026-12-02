# Checks the import guards. This file does not call import-postgres-data.ps1 and does not run SQL.
$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "import-postgres-checks.ps1")

$failures = 0

function Assert-Throws([scriptblock]$Block, [string]$Name, [string]$ExpectedText) {
    try {
        & $Block
        Write-Output "FAIL $Name (no error)"
        $script:failures++
    }
    catch {
        $message = $_.Exception.Message
        if ($message -notlike "*$ExpectedText*") {
            Write-Output "FAIL $Name ($message)"
            $script:failures++
        }
        else {
            Write-Output "PASS $Name"
        }
    }
}

function Assert-Ok([scriptblock]$Block, [string]$Name) {
    try {
        & $Block
        Write-Output "PASS $Name"
    }
    catch {
        Write-Output "FAIL $Name ($($_.Exception.Message))"
        $script:failures++
    }
}

Assert-Throws {
    Test-ImportRequest -Container "promise-ledger-postgres" -Database "promiseledger" -User "promiseledger" -ConfirmDatabase ""
} "missing confirmation" "-ConfirmDatabase is required"

Assert-Throws {
    Test-ImportRequest -Container "promise-ledger-postgres" -Database "promiseledger" -User "promiseledger" -ConfirmDatabase "otherdb"
} "mismatched database" "exactly match"

Assert-Throws {
    Test-ImportRequest -Container "promise-ledger-postgres" -Database "production" -User "promiseledger" -ConfirmDatabase "production"
} "production-like database" "production target"

Assert-Throws {
    Test-ImportRequest -Container "my-live-db" -Database "promiseledger" -User "promiseledger" -ConfirmDatabase "promiseledger"
} "production-like container" "production target"

Assert-Ok {
    Test-ImportRequest -Container "promise-ledger-postgres" -Database "promiseledger" -User "promiseledger" -ConfirmDatabase "promiseledger"
} "local names pass the request check"

Assert-Throws {
    Test-LocalDockerEndpoint -ContextName "default" -Endpoint "tcp://192.0.2.10:2376"
} "remote Docker context named default" "is remote"

Assert-Throws {
    Test-LocalDockerEndpoint -ContextName "default" -Endpoint "ssh://builder@example.test"
} "ssh Docker endpoint" "is remote"

Assert-Throws {
    Test-LocalDockerEndpoint -ContextName "default" -Endpoint "tcp://127.0.0.1:2375"
} "tcp Docker endpoint" "is remote"

Assert-Throws {
    Test-LocalDockerEndpoint -ContextName "default" -Endpoint "npipe:////otherhost/pipe/docker_engine"
} "remote named pipe" "is remote"

Assert-Ok {
    Test-LocalDockerEndpoint -ContextName "default" -Endpoint "npipe:////./pipe/docker_engine"
} "local named pipe"

Assert-Ok {
    Test-LocalDockerEndpoint -ContextName "desktop" -Endpoint "unix:///var/run/docker.sock"
} "local unix socket"

$root = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $root "docker-compose.yml"
$contextName = @(& docker context show | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } | Select-Object -First 1)
$contextName = "$contextName".Trim()
$endpoint = @(& docker context inspect $contextName --format "{{.Endpoints.docker.Host}}" | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } | Select-Object -First 1)
$endpoint = "$endpoint".Trim()
Test-LocalDockerEndpoint -ContextName $contextName -Endpoint $endpoint
$composeOutput = @(& docker --context $contextName compose --project-directory $root -f $composeFile config --format json)
if ($LASTEXITCODE -ne 0 -or $composeOutput.Count -eq 0) {
    throw "Could not read the Compose configuration."
}
$composeJson = $composeOutput -join "`n"
$expected = Get-ComposePostgresTarget -ComposeConfigJson $composeJson
$config = $composeJson | ConvertFrom-Json
$service = $config.services.PSObject.Properties | Where-Object { $_.Name -ceq $expected.Service } | Select-Object -First 1
if ($null -eq $service) {
    throw "Parsed Compose service '$($expected.Service)' is not in the actual configuration."
}
if ($expected.Project -cne ([string]$config.name).Trim() -or
    $expected.Image -cne ([string]$service.Value.image).Trim() -or
    $expected.ContainerName -cne ([string]$service.Value.container_name).Trim()) {
    throw "Parsed Compose target does not match the actual project, image, or container name."
}
Write-Output "PASS compose configuration identifies project $($expected.Project), service $($expected.Service), image $($expected.Image), container $($expected.ContainerName)"

Assert-Throws {
    Test-ComposePostgresTarget -Running "true" -ActualContainer "not-the-compose-container" -ActualImage $expected.Image -ProjectLabel $expected.Project -ServiceLabel $expected.Service -ConfigFilesLabel $composeFile -WorkingDirLabel $root -ExpectedContainer $expected.ContainerName -ExpectedImage $expected.Image -ExpectedProject $expected.Project -ExpectedService $expected.Service -ExpectedConfigFile $composeFile -ExpectedWorkingDir $root
} "wrong container" "not the Compose PostgreSQL container"

Assert-Throws {
    Test-ComposePostgresTarget -Running "true" -ActualContainer $expected.ContainerName -ActualImage $expected.Image -ProjectLabel ($expected.Project + "-other") -ServiceLabel $expected.Service -ConfigFilesLabel $composeFile -WorkingDirLabel $root -ExpectedContainer $expected.ContainerName -ExpectedImage $expected.Image -ExpectedProject $expected.Project -ExpectedService $expected.Service -ExpectedConfigFile $composeFile -ExpectedWorkingDir $root
} "wrong Compose project" "Compose project"

Assert-Throws {
    Test-ComposePostgresTarget -Running "true" -ActualContainer $expected.ContainerName -ActualImage "not-the-compose-image:1" -ProjectLabel $expected.Project -ServiceLabel $expected.Service -ConfigFilesLabel $composeFile -WorkingDirLabel $root -ExpectedContainer $expected.ContainerName -ExpectedImage $expected.Image -ExpectedProject $expected.Project -ExpectedService $expected.Service -ExpectedConfigFile $composeFile -ExpectedWorkingDir $root
} "wrong image" "image"

Assert-Ok {
    $actualImage = $expected.Image
    if ($actualImage.ToLowerInvariant().StartsWith("docker.io/")) {
        $actualImage = $actualImage.Substring(10)
    }
    Test-ComposePostgresTarget -Running "true" -ActualContainer $expected.ContainerName -ActualImage ("docker.io/" + $actualImage) -ProjectLabel $expected.Project -ServiceLabel $expected.Service -ConfigFilesLabel $composeFile -WorkingDirLabel $root -ExpectedContainer $expected.ContainerName -ExpectedImage $expected.Image -ExpectedProject $expected.Project -ExpectedService $expected.Service -ExpectedConfigFile $composeFile -ExpectedWorkingDir $root
} "successful validation"

$import = Get-Content -Raw (Join-Path $PSScriptRoot "import-postgres-data.ps1")
function Get-Index([string]$Text, [string]$Needle) {
    $index = $Text.IndexOf($Needle)
    if ($index -lt 0) {
        throw "Import script is missing '$Needle'."
    }
    return $index
}
$order = @(
    (Get-Index $import 'Parameter(Mandatory = $true)'),
    (Get-Index $import 'Test-ImportRequest'),
    (Get-Index $import 'Test-LocalDockerEndpoint'),
    (Get-Index $import 'Get-ComposePostgresTarget'),
    (Get-Index $import '& docker --context $contextName inspect'),
    (Get-Index $import 'current_database()'),
    (Get-Index $import 'Verified Docker context'),
    (Get-Index $import 'TRUNCATE TABLE')
)
$sorted = @($order | Sort-Object)
for ($i = 0; $i -lt $order.Count; $i++) {
    if ($order[$i] -ne $sorted[$i]) {
        throw "Import script runs a later step before an earlier guard."
    }
}
if ($import -notmatch 'SELECT current_database\(\)') {
    throw "Import script does not verify current_database()."
}
$validatedAt = $import.IndexOf('Test-LocalDockerEndpoint')
$afterValidation = $import.Substring($validatedAt)
$dockerCommands = [regex]::Matches($afterValidation, '(?m)& docker\b[^\r\n]*')
if ($dockerCommands.Count -lt 1) {
    throw "Import script has no Docker commands after the context check."
}
foreach ($command in $dockerCommands) {
    if ($command.Value -notmatch '--context \$contextName') {
        throw "Docker command is not pinned to the validated context: $($command.Value.Trim())"
    }
}
foreach ($required in @('compose', 'inspect', 'exec', 'cp')) {
    $pinned = $false
    foreach ($command in $dockerCommands) {
        if ($command.Value -match ('\s' + [regex]::Escape($required) + '\b') -and $command.Value -match '--context \$contextName') {
            $pinned = $true
        }
    }
    if (-not $pinned) {
        throw "Import script does not pin docker $required to the validated context."
    }
}
Write-Output "PASS import script orders every guard before TRUNCATE and pins Docker commands to the validated context"

if ($failures -gt 0) {
    throw "$failures import check(s) failed."
}
Write-Output "All import checks passed."
