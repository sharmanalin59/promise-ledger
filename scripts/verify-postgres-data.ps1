# Print row counts and fail when a migrated row has no parent or a unique key is repeated.
param(
    [string]$Container = "promise-ledger-postgres",
    [string]$Database = $(if ($env:DB_NAME) { $env:DB_NAME } else { "promiseledger" }),
    [string]$User = $(if ($env:DB_USERNAME) { $env:DB_USERNAME } else { "promiseledger" }),
    [string]$Password = $(if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { "promiseledger" })
)

$ErrorActionPreference = "Stop"
$sql = @"
SELECT 'companies' AS table_name, COUNT(*) AS row_count FROM companies
UNION ALL SELECT 'users', COUNT(*) FROM users
UNION ALL SELECT 'transcripts', COUNT(*) FROM transcripts
UNION ALL SELECT 'promises', COUNT(*) FROM promises
UNION ALL SELECT 'evidence', COUNT(*) FROM evidence
UNION ALL SELECT 'statement_references', COUNT(*) FROM statement_references
UNION ALL SELECT 'promise_events', COUNT(*) FROM promise_events
ORDER BY table_name;

SELECT ticker, name FROM companies ORDER BY ticker;

DO `$`$
DECLARE
    missing_count bigint;
BEGIN
    SELECT COUNT(*) INTO missing_count FROM transcripts t LEFT JOIN companies c ON c.id = t.company_id WHERE c.id IS NULL;
    IF missing_count > 0 THEN RAISE EXCEPTION 'transcripts without a company: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM promises p LEFT JOIN transcripts t ON t.id = p.transcript_id WHERE t.id IS NULL;
    IF missing_count > 0 THEN RAISE EXCEPTION 'promises without a transcript: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM evidence e LEFT JOIN promises p ON p.id = e.promise_id WHERE p.id IS NULL;
    IF missing_count > 0 THEN RAISE EXCEPTION 'evidence without a promise: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM (SELECT ticker FROM companies GROUP BY ticker HAVING COUNT(*) > 1) duplicated;
    IF missing_count > 0 THEN RAISE EXCEPTION 'duplicate company tickers: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM (SELECT username FROM users GROUP BY username HAVING COUNT(*) > 1) duplicated;
    IF missing_count > 0 THEN RAISE EXCEPTION 'duplicate usernames: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM (
        SELECT company_id, fiscal_year, fiscal_quarter FROM transcripts
        GROUP BY company_id, fiscal_year, fiscal_quarter HAVING COUNT(*) > 1
    ) duplicated;
    IF missing_count > 0 THEN RAISE EXCEPTION 'duplicate transcript quarters: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM promises p
        WHERE NOT EXISTS (
            SELECT 1 FROM promise_events e WHERE e.promise_id = p.id AND e.event_type = 'CREATED'
        );
    IF missing_count > 0 THEN RAISE EXCEPTION 'promises without a CREATED event: %', missing_count; END IF;
    SELECT COUNT(*) INTO missing_count FROM transcripts WHERE content_hash IS NULL OR content_hash = '';
    IF missing_count > 0 THEN RAISE EXCEPTION 'transcripts without a content hash: %', missing_count; END IF;
END
`$`$;
"@

$env:PGPASSWORD = $Password
try {
    & docker exec -e PGPASSWORD=$Password $Container psql -v ON_ERROR_STOP=1 -U $User -d $Database -c $sql
    if ($LASTEXITCODE -ne 0) {
        throw "Verification failed."
    }
}
finally {
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}
