ALTER TABLE company_developments
    ADD COLUMN attribution VARCHAR(30) NULL;

ALTER TABLE company_developments
    ADD CONSTRAINT chk_company_developments_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'EVIDENCE', 'INFERRED')
    );

ALTER TABLE development_updates
    ADD COLUMN attribution VARCHAR(30) NULL;

ALTER TABLE development_updates
    ADD CONSTRAINT chk_development_updates_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'EVIDENCE', 'INFERRED')
    );

ALTER TABLE promise_developments
    ADD COLUMN attribution VARCHAR(30) NULL;

ALTER TABLE promise_developments
    ADD CONSTRAINT chk_promise_developments_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'EVIDENCE', 'INFERRED')
    );

CREATE TABLE development_reconciliations (
    id                     CHAR(36)     NOT NULL,
    statement_reference_id CHAR(36)     NOT NULL,
    outcome                VARCHAR(40)  NOT NULL,
    development_id         CHAR(36)     NULL,
    attribution            VARCHAR(30)  NULL,
    candidate_count        INT          NOT NULL,
    reason                 TEXT         NULL,
    run_id                 CHAR(36)     NULL,
    created_at             TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_development_reconciliations PRIMARY KEY (id),
    CONSTRAINT uk_development_reconciliations_statement UNIQUE (statement_reference_id),
    CONSTRAINT fk_development_reconciliations_statement FOREIGN KEY (statement_reference_id)
        REFERENCES statement_references (id) ON DELETE CASCADE,
    CONSTRAINT fk_development_reconciliations_development FOREIGN KEY (development_id)
        REFERENCES company_developments (id) ON DELETE SET NULL,
    CONSTRAINT chk_development_reconciliations_outcome CHECK (outcome IN (
        'NEW_DEVELOPMENT', 'UPDATE', 'RESOLUTION', 'UNRELATED', 'REVIEW_REQUIRED'
    )),
    CONSTRAINT chk_development_reconciliations_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'EVIDENCE', 'INFERRED')
    )
);

CREATE INDEX idx_development_reconciliations_development ON development_reconciliations (development_id);
