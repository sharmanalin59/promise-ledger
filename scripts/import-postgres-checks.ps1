# Validation for import-postgres-data.ps1. These functions do not connect to Docker or PostgreSQL.

function Test-SimpleName([string]$Value, [string]$Pattern, [string]$Label) {
    if ($Value -notmatch $Pattern) {
        throw "Refusing import. $Label '$Value' is not a simple name."
    }
}

function Test-ImportRequest(
    [string]$Container,
    [string]$Database,
    [string]$User,
    [string]$ConfirmDatabase
) {
    Test-SimpleName $Container '^[A-Za-z0-9][A-Za-z0-9_.-]*$' "Container"
    Test-SimpleName $Database '^[A-Za-z_][A-Za-z0-9_]*$' "Database"
    Test-SimpleName $User '^[A-Za-z_][A-Za-z0-9_]*$' "User"

    if ([string]::IsNullOrWhiteSpace($ConfirmDatabase)) {
        throw "Refusing import. -ConfirmDatabase is required."
    }
    if ($ConfirmDatabase -cne $Database) {
        throw "Refusing import. -ConfirmDatabase must exactly match the target database '$Database'."
    }
    if ($Container -match '(?i)prod|production|live' -or $Database -match '(?i)prod|production|live') {
        throw "Refusing import. Container '$Container' or database '$Database' looks like a production target."
    }
}

function Test-LocalDockerEndpoint([string]$ContextName, [string]$Endpoint) {
    if ([string]::IsNullOrWhiteSpace($ContextName)) {
        throw "Refusing import. Docker context name is empty."
    }
    if ([string]::IsNullOrWhiteSpace($Endpoint)) {
        throw "Refusing import. Docker context '$ContextName' has no endpoint."
    }

    $value = $Endpoint.Trim()
    $lower = $value.ToLowerInvariant()
    if ($lower.StartsWith("unix://")) {
        return
    }
    # The local Docker Desktop pipe is npipe:////./pipe/<name>. A context name is not evidence.
    if ($lower -match '^npipe:////\./pipe/[a-z0-9_.-]+$') {
        return
    }
    throw "Refusing import. Docker context '$ContextName' endpoint '$value' is remote."
}

function Get-ComposePostgresTarget([string]$ComposeConfigJson) {
    if ([string]::IsNullOrWhiteSpace($ComposeConfigJson)) {
        throw "Refusing import. Compose configuration is empty."
    }
    $config = $ComposeConfigJson | ConvertFrom-Json
    $project = [string]$config.name
    if ([string]::IsNullOrWhiteSpace($project)) {
        throw "Refusing import. Compose configuration has no project name."
    }

    $found = @()
    foreach ($entry in $config.services.PSObject.Properties) {
        $image = [string]$entry.Value.image
        if ($image -match '(?i)pgvector|(^|/)postgres') {
            $found += [pscustomobject]@{
                Project = $project.Trim()
                Service = [string]$entry.Name
                Image = $image.Trim()
                ContainerName = [string]$entry.Value.container_name
            }
        }
    }
    if ($found.Count -ne 1) {
        throw "Refusing import. Compose configuration does not identify exactly one PostgreSQL service."
    }
    $target = $found[0]
    if ([string]::IsNullOrWhiteSpace($target.Service) -or
        [string]::IsNullOrWhiteSpace($target.Image) -or
        [string]::IsNullOrWhiteSpace($target.ContainerName)) {
        throw "Refusing import. Compose PostgreSQL service is missing its name, image, or container name."
    }
    return $target
}

function ConvertTo-ComparablePath([string]$Path) {
    if ([string]::IsNullOrWhiteSpace($Path)) {
        return ""
    }
    return [System.IO.Path]::GetFullPath($Path.Trim().Trim('"')).TrimEnd('\', '/')
}

function ConvertTo-ComparableImage([string]$Image) {
    $value = $Image.Trim()
    if ($value.ToLowerInvariant().StartsWith("docker.io/")) {
        $value = $value.Substring(10)
    }
    return $value
}

function Test-ComposePostgresTarget(
    [string]$Running,
    [string]$ActualContainer,
    [string]$ActualImage,
    [string]$ProjectLabel,
    [string]$ServiceLabel,
    [string]$ConfigFilesLabel,
    [string]$WorkingDirLabel,
    [string]$ExpectedContainer,
    [string]$ExpectedImage,
    [string]$ExpectedProject,
    [string]$ExpectedService,
    [string]$ExpectedConfigFile,
    [string]$ExpectedWorkingDir
) {
    if ($ActualContainer -cne $ExpectedContainer) {
        throw "Refusing import. Container '$ActualContainer' is not the Compose PostgreSQL container '$ExpectedContainer'."
    }
    if ("$Running".Trim().ToLowerInvariant() -ne "true") {
        throw "Refusing import. Container '$ActualContainer' is not running."
    }
    if ($ProjectLabel.Trim() -cne $ExpectedProject.Trim()) {
        throw "Refusing import. Container '$ActualContainer' Compose project '$ProjectLabel' is not '$ExpectedProject'."
    }
    if ($ServiceLabel.Trim() -cne $ExpectedService.Trim()) {
        throw "Refusing import. Container '$ActualContainer' Compose service '$ServiceLabel' is not '$ExpectedService'."
    }
    if ((ConvertTo-ComparableImage $ActualImage) -cne (ConvertTo-ComparableImage $ExpectedImage)) {
        throw "Refusing import. Container '$ActualContainer' image '$ActualImage' is not '$ExpectedImage'."
    }

    $expectedFile = ConvertTo-ComparablePath $ExpectedConfigFile
    $listed = @()
    foreach ($path in "$ConfigFilesLabel".Split(",")) {
        if (-not [string]::IsNullOrWhiteSpace($path)) {
            $listed += ConvertTo-ComparablePath $path
        }
    }
    if ($listed -notcontains $expectedFile) {
        throw "Refusing import. Container '$ActualContainer' was not created from '$ExpectedConfigFile'."
    }
    if ((ConvertTo-ComparablePath $WorkingDirLabel) -cne (ConvertTo-ComparablePath $ExpectedWorkingDir)) {
        throw "Refusing import. Container '$ActualContainer' working directory is not '$ExpectedWorkingDir'."
    }
}
