-- Domain model described in docs/08_DOMAIN_SCHEMA.md.
-- Existing transcript and promise rows are mapped. Missing legacy facts stay null and are recorded in legacy_migration_notes.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

ALTER TABLE transcripts
    ADD COLUMN content_hash VARCHAR(64) NOT NULL DEFAULT '',
    ADD COLUMN ingestion_status VARCHAR(20) NOT NULL DEFAULT 'STORED',
    ADD CONSTRAINT chk_transcripts_ingestion_status CHECK (ingestion_status IN ('STORED', 'REJECTED'));

UPDATE transcripts
SET content_hash = encode(digest(convert_to(text, 'UTF8'), 'sha256'), 'hex')
WHERE content_hash = '';

CREATE INDEX idx_transcripts_content_hash ON transcripts (content_hash);

ALTER TABLE promises
    ADD COLUMN target VARCHAR(255) NULL,
    ADD COLUMN metric VARCHAR(255) NULL,
    ADD COLUMN project VARCHAR(255) NULL,
    ADD COLUMN segment VARCHAR(255) NULL,
    ADD COLUMN deadline DATE NULL,
    ADD COLUMN origin_date DATE NULL,
    ADD COLUMN discovered_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    ADD CONSTRAINT chk_promises_lifecycle_status CHECK (
        lifecycle_status IN ('OPEN', 'REAFFIRMED', 'REVISED', 'WITHDRAWN', 'CLOSED')
    );

UPDATE promises
SET discovered_at = created_at;

CREATE TABLE statement_references (
    id                   CHAR(36)      NOT NULL,
    source_document_id   CHAR(36)      NOT NULL,
    exact_text           TEXT          NOT NULL,
    speaker              VARCHAR(255)  NULL,
    speaker_role         VARCHAR(255)  NULL,
    fiscal_year          INT           NOT NULL,
    fiscal_quarter       INT           NOT NULL,
    source_location      VARCHAR(255)  NULL,
    extraction_metadata  TEXT          NULL,
    confidence           DECIMAL(5, 4) NULL,
    created_at           TIMESTAMP(6)  NOT NULL,
    CONSTRAINT pk_statement_references PRIMARY KEY (id),
    CONSTRAINT fk_statement_references_source FOREIGN KEY (source_document_id) REFERENCES transcripts (id) ON DELETE RESTRICT,
    CONSTRAINT chk_statement_references_exact_text CHECK (btrim(exact_text) <> ''),
    CONSTRAINT chk_statement_references_fiscal_quarter CHECK (fiscal_quarter BETWEEN 1 AND 4),
    CONSTRAINT chk_statement_references_confidence CHECK (
        confidence IS NULL OR (confidence >= 0.0000 AND confidence <= 1.0000)
    )
);

CREATE INDEX idx_statement_references_source ON statement_references (source_document_id);

CREATE TABLE promise_events (
    id              CHAR(36)     NOT NULL,
    promise_id      CHAR(36)     NOT NULL,
    event_type      VARCHAR(32)  NOT NULL,
    previous_terms  TEXT         NULL,
    new_terms       TEXT         NULL,
    reason          TEXT         NULL,
    occurred_at     TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_promise_events PRIMARY KEY (id),
    CONSTRAINT fk_promise_events_promise FOREIGN KEY (promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT chk_promise_events_type CHECK (
        event_type IN ('CREATED', 'REAFFIRMED', 'REVISED', 'DEADLINE_EXTENDED', 'WITHDRAWN', 'CLOSED')
    )
);

CREATE INDEX idx_promise_events_promise ON promise_events (promise_id, occurred_at);

CREATE UNIQUE INDEX uk_promise_events_one_created
    ON promise_events (promise_id)
    WHERE event_type = 'CREATED';

CREATE TABLE promise_event_statements (
    promise_event_id       CHAR(36) NOT NULL,
    statement_reference_id CHAR(36) NOT NULL,
    CONSTRAINT pk_promise_event_statements PRIMARY KEY (promise_event_id, statement_reference_id),
    CONSTRAINT fk_promise_event_statements_event FOREIGN KEY (promise_event_id) REFERENCES promise_events (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_event_statements_reference FOREIGN KEY (statement_reference_id) REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE TABLE progress_observations (
    id                CHAR(36)      NOT NULL,
    promise_id        CHAR(36)      NOT NULL,
    observed_at       TIMESTAMP(6)  NOT NULL,
    summary           TEXT          NOT NULL,
    progress_percent  DECIMAL(5, 2) NULL,
    CONSTRAINT pk_progress_observations PRIMARY KEY (id),
    CONSTRAINT fk_progress_observations_promise FOREIGN KEY (promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT chk_progress_observations_percent CHECK (
        progress_percent IS NULL OR (progress_percent >= 0.00 AND progress_percent <= 100.00)
    )
);

CREATE INDEX idx_progress_observations_promise ON progress_observations (promise_id, observed_at);

CREATE TABLE progress_observation_statements (
    progress_observation_id CHAR(36) NOT NULL,
    statement_reference_id  CHAR(36) NOT NULL,
    CONSTRAINT pk_progress_observation_statements PRIMARY KEY (progress_observation_id, statement_reference_id),
    CONSTRAINT fk_progress_observation_statements_observation FOREIGN KEY (progress_observation_id) REFERENCES progress_observations (id) ON DELETE CASCADE,
    CONSTRAINT fk_progress_observation_statements_reference FOREIGN KEY (statement_reference_id) REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE TABLE promise_assessments (
    id           CHAR(36)      NOT NULL,
    promise_id   CHAR(36)      NOT NULL,
    period_start DATE          NOT NULL,
    period_end   DATE          NOT NULL,
    status       VARCHAR(40)   NOT NULL,
    explanation  TEXT          NOT NULL,
    confidence   DECIMAL(5, 4) NULL,
    uncertainty  TEXT          NULL,
    version      INT           NOT NULL,
    generated_at TIMESTAMP(6)  NOT NULL,
    CONSTRAINT pk_promise_assessments PRIMARY KEY (id),
    CONSTRAINT fk_promise_assessments_promise FOREIGN KEY (promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT uk_promise_assessments_version UNIQUE (promise_id, period_start, period_end, version),
    CONSTRAINT chk_promise_assessments_period CHECK (period_end >= period_start),
    CONSTRAINT chk_promise_assessments_version CHECK (version >= 1),
    CONSTRAINT chk_promise_assessments_confidence CHECK (
        confidence IS NULL OR (confidence >= 0.0000 AND confidence <= 1.0000)
    )
);

CREATE INDEX idx_promise_assessments_promise ON promise_assessments (promise_id, period_start, version);

CREATE TABLE promise_assessment_statements (
    promise_assessment_id  CHAR(36) NOT NULL,
    statement_reference_id CHAR(36) NOT NULL,
    CONSTRAINT pk_promise_assessment_statements PRIMARY KEY (promise_assessment_id, statement_reference_id),
    CONSTRAINT fk_promise_assessment_statements_assessment FOREIGN KEY (promise_assessment_id) REFERENCES promise_assessments (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_assessment_statements_reference FOREIGN KEY (statement_reference_id) REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE TABLE company_developments (
    id                  CHAR(36)     NOT NULL,
    company_id          CHAR(36)     NOT NULL,
    development_type    VARCHAR(100) NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    impact_direction    VARCHAR(20)  NULL,
    impact_areas        TEXT         NULL,
    event_date          DATE         NULL,
    first_reported_date DATE         NULL,
    description         TEXT         NOT NULL,
    created_at          TIMESTAMP(6) NOT NULL,
    updated_at          TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_company_developments PRIMARY KEY (id),
    CONSTRAINT fk_company_developments_company FOREIGN KEY (company_id) REFERENCES companies (id) ON DELETE RESTRICT,
    CONSTRAINT chk_company_developments_status CHECK (status IN ('OPEN', 'ONGOING', 'RESOLVED', 'WITHDRAWN')),
    CONSTRAINT chk_company_developments_impact CHECK (
        impact_direction IS NULL OR impact_direction IN ('POSITIVE', 'NEGATIVE', 'MIXED', 'UNKNOWN')
    )
);

CREATE INDEX idx_company_developments_company ON company_developments (company_id, status);

CREATE TABLE development_updates (
    id             CHAR(36)     NOT NULL,
    development_id CHAR(36)     NOT NULL,
    reported_at    TIMESTAMP(6) NOT NULL,
    summary        TEXT         NOT NULL,
    CONSTRAINT pk_development_updates PRIMARY KEY (id),
    CONSTRAINT fk_development_updates_development FOREIGN KEY (development_id) REFERENCES company_developments (id) ON DELETE CASCADE
);

CREATE INDEX idx_development_updates_development ON development_updates (development_id, reported_at);

CREATE TABLE development_update_statements (
    development_update_id  CHAR(36) NOT NULL,
    statement_reference_id CHAR(36) NOT NULL,
    CONSTRAINT pk_development_update_statements PRIMARY KEY (development_update_id, statement_reference_id),
    CONSTRAINT fk_development_update_statements_update FOREIGN KEY (development_update_id) REFERENCES development_updates (id) ON DELETE CASCADE,
    CONSTRAINT fk_development_update_statements_reference FOREIGN KEY (statement_reference_id) REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE TABLE promise_developments (
    id                CHAR(36)      NOT NULL,
    promise_id        CHAR(36)      NOT NULL,
    development_id    CHAR(36)      NOT NULL,
    relationship_type VARCHAR(20)   NOT NULL,
    explanation       TEXT          NULL,
    confidence        DECIMAL(5, 4) NULL,
    CONSTRAINT pk_promise_developments PRIMARY KEY (id),
    CONSTRAINT fk_promise_developments_promise FOREIGN KEY (promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_developments_development FOREIGN KEY (development_id) REFERENCES company_developments (id) ON DELETE CASCADE,
    CONSTRAINT uk_promise_developments UNIQUE (promise_id, development_id, relationship_type),
    CONSTRAINT chk_promise_developments_type CHECK (
        relationship_type IN ('AFFECTS', 'ENABLES', 'BLOCKS', 'CONTRADICTS')
    ),
    CONSTRAINT chk_promise_developments_confidence CHECK (
        confidence IS NULL OR (confidence >= 0.0000 AND confidence <= 1.0000)
    )
);

CREATE TABLE company_assessments (
    id                  CHAR(36)     NOT NULL,
    company_id          CHAR(36)     NOT NULL,
    assessment_type     VARCHAR(40)  NOT NULL,
    period_start        DATE         NOT NULL,
    period_end          DATE         NOT NULL,
    generated_at        TIMESTAMP(6) NOT NULL,
    version             INT          NOT NULL,
    summary             TEXT         NOT NULL,
    business_direction  TEXT         NULL,
    key_changes         TEXT         NULL,
    inferred_meaning    TEXT         NULL,
    risks               TEXT         NULL,
    opportunities       TEXT         NULL,
    review_status       VARCHAR(20)  NOT NULL,
    CONSTRAINT pk_company_assessments PRIMARY KEY (id),
    CONSTRAINT fk_company_assessments_company FOREIGN KEY (company_id) REFERENCES companies (id) ON DELETE RESTRICT,
    CONSTRAINT uk_company_assessments_version UNIQUE (company_id, assessment_type, period_start, period_end, version),
    CONSTRAINT chk_company_assessments_period CHECK (period_end >= period_start),
    CONSTRAINT chk_company_assessments_version CHECK (version >= 1)
);

CREATE INDEX idx_company_assessments_company ON company_assessments (company_id, assessment_type, period_start, version);

CREATE TABLE legacy_migration_notes (
    id          CHAR(36)    NOT NULL,
    entity_type VARCHAR(40) NOT NULL,
    entity_id   CHAR(36)    NOT NULL,
    note        TEXT        NOT NULL,
    CONSTRAINT pk_legacy_migration_notes PRIMARY KEY (id)
);

CREATE INDEX idx_legacy_migration_notes_entity ON legacy_migration_notes (entity_type, entity_id);

CREATE OR REPLACE FUNCTION map_legacy_promises() RETURNS void
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE transcripts
    SET content_hash = encode(digest(convert_to(text, 'UTF8'), 'sha256'), 'hex')
    WHERE content_hash = '';

    INSERT INTO statement_references (
        id, source_document_id, exact_text, fiscal_year, fiscal_quarter, created_at
    )
    SELECT p.id, p.transcript_id, p.source_quote, t.fiscal_year, t.fiscal_quarter, p.created_at
    FROM promises p
    JOIN transcripts t ON t.id = p.transcript_id
    WHERE p.source_quote IS NOT NULL
      AND btrim(p.source_quote) <> ''
      AND NOT EXISTS (SELECT 1 FROM statement_references s WHERE s.id = p.id);

    INSERT INTO promise_events (id, promise_id, event_type, previous_terms, new_terms, reason, occurred_at)
    SELECT gen_random_uuid()::text,
           p.id,
           'CREATED',
           NULL,
           p.statement || ' | importance=' || p.importance || ' | timeframe=' || COALESCE(p.timeframe, ''),
           'Created from the legacy promise row. No earlier revision was stored.',
           p.created_at
    FROM promises p
    WHERE NOT EXISTS (
        SELECT 1 FROM promise_events e WHERE e.promise_id = p.id AND e.event_type = 'CREATED'
    );

    INSERT INTO promise_event_statements (promise_event_id, statement_reference_id)
    SELECT e.id, p.id
    FROM promise_events e
    JOIN promises p ON p.id = e.promise_id
    JOIN statement_references s ON s.id = p.id
    WHERE e.event_type = 'CREATED'
      AND NOT EXISTS (
          SELECT 1 FROM promise_event_statements link
          WHERE link.promise_event_id = e.id AND link.statement_reference_id = p.id
      );

    INSERT INTO progress_observations (id, promise_id, observed_at, summary, progress_percent)
    SELECT gen_random_uuid()::text,
           p.id,
           p.created_at,
           'Legacy progress percent was stored without a narrative.',
           p.progress_percent
    FROM promises p
    WHERE p.progress_percent IS NOT NULL
      AND NOT EXISTS (SELECT 1 FROM progress_observations o WHERE o.promise_id = p.id);

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'transcript', t.id,
           'content_hash is the SHA-256 of the stored text. ingestion_status is STORED because the row was already saved.'
    FROM transcripts t
    WHERE NOT EXISTS (
        SELECT 1 FROM legacy_migration_notes n
        WHERE n.entity_type = 'transcript' AND n.entity_id = t.id
          AND n.note = 'content_hash is the SHA-256 of the stored text. ingestion_status is STORED because the row was already saved.'
    );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'Legacy fulfillment status was kept on promises.status. No promise assessment was created because explanation, confidence, period, and version were not stored.'
    FROM promises p
    WHERE NOT EXISTS (
        SELECT 1 FROM legacy_migration_notes n
        WHERE n.entity_type = 'promise' AND n.entity_id = p.id
          AND n.note LIKE 'Legacy fulfillment status was kept%'
    );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'timeframe was kept as text. deadline was left null because the legacy value was not a stored date.'
    FROM promises p
    WHERE p.timeframe IS NOT NULL
      AND NOT EXISTS (
          SELECT 1 FROM legacy_migration_notes n
          WHERE n.entity_type = 'promise' AND n.entity_id = p.id
            AND n.note LIKE 'timeframe was kept as text%'
      );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'No statement reference was created because source_quote was empty.'
    FROM promises p
    WHERE (p.source_quote IS NULL OR btrim(p.source_quote) = '')
      AND NOT EXISTS (
          SELECT 1 FROM legacy_migration_notes n
          WHERE n.entity_type = 'promise' AND n.entity_id = p.id
            AND n.note LIKE 'No statement reference was created%'
      );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'Statement reference was copied from source_quote. speaker and source location were left null because the legacy row did not store them.'
    FROM promises p
    WHERE p.source_quote IS NOT NULL AND btrim(p.source_quote) <> ''
      AND NOT EXISTS (
          SELECT 1 FROM legacy_migration_notes n
          WHERE n.entity_type = 'promise' AND n.entity_id = p.id
            AND n.note LIKE 'Statement reference was copied%'
      );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'No progress observation was created because progress_percent was null.'
    FROM promises p
    WHERE p.progress_percent IS NULL
      AND NOT EXISTS (
          SELECT 1 FROM legacy_migration_notes n
          WHERE n.entity_type = 'promise' AND n.entity_id = p.id
            AND n.note LIKE 'No progress observation was created%'
      );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'promise', p.id,
           'A progress observation was created from progress_percent. It has no statement reference because the legacy row did not record a progress source.'
    FROM promises p
    WHERE p.progress_percent IS NOT NULL
      AND NOT EXISTS (
          SELECT 1 FROM legacy_migration_notes n
          WHERE n.entity_type = 'promise' AND n.entity_id = p.id
            AND n.note LIKE 'A progress observation was created%'
      );

    INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
    SELECT gen_random_uuid()::text, 'evidence', e.id,
           'Legacy evidence was left on the evidence table. It was not copied into a statement reference.'
    FROM evidence e
    WHERE NOT EXISTS (
        SELECT 1 FROM legacy_migration_notes n
        WHERE n.entity_type = 'evidence' AND n.entity_id = e.id
          AND n.note LIKE 'Legacy evidence was left%'
    );
END;
$$;

SELECT map_legacy_promises();
