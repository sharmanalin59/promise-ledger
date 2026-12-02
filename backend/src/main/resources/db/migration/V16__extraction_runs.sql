-- SCRUM-31 extraction-run tracking. V5 on this branch is transcript extraction status,
-- so this table is added after V1–V15 instead of replacing that migration.
CREATE TABLE extraction_runs (
    id                  CHAR(36)       NOT NULL,
    transcript_id       CHAR(36)       NOT NULL,
    provider            VARCHAR(40)    NOT NULL,
    model               VARCHAR(100)   NOT NULL,
    attempt_count       INT            NOT NULL,
    input_tokens        INT            NULL,
    output_tokens       INT            NULL,
    estimated_cost_usd  DECIMAL(12, 6) NULL,
    latency_ms          BIGINT         NOT NULL,
    failure_category    VARCHAR(40)    NULL,
    status              VARCHAR(20)    NOT NULL,
    created_at          TIMESTAMP(6)   NOT NULL,
    CONSTRAINT pk_extraction_runs PRIMARY KEY (id),
    CONSTRAINT fk_extraction_runs_transcript FOREIGN KEY (transcript_id) REFERENCES transcripts (id),
    CONSTRAINT chk_extraction_runs_status CHECK (status IN ('SUCCESS', 'FAILED')),
    CONSTRAINT chk_extraction_runs_failure_category CHECK (
        failure_category IS NULL OR failure_category IN (
            'TIMEOUT', 'RATE_LIMITED', 'TRANSIENT', 'CLIENT_ERROR', 'CIRCUIT_OPEN', 'INPUT_TOO_LARGE',
            'TRUNCATED', 'UNREADABLE', 'NOT_CONFIGURED', 'BUSY', 'PERSISTENCE', 'INVALID_OUTPUT'
        )
    )
);

CREATE INDEX idx_extraction_runs_transcript_id ON extraction_runs (transcript_id);
