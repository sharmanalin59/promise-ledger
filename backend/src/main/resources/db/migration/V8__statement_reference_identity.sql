-- Identity and classification for statement references. See docs/08_DOMAIN_SCHEMA.md.

ALTER TABLE statement_references
    ADD COLUMN quote_hash VARCHAR(64),
    ADD COLUMN attribution VARCHAR(20),
    ADD COLUMN interpretation TEXT,
    ADD COLUMN extraction_run_id CHAR(36),
    ADD CONSTRAINT chk_statement_references_attribution CHECK (
        attribution IS NULL OR attribution IN ('REPORTED', 'INFERRED')
    );

UPDATE statement_references
SET quote_hash = encode(digest(convert_to(exact_text, 'UTF8'), 'sha256'), 'hex')
WHERE quote_hash IS NULL OR quote_hash = '';

ALTER TABLE statement_references
    ALTER COLUMN quote_hash SET NOT NULL;

CREATE OR REPLACE FUNCTION set_statement_quote_hash()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.quote_hash IS NULL OR NEW.quote_hash = '' THEN
        NEW.quote_hash := encode(digest(convert_to(NEW.exact_text, 'UTF8'), 'sha256'), 'hex');
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_statement_references_quote_hash
    BEFORE INSERT OR UPDATE OF exact_text ON statement_references
    FOR EACH ROW
    EXECUTE FUNCTION set_statement_quote_hash();

CREATE TEMP TABLE statement_reference_keepers ON COMMIT DROP AS
SELECT id,
       FIRST_VALUE(id) OVER (
           PARTITION BY source_document_id, quote_hash, COALESCE(source_location, '')
           ORDER BY id
       ) AS keeper
FROM statement_references;

DELETE FROM promise_event_statements link
WHERE EXISTS (
    SELECT 1
    FROM statement_reference_keepers mine
    JOIN promise_event_statements existing
        ON existing.statement_reference_id = mine.keeper
       AND existing.promise_event_id = link.promise_event_id
    WHERE link.statement_reference_id = mine.id
      AND mine.id <> mine.keeper
);

UPDATE promise_event_statements link
SET statement_reference_id = mine.keeper
FROM statement_reference_keepers mine
WHERE link.statement_reference_id = mine.id
  AND mine.id <> mine.keeper;

DELETE FROM progress_observation_statements link
WHERE EXISTS (
    SELECT 1
    FROM statement_reference_keepers mine
    JOIN progress_observation_statements existing
        ON existing.statement_reference_id = mine.keeper
       AND existing.progress_observation_id = link.progress_observation_id
    WHERE link.statement_reference_id = mine.id
      AND mine.id <> mine.keeper
);

UPDATE progress_observation_statements link
SET statement_reference_id = mine.keeper
FROM statement_reference_keepers mine
WHERE link.statement_reference_id = mine.id
  AND mine.id <> mine.keeper;

DELETE FROM promise_assessment_statements link
WHERE EXISTS (
    SELECT 1
    FROM statement_reference_keepers mine
    JOIN promise_assessment_statements existing
        ON existing.statement_reference_id = mine.keeper
       AND existing.promise_assessment_id = link.promise_assessment_id
    WHERE link.statement_reference_id = mine.id
      AND mine.id <> mine.keeper
);

UPDATE promise_assessment_statements link
SET statement_reference_id = mine.keeper
FROM statement_reference_keepers mine
WHERE link.statement_reference_id = mine.id
  AND mine.id <> mine.keeper;

DELETE FROM development_update_statements link
WHERE EXISTS (
    SELECT 1
    FROM statement_reference_keepers mine
    JOIN development_update_statements existing
        ON existing.statement_reference_id = mine.keeper
       AND existing.development_update_id = link.development_update_id
    WHERE link.statement_reference_id = mine.id
      AND mine.id <> mine.keeper
);

UPDATE development_update_statements link
SET statement_reference_id = mine.keeper
FROM statement_reference_keepers mine
WHERE link.statement_reference_id = mine.id
  AND mine.id <> mine.keeper;

DELETE FROM statement_references reference_row
USING statement_reference_keepers mine
WHERE reference_row.id = mine.id
  AND mine.id <> mine.keeper;

CREATE UNIQUE INDEX uk_statement_references_identity
    ON statement_references (source_document_id, quote_hash, (COALESCE(source_location, '')));

CREATE TABLE statement_reference_categories (
    statement_reference_id CHAR(36)    NOT NULL,
    category               VARCHAR(40) NOT NULL,
    CONSTRAINT pk_statement_reference_categories PRIMARY KEY (statement_reference_id, category),
    CONSTRAINT fk_statement_reference_categories_reference FOREIGN KEY (statement_reference_id)
        REFERENCES statement_references (id) ON DELETE CASCADE,
    CONSTRAINT chk_statement_reference_categories CHECK (category IN (
        'PROMISE_NEW', 'PROMISE_REAFFIRMED', 'PROMISE_REVISED', 'PROMISE_PROGRESS',
        'DEVELOPMENT', 'DEVELOPMENT_UPDATE', 'FINANCIAL_FACT', 'OUTLOOK',
        'RISK', 'OPPORTUNITY', 'OBSERVATION'
    ))
);

INSERT INTO legacy_migration_notes (id, entity_type, entity_id, note)
SELECT gen_random_uuid()::text, 'statement_reference', s.id,
       'quote_hash is the SHA-256 of exact_text. attribution, interpretation, extraction run, and categories were left empty because the legacy quote did not store them.'
FROM statement_references s
WHERE NOT EXISTS (
    SELECT 1 FROM legacy_migration_notes n
    WHERE n.entity_type = 'statement_reference'
      AND n.entity_id = s.id
      AND n.note LIKE 'quote_hash is the SHA-256 of exact_text%'
);
