package com.promiseledger.assessment;

import java.util.UUID;

public record AssessmentCause(UUID transcriptId, UUID reconciliationRunId, int fiscalYear, int fiscalQuarter) {
}
