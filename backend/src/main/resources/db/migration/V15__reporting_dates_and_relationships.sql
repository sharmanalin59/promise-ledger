ALTER TABLE progress_observations RENAME TO promise_progress;
ALTER TABLE progress_observation_statements RENAME TO promise_progress_statements;
ALTER TABLE development_updates RENAME TO company_development_updates;
ALTER TABLE development_update_statements RENAME TO company_development_update_statements;

ALTER INDEX idx_progress_observations_promise RENAME TO idx_promise_progress_promise;
ALTER INDEX idx_development_updates_development RENAME TO idx_company_development_updates_development;

ALTER TABLE promise_progress ALTER COLUMN promise_id DROP NOT NULL;

ALTER TABLE statement_references
    ADD COLUMN effective_date DATE,
    ADD COLUMN date_precision VARCHAR(20),
    ADD CONSTRAINT chk_statement_references_date_precision
        CHECK (date_precision IS NULL OR date_precision IN ('DAY', 'QUARTER'));

ALTER TABLE promises
    ADD COLUMN origin_date_precision VARCHAR(20),
    ADD CONSTRAINT chk_promises_origin_precision
        CHECK (origin_date_precision IS NULL OR origin_date_precision IN ('DAY', 'QUARTER'));

ALTER TABLE promise_events
    ADD COLUMN effective_date DATE,
    ADD COLUMN date_precision VARCHAR(20),
    ADD CONSTRAINT chk_promise_events_date_precision
        CHECK (date_precision IS NULL OR date_precision IN ('DAY', 'QUARTER'));

ALTER TABLE promise_progress
    ADD COLUMN effective_date DATE,
    ADD COLUMN date_precision VARCHAR(20),
    ADD CONSTRAINT chk_promise_progress_date_precision
        CHECK (date_precision IS NULL OR date_precision IN ('DAY', 'QUARTER'));

ALTER TABLE company_developments
    ADD COLUMN first_reported_precision VARCHAR(20),
    ADD COLUMN latest_activity_date DATE,
    ADD CONSTRAINT chk_company_developments_reported_precision
        CHECK (first_reported_precision IS NULL OR first_reported_precision IN ('DAY', 'QUARTER'));

ALTER TABLE company_development_updates
    ADD COLUMN effective_date DATE,
    ADD COLUMN date_precision VARCHAR(20),
    ADD CONSTRAINT chk_company_development_updates_date_precision
        CHECK (date_precision IS NULL OR date_precision IN ('DAY', 'QUARTER'));

ALTER TABLE reconciliation_runs
    ADD COLUMN search_summary TEXT;

UPDATE statement_references
SET effective_date = make_date(fiscal_year, ((fiscal_quarter - 1) * 3) + 1, 1),
    date_precision = 'QUARTER'
WHERE effective_date IS NULL
  AND fiscal_quarter BETWEEN 1 AND 4;

UPDATE promise_events event
SET effective_date = statement.effective_date,
    date_precision = statement.date_precision
FROM promise_event_statements link
JOIN statement_references statement ON statement.id = link.statement_reference_id
WHERE link.promise_event_id = event.id
  AND event.effective_date IS NULL
  AND statement.effective_date IS NOT NULL;

UPDATE promise_progress progress
SET effective_date = statement.effective_date,
    date_precision = statement.date_precision
FROM promise_progress_statements link
JOIN statement_references statement ON statement.id = link.statement_reference_id
WHERE link.progress_observation_id = progress.id
  AND progress.effective_date IS NULL
  AND statement.effective_date IS NOT NULL;

UPDATE promise_progress progress
SET effective_date = make_date(transcript.fiscal_year, ((transcript.fiscal_quarter - 1) * 3) + 1, 1),
    date_precision = 'QUARTER'
FROM promises promise
JOIN transcripts transcript ON transcript.id = promise.transcript_id
WHERE progress.promise_id = promise.id
  AND progress.effective_date IS NULL
  AND transcript.fiscal_quarter BETWEEN 1 AND 4;

UPDATE company_development_updates update_row
SET effective_date = statement.effective_date,
    date_precision = statement.date_precision
FROM company_development_update_statements link
JOIN statement_references statement ON statement.id = link.statement_reference_id
WHERE link.development_update_id = update_row.id
  AND update_row.effective_date IS NULL
  AND statement.effective_date IS NOT NULL;

UPDATE company_development_updates
SET effective_date = (reported_at AT TIME ZONE 'UTC')::date,
    date_precision = 'QUARTER'
WHERE effective_date IS NULL
  AND reported_at = date_trunc('day', reported_at);

UPDATE company_developments
SET first_reported_precision = 'QUARTER'
WHERE first_reported_date IS NOT NULL
  AND first_reported_precision IS NULL;

UPDATE company_developments development
SET latest_activity_date = COALESCE(
    (SELECT MAX(update_row.effective_date)
     FROM company_development_updates update_row
     WHERE update_row.development_id = development.id),
    development.first_reported_date)
WHERE development.latest_activity_date IS NULL;

CREATE INDEX idx_statement_references_effective ON statement_references (effective_date);
CREATE INDEX idx_promises_origin_date ON promises (origin_date);
CREATE INDEX idx_promise_progress_effective ON promise_progress (effective_date);
CREATE INDEX idx_company_development_updates_effective ON company_development_updates (effective_date);

CREATE TABLE promise_development_supports (
    id                               CHAR(36)     NOT NULL,
    promise_development_id           CHAR(36)     NOT NULL,
    company_development_update_id    CHAR(36)     NOT NULL,
    statement_reference_id           CHAR(36)     NOT NULL,
    explanation                      TEXT         NULL,
    attribution                      VARCHAR(30)  NULL,
    impact_direction                 VARCHAR(20)  NULL,
    impact_areas                     TEXT         NULL,
    effective_date                   DATE         NULL,
    created_at                       TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_promise_development_supports PRIMARY KEY (id),
    CONSTRAINT uk_promise_development_supports UNIQUE (promise_development_id, company_development_update_id),
    CONSTRAINT fk_promise_development_supports_link FOREIGN KEY (promise_development_id)
        REFERENCES promise_developments (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_development_supports_update FOREIGN KEY (company_development_update_id)
        REFERENCES company_development_updates (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_development_supports_statement FOREIGN KEY (statement_reference_id)
        REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE TABLE promise_relationships (
    id                    CHAR(36)     NOT NULL,
    from_promise_id       CHAR(36)     NOT NULL,
    to_promise_id         CHAR(36)     NOT NULL,
    relationship_type     VARCHAR(32)  NOT NULL,
    explanation           TEXT         NULL,
    attribution           VARCHAR(20)  NOT NULL,
    review_status         VARCHAR(20)  NOT NULL,
    reconciliation_run_id CHAR(36)     NULL,
    created_at            TIMESTAMP(6) NOT NULL,
    updated_at            TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_promise_relationships PRIMARY KEY (id),
    CONSTRAINT uk_promise_relationships UNIQUE (from_promise_id, to_promise_id, relationship_type),
    CONSTRAINT chk_promise_relationships_distinct CHECK (from_promise_id <> to_promise_id),
    CONSTRAINT chk_promise_relationships_type CHECK (relationship_type IN (
        'DEPENDS_ON', 'ENABLES', 'BLOCKS', 'CONTRIBUTES_TO', 'PREREQUISITE_FOR')),
    CONSTRAINT chk_promise_relationships_attribution CHECK (attribution IN ('REPORTED', 'INFERRED')),
    CONSTRAINT chk_promise_relationships_review CHECK (review_status IN ('ACCEPTED', 'REVIEW_REQUIRED')),
    CONSTRAINT fk_promise_relationships_from FOREIGN KEY (from_promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_relationships_to FOREIGN KEY (to_promise_id) REFERENCES promises (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_relationships_run FOREIGN KEY (reconciliation_run_id)
        REFERENCES reconciliation_runs (id) ON DELETE SET NULL
);

CREATE TABLE promise_relationship_statements (
    promise_relationship_id CHAR(36) NOT NULL,
    statement_reference_id  CHAR(36) NOT NULL,
    CONSTRAINT pk_promise_relationship_statements PRIMARY KEY (promise_relationship_id, statement_reference_id),
    CONSTRAINT fk_promise_relationship_statements_relationship FOREIGN KEY (promise_relationship_id)
        REFERENCES promise_relationships (id) ON DELETE CASCADE,
    CONSTRAINT fk_promise_relationship_statements_reference FOREIGN KEY (statement_reference_id)
        REFERENCES statement_references (id) ON DELETE RESTRICT
);

CREATE INDEX idx_promise_relationships_from ON promise_relationships (from_promise_id);
CREATE INDEX idx_promise_relationships_to ON promise_relationships (to_promise_id);

CREATE OR REPLACE FUNCTION map_legacy_promises() RETURNS void
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE transcripts
    SET content_hash = encode(digest(convert_to(text, 'UTF8'), 'sha256'), 'hex')
    WHERE content_hash = '';

    INSERT INTO statement_references (
        id, source_document_id, exact_text, fiscal_year, fiscal_quarter, created_at, effective_date, date_precision
    )
    SELECT p.id, p.transcript_id, p.source_quote, t.fiscal_year, t.fiscal_quarter, p.created_at,
           make_date(t.fiscal_year, ((t.fiscal_quarter - 1) * 3) + 1, 1), 'QUARTER'
    FROM promises p
    JOIN transcripts t ON t.id = p.transcript_id
    WHERE p.source_quote IS NOT NULL
      AND btrim(p.source_quote) <> ''
      AND t.fiscal_quarter BETWEEN 1 AND 4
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

    INSERT INTO promise_progress (id, promise_id, observed_at, summary, progress_percent)
    SELECT gen_random_uuid()::text,
           p.id,
           p.created_at,
           'Legacy progress percent was stored without a narrative.',
           p.progress_percent
    FROM promises p
    WHERE p.progress_percent IS NOT NULL
      AND NOT EXISTS (SELECT 1 FROM promise_progress o WHERE o.promise_id = p.id);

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
