# Export Promise Ledger tables from the existing MySQL container.
# Run this before removing that container. Files are MySQL batch text:
# tab-separated, \N for NULL, and newlines inside a field written as \n.
param(
    [string]$Container = "promise-ledger-mysql-1",
    [string]$Database = $(if ($env:DB_NAME) { $env:DB_NAME } else { "promiseledger" }),
    [string]$User = $(if ($env:DB_USERNAME) { $env:DB_USERNAME } else { "promiseledger" }),
    [string]$Password = $(if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { "promiseledger" }),
    [string]$OutDir = "mysql-export"
)

$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$queries = [ordered]@{
    "companies.tsv" = "SELECT id, name, ticker, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f'), DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') FROM companies"
    "users.tsv" = "SELECT id, username, password_hash, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f'), DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') FROM users"
    "transcripts.tsv" = "SELECT id, company_id, fiscal_year, fiscal_quarter, text, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f'), DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f'), extraction_status, extraction_error FROM transcripts"
    "promises.tsv" = "SELECT id, transcript_id, statement, source_quote, category, importance, progress_percent, timeframe, status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f'), DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') FROM promises"
    "evidence.tsv" = "SELECT id, promise_id, source_type, text, confidence, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f'), DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') FROM evidence"
}

$utf8 = New-Object System.Text.UTF8Encoding $false
foreach ($name in $queries.Keys) {
    $output = & docker exec $Container mysql --batch --skip-column-names --user=$User --password=$Password --database=$Database --execute=$queries[$name] 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Could not export $name from container '$Container'."
    }
    $lines = @($output | Where-Object { $_ -is [string] -and $_ -notmatch "Using a password on the command line" })
    $text = ""
    if ($lines.Count -gt 0) {
        $text = ($lines -join "`n") + "`n"
    }
    [System.IO.File]::WriteAllText((Join-Path $OutDir $name), $text, $utf8)
    Write-Output "$name $($lines.Count)"
}
