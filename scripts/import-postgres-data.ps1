# Load a MySQL export into this repository's local Compose PostgreSQL database after Flyway has created the schema.
# The export directory is produced by export-mysql-data.ps1.
# This replaces rows. -ConfirmDatabase must match the target database name exactly.
param(
    [string]$Container = "promise-ledger-postgres",
    [string]$Database = $(if ($env:DB_NAME) { $env:DB_NAME } else { "promiseledger" }),
    [string]$User = $(if ($env:DB_USERNAME) { $env:DB_USERNAME } else { "promiseledger" }),
    [string]$Password = $(if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { "promiseledger" }),
    [string]$InDir = "mysql-export",
    [Parameter(Mandatory = $true)]
    [string]$ConfirmDatabase
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "import-postgres-checks.ps1")

Test-ImportRequest -Container $Container -Database $Database -User $User -ConfirmDatabase $ConfirmDatabase

$contextName = @(& docker context show | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } | Select-Object -First 1)
$contextName = "$contextName".Trim()
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($contextName)) {
    throw "Refusing import. Could not read the active Docker context."
}
$endpoint = @(& docker context inspect $contextName --format "{{.Endpoints.docker.Host}}" | Where-Object { -not [string]::IsNullOrWhiteSpace($_) } | Select-Object -First 1)
$endpoint = "$endpoint".Trim()
if ($LASTEXITCODE -ne 0) {
    throw "Refusing import. Could not read the Docker endpoint for context '$contextName'."
}
Test-LocalDockerEndpoint -ContextName $contextName -Endpoint $endpoint

$root = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $root "docker-compose.yml"
$composeOutput = @(& docker --context $contextName compose --project-directory $root -f $composeFile config --format json)
if ($LASTEXITCODE -ne 0 -or $composeOutput.Count -eq 0) {
    throw "Refusing import. Could not read the local Compose configuration."
}
$expected = Get-ComposePostgresTarget -ComposeConfigJson ($composeOutput -join "`n")
if ($Container -cne $expected.ContainerName) {
    throw "Refusing import. Container '$Container' is not the Compose PostgreSQL container '$($expected.ContainerName)'."
}

$format = '{{println .State.Running}}{{println .Config.Image}}{{println (index .Config.Labels "com.docker.compose.project")}}{{println (index .Config.Labels "com.docker.compose.service")}}{{println (index .Config.Labels "com.docker.compose.project.config_files")}}{{println (index .Config.Labels "com.docker.compose.project.working_dir")}}'
$inspected = @(& docker --context $contextName inspect $Container --format $format)
if ($LASTEXITCODE -ne 0 -or $inspected.Count -lt 6) {
    throw "Refusing import. Could not inspect container '$Container'."
}
Test-ComposePostgresTarget `
    -Running $inspected[0] `
    -ActualContainer $Container `
    -ActualImage $inspected[1] `
    -ProjectLabel $inspected[2] `
    -ServiceLabel $inspected[3] `
    -ConfigFilesLabel $inspected[4] `
    -WorkingDirLabel $inspected[5] `
    -ExpectedContainer $expected.ContainerName `
    -ExpectedImage $expected.Image `
    -ExpectedProject $expected.Project `
    -ExpectedService $expected.Service `
    -ExpectedConfigFile $composeFile `
    -ExpectedWorkingDir $root

function Invoke-Psql([string]$Sql) {
    & docker --context $contextName exec -e PGPASSWORD=$Password $Container psql -v ON_ERROR_STOP=1 -U $User -d $Database -c $Sql
    if ($LASTEXITCODE -ne 0) {
        throw "psql failed."
    }
}

$connected = & docker --context $contextName exec -e PGPASSWORD=$Password $Container psql -v ON_ERROR_STOP=1 -U $User -d $Database -tA -c "SELECT current_database();"
if ($LASTEXITCODE -ne 0) {
    throw "Refusing import. Could not read the current database in container '$Container'."
}
$connectedName = "$connected".Trim()
if ($connectedName -cne $ConfirmDatabase) {
    throw "Refusing import. Connected database '$connectedName' does not match -ConfirmDatabase '$ConfirmDatabase'."
}

Write-Output "Verified Docker context '$contextName' ($endpoint), container '$Container', database '$connectedName'."

Invoke-Psql "TRUNCATE TABLE legacy_migration_notes, evidence, promises, transcripts, users, companies CASCADE;"

$copies = [ordered]@{
    "companies.tsv" = "COPY companies (id, name, ticker, created_at, updated_at) FROM '/tmp/promise-ledger-import.tsv' WITH (FORMAT text)"
    "users.tsv" = "COPY users (id, username, password_hash, created_at, updated_at) FROM '/tmp/promise-ledger-import.tsv' WITH (FORMAT text)"
    "transcripts.tsv" = "COPY transcripts (id, company_id, fiscal_year, fiscal_quarter, text, created_at, updated_at, extraction_status, extraction_error) FROM '/tmp/promise-ledger-import.tsv' WITH (FORMAT text)"
    "promises.tsv" = "COPY promises (id, transcript_id, statement, source_quote, category, importance, progress_percent, timeframe, status, created_at, updated_at) FROM '/tmp/promise-ledger-import.tsv' WITH (FORMAT text)"
    "evidence.tsv" = "COPY evidence (id, promise_id, source_type, text, confidence, created_at, updated_at) FROM '/tmp/promise-ledger-import.tsv' WITH (FORMAT text)"
}

foreach ($name in $copies.Keys) {
    & docker --context $contextName cp (Join-Path $InDir $name) "${Container}:/tmp/promise-ledger-import.tsv"
    if ($LASTEXITCODE -ne 0) {
        throw "Could not copy $name into $Container."
    }
    Invoke-Psql $copies[$name]
    Write-Output $name
}

& docker --context $contextName exec $Container rm -f /tmp/promise-ledger-import.tsv
Invoke-Psql "UPDATE promises SET discovered_at = created_at; SELECT map_legacy_promises();"
