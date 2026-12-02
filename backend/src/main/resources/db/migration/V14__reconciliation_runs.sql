ALTER TABLE promise_assessments
    ADD COLUMN regeneration_reason TEXT NULL,
    ADD COLUMN trigger_transcript_id CHAR(36) NULL,
    ADD COLUMN trigger_run_id CHAR(36) NULL,
    ADD COLUMN superseded_version INT NULL;

ALTER TABLE promise_assessments
    ADD CONSTRAINT fk_promise_assessments_trigger_transcript FOREIGN KEY (trigger_transcript_id)
        REFERENCES transcripts (id) ON DELETE SET NULL;

ALTER TABLE company_assessments
    ADD COLUMN regeneration_reason TEXT NULL,
    ADD COLUMN trigger_transcript_id CHAR(36) NULL,
    ADD COLUMN trigger_run_id CHAR(36) NULL,
    ADD COLUMN superseded_version INT NULL;

ALTER TABLE company_assessments
    ADD CONSTRAINT fk_company_assessments_trigger_transcript FOREIGN KEY (trigger_transcript_id)
        REFERENCES transcripts (id) ON DELETE SET NULL;

CREATE TABLE reconciliation_runs (
    id                CHAR(36)     NOT NULL,
    company_id        CHAR(36)     NOT NULL,
    transcript_id     CHAR(36)     NOT NULL,
    extraction_run_id CHAR(36)     NULL,
    fiscal_year       INT          NOT NULL,
    fiscal_quarter    INT          NOT NULL,
    trigger_reason    VARCHAR(40)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    error_detail      TEXT         NULL,
    started_at        TIMESTAMP(6) NOT NULL,
    finished_at       TIMESTAMP(6) NULL,
    statements_considered INT      NOT NULL,
    candidates_retrieved  INT      NOT NULL,
    accepted_count    INT          NOT NULL,
    unrelated_count   INT          NOT NULL,
    uncertain_count   INT          NOT NULL,
    created_count     INT          NOT NULL,
    skipped_count     INT          NOT NULL,
    failure_count     INT          NOT NULL,
    CONSTRAINT pk_reconciliation_runs PRIMARY KEY (id),
    CONSTRAINT fk_reconciliation_runs_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_reconciliation_runs_transcript FOREIGN KEY (transcript_id) REFERENCES transcripts (id) ON DELETE CASCADE,
    CONSTRAINT chk_reconciliation_runs_quarter CHECK (fiscal_quarter BETWEEN 1 AND 4),
    CONSTRAINT chk_reconciliation_runs_status CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED')),
    CONSTRAINT chk_reconciliation_runs_trigger CHECK (trigger_reason IN ('TRANSCRIPT_EXTRACTED', 'RETRY'))
);

CREATE INDEX idx_reconciliation_runs_transcript ON reconciliation_runs (transcript_id, started_at);
CREATE INDEX idx_reconciliation_runs_company ON reconciliation_runs (company_id, started_at);

CREATE TABLE reconciliation_run_scans (
    id             CHAR(36)    NOT NULL,
    run_id         CHAR(36)    NOT NULL,
    direction      VARCHAR(10) NOT NULL,
    transcript_id  CHAR(36)    NOT NULL,
    fiscal_year    INT         NOT NULL,
    fiscal_quarter INT         NOT NULL,
    CONSTRAINT pk_reconciliation_run_scans PRIMARY KEY (id),
    CONSTRAINT fk_reconciliation_run_scans_run FOREIGN KEY (run_id) REFERENCES reconciliation_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_reconciliation_run_scans_transcript FOREIGN KEY (transcript_id) REFERENCES transcripts (id) ON DELETE CASCADE,
    CONSTRAINT chk_reconciliation_run_scans_direction CHECK (direction IN ('BACKWARD', 'FORWARD')),
    CONSTRAINT uk_reconciliation_run_scans UNIQUE (run_id, direction, transcript_id)
);

CREATE INDEX idx_reconciliation_run_scans_run ON reconciliation_run_scans (run_id, direction);
