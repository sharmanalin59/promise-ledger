ALTER TABLE promise_assessments
    ADD COLUMN lifecycle_status VARCHAR(20) NOT NULL,
    ADD COLUMN outcome VARCHAR(40) NOT NULL,
    ADD COLUMN interpretation TEXT NULL,
    ADD COLUMN attribution VARCHAR(30) NULL,
    ADD COLUMN run_key VARCHAR(64) NOT NULL;

ALTER TABLE promise_assessments
    ADD CONSTRAINT chk_promise_assessments_lifecycle CHECK (
        lifecycle_status IN ('ACTIVE', 'WITHDRAWN', 'CLOSED')
    ),
    ADD CONSTRAINT chk_promise_assessments_outcome CHECK (
        outcome IN ('ACHIEVED', 'PARTIALLY_ACHIEVED', 'MISSED', 'UNDETERMINED')
    ),
    ADD CONSTRAINT chk_promise_assessments_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'EVIDENCE', 'INFERRED')
    ),
    ADD CONSTRAINT uk_promise_assessments_run UNIQUE (promise_id, period_start, period_end, run_key);
