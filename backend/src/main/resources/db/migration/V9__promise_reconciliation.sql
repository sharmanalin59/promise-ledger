CREATE TABLE promise_embeddings (
    promise_id   CHAR(36)     NOT NULL,
    embedding    vector(768)  NOT NULL,
    model        VARCHAR(100) NOT NULL,
    content_hash VARCHAR(64)  NOT NULL,
    updated_at   TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_promise_embeddings PRIMARY KEY (promise_id),
    CONSTRAINT fk_promise_embeddings_promise FOREIGN KEY (promise_id) REFERENCES promises (id) ON DELETE CASCADE
);

CREATE INDEX idx_promise_embeddings_hnsw
    ON promise_embeddings USING hnsw (embedding vector_cosine_ops);

CREATE TABLE promise_reconciliations (
    id                     CHAR(36)    NOT NULL,
    statement_reference_id CHAR(36)    NOT NULL,
    outcome                VARCHAR(40) NOT NULL,
    promise_id             CHAR(36)    NULL,
    retrieval_mode         VARCHAR(20) NOT NULL,
    candidate_count        INT         NOT NULL,
    reason                 TEXT        NULL,
    run_id                 CHAR(36)    NULL,
    created_at             TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_promise_reconciliations PRIMARY KEY (id),
    CONSTRAINT uk_promise_reconciliations_statement UNIQUE (statement_reference_id),
    CONSTRAINT fk_promise_reconciliations_statement FOREIGN KEY (statement_reference_id)
        REFERENCES statement_references (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_reconciliations_promise FOREIGN KEY (promise_id)
        REFERENCES promises (id) ON DELETE SET NULL,
    CONSTRAINT chk_promise_reconciliations_outcome CHECK (outcome IN (
        'NEW_PROMISE', 'SAME_PROMISE_OR_REAFFIRMATION', 'REVISED_PROMISE', 'PROGRESS_UPDATE',
        'CONTRADICTION', 'WITHDRAWAL_OR_CLOSURE', 'UNRELATED', 'REVIEW_REQUIRED'
    )),
    CONSTRAINT chk_promise_reconciliations_mode CHECK (retrieval_mode IN ('STRUCTURED', 'SEMANTIC', 'HYBRID'))
);

CREATE INDEX idx_promise_reconciliations_promise ON promise_reconciliations (promise_id);
