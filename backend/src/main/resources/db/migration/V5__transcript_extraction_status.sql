ALTER TABLE transcripts
    ADD COLUMN extraction_status VARCHAR(20) NOT NULL DEFAULT 'NOT_EXTRACTED',
    ADD COLUMN extraction_error TEXT NULL,
    ADD CONSTRAINT chk_transcripts_extraction_status
        CHECK (extraction_status IN ('NOT_EXTRACTED', 'PENDING', 'EXTRACTED', 'FAILED'));

UPDATE transcripts
SET extraction_status = 'EXTRACTED'
WHERE id IN (SELECT DISTINCT transcript_id FROM promises);
