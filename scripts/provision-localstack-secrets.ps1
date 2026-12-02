# Creates or updates Promise Ledger provider secrets in the local LocalStack container.
# Values come from the process environment, then from an ignored local-secrets.env file.
# This script never prints secret values.

$ErrorActionPreference = "Stop"
$container = "promise-ledger-localstack"
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root "local-secrets.env"

function Read-LocalFile([string]$name) {
	if (-not (Test-Path $envFile)) {
		return $null
	}
	foreach ($line in Get-Content $envFile) {
		$trimmed = $line.Trim()
		if ($trimmed.Length -eq 0 -or $trimmed.StartsWith("#")) {
			continue
		}
		$parts = $trimmed.Split("=", 2)
		if ($parts.Length -eq 2 -and $parts[0].Trim() -eq $name) {
			return $parts[1].Trim()
		}
	}
	return $null
}

function Resolve-Value([string]$name) {
	$value = [Environment]::GetEnvironmentVariable($name)
	if ([string]::IsNullOrWhiteSpace($value)) {
		$value = Read-LocalFile $name
	}
	if ([string]::IsNullOrWhiteSpace($value) -or $value -eq "replace-me") {
		return $null
	}
	return $value
}

function Set-LocalSecret([string]$secretId, [string]$envName) {
	$value = Resolve-Value $envName
	if ($null -eq $value) {
		Write-Host "Skipping $secretId ($envName is not set)."
		return
	}
	$running = docker inspect -f "{{.State.Running}}" $container 2>$null
	if ($running -ne "true") {
		throw "LocalStack container '$container' is not running. Start it with: docker compose up -d --wait"
	}
	$previous = $ErrorActionPreference
	$ErrorActionPreference = "Continue"
	docker exec $container awslocal secretsmanager describe-secret --secret-id $secretId 1>$null 2>$null
	$exists = $LASTEXITCODE -eq 0
	$ErrorActionPreference = $previous
	$temp = Join-Path $env:TEMP ("pl-secret-" + [guid]::NewGuid().ToString() + ".txt")
	try {
		[System.IO.File]::WriteAllText($temp, $value)
		docker cp $temp "${container}:/tmp/pl-secret.txt" 1>$null
		if ($LASTEXITCODE -ne 0) {
			throw "Could not copy secret $secretId into LocalStack."
		}
		if ($exists) {
			docker exec $container awslocal secretsmanager put-secret-value --secret-id $secretId --secret-string file:///tmp/pl-secret.txt 1>$null
		}
		else {
			docker exec $container awslocal secretsmanager create-secret --name $secretId --secret-string file:///tmp/pl-secret.txt 1>$null
		}
		if ($LASTEXITCODE -ne 0) {
			throw "Could not write secret $secretId."
		}
	}
	finally {
		Remove-Item $temp -ErrorAction SilentlyContinue
		docker exec $container rm -f /tmp/pl-secret.txt 1>$null 2>$null
	}
	Write-Host "Provisioned $secretId"
}

Set-LocalSecret "promise-ledger/anthropic-api-key" "ANTHROPIC_API_KEY"
Set-LocalSecret "promise-ledger/gemini-api-key" "GEMINI_API_KEY"
Set-LocalSecret "promise-ledger/xai-api-key" "XAI_API_KEY"
