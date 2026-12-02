ALTER TABLE company_assessments
    ADD COLUMN run_key VARCHAR(64) NOT NULL;

ALTER TABLE company_assessments
    ADD CONSTRAINT uk_company_assessments_run UNIQUE (company_id, assessment_type, period_start, period_end, run_key);

CREATE TABLE company_assessment_inputs (
    id                    CHAR(36)    NOT NULL,
    company_assessment_id CHAR(36)    NOT NULL,
    input_type            VARCHAR(40) NOT NULL,
    input_id              CHAR(36)    NOT NULL,
    CONSTRAINT pk_company_assessment_inputs PRIMARY KEY (id),
    CONSTRAINT uk_company_assessment_inputs UNIQUE (company_assessment_id, input_type, input_id),
    CONSTRAINT fk_company_assessment_inputs_assessment FOREIGN KEY (company_assessment_id)
        REFERENCES company_assessments (id) ON DELETE CASCADE,
    CONSTRAINT chk_company_assessment_inputs_type CHECK (input_type IN (
        'DEVELOPMENT', 'DEVELOPMENT_UPDATE', 'PROMISE', 'PROMISE_EVENT',
        'PROGRESS_OBSERVATION', 'PROMISE_ASSESSMENT', 'STATEMENT', 'EVIDENCE'
    ))
);

CREATE INDEX idx_company_assessment_inputs_assessment ON company_assessment_inputs (company_assessment_id);
