CREATE TABLE analyst_feedback (
    id             CHAR(36)     NOT NULL,
    user_id        CHAR(36)     NOT NULL,
    entity_type    VARCHAR(40)  NOT NULL,
    entity_id      CHAR(36)     NOT NULL,
    feedback_type  VARCHAR(40)  NOT NULL,
    body           TEXT         NOT NULL,
    source         VARCHAR(20)  NOT NULL DEFAULT 'ANALYST',
    created_at     TIMESTAMP(6) NOT NULL,
    updated_at     TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_analyst_feedback PRIMARY KEY (id),
    CONSTRAINT fk_analyst_feedback_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_analyst_feedback_entity CHECK (entity_type IN (
        'PROMISE', 'COMPANY_DEVELOPMENT', 'PROMISE_ASSESSMENT', 'COMPANY_ASSESSMENT'
    )),
    CONSTRAINT chk_analyst_feedback_type CHECK (feedback_type IN (
        'DISAGREEMENT', 'CORRECTION', 'ADDITIONAL_CONTEXT', 'APPROVAL'
    )),
    CONSTRAINT chk_analyst_feedback_source CHECK (source = 'ANALYST')
);

CREATE INDEX idx_analyst_feedback_owner ON analyst_feedback (user_id, entity_type, entity_id);

CREATE TABLE assessment_overrides (
    id                  CHAR(36)     NOT NULL,
    user_id             CHAR(36)     NOT NULL,
    target_type         VARCHAR(40)  NOT NULL,
    target_id           CHAR(36)     NOT NULL,
    note                TEXT         NULL,
    progress            VARCHAR(40)  NULL,
    outcome             VARCHAR(40)  NULL,
    lifecycle_status    VARCHAR(20)  NULL,
    summary             TEXT         NULL,
    business_direction  TEXT         NULL,
    key_changes         TEXT         NULL,
    risks               TEXT         NULL,
    opportunities       TEXT         NULL,
    source              VARCHAR(20)  NOT NULL DEFAULT 'ANALYST',
    created_at          TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_assessment_overrides PRIMARY KEY (id),
    CONSTRAINT fk_assessment_overrides_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_assessment_overrides_target CHECK (target_type IN ('PROMISE_ASSESSMENT', 'COMPANY_ASSESSMENT')),
    CONSTRAINT chk_assessment_overrides_progress CHECK (
        progress IS NULL OR progress IN ('ON_TRACK', 'AT_RISK', 'BEHIND', 'INSUFFICIENT_EVIDENCE')
    ),
    CONSTRAINT chk_assessment_overrides_outcome CHECK (
        outcome IS NULL OR outcome IN ('ACHIEVED', 'PARTIALLY_ACHIEVED', 'MISSED', 'UNDETERMINED')
    ),
    CONSTRAINT chk_assessment_overrides_lifecycle CHECK (
        lifecycle_status IS NULL OR lifecycle_status IN ('ACTIVE', 'WITHDRAWN', 'CLOSED')
    ),
    CONSTRAINT chk_assessment_overrides_source CHECK (source = 'ANALYST')
);

CREATE INDEX idx_assessment_overrides_target ON assessment_overrides (target_type, target_id, created_at);
