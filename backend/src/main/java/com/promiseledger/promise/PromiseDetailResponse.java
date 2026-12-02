package com.promiseledger.promise;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.promiseledger.company.Company;
import com.promiseledger.evidence.Evidence;
import com.promiseledger.evidence.EvidenceSourceType;
import com.promiseledger.transcript.Transcript;

public record PromiseDetailResponse(UUID id, String statement, String sourceQuote, String category,
		PromiseImportance importance, String timeframe, PromiseStatus status, String assessment, String lifecycleStatus,
		String speaker, CompanyRef company, TranscriptRef transcript, List<EvidenceItem> evidence,
		List<EventItem> events, List<ObservationItem> observations, List<AssessmentItem> assessments,
		List<TimelineItem> timeline, List<RelationshipItem> promiseRelationships) {

	public record CompanyRef(UUID id, String name, String ticker) {
	}

	public record TranscriptRef(UUID id, int fiscalYear, int fiscalQuarter) {
	}

	public record EvidenceItem(UUID id, EvidenceSourceType sourceType, String text, BigDecimal confidence) {
	}

	public record QuoteItem(UUID statementReferenceId, String exactQuote, UUID transcriptId, int fiscalYear,
			int fiscalQuarter, String speaker, String speakerRole, String sourceLocation) {
	}

	public record EventItem(UUID id, String eventType, String previousTerms, String newTerms, String reason,
			String occurredAt, List<QuoteItem> quotes) {
	}

	public record ObservationItem(UUID id, String observedAt, String summary, BigDecimal progressPercent,
			List<QuoteItem> quotes) {
	}

	public record TimelineItem(String kind, String date, String datePrecision, String summary, UUID sourceId) {
	}

	public record RelationshipItem(UUID id, String relationshipType, String direction, UUID otherPromiseId,
			String explanation, String attribution, String reviewStatus) {
	}

	public record AssessmentItem(UUID id, String periodStart, String periodEnd, int version, String progress,
			String outcome, String lifecycleStatus, String explanation, String interpretation, String attribution,
			String uncertainty, boolean insufficientEvidence, List<QuoteItem> quotes, String generatedAt,
			String regenerationReason, Integer supersededVersion) {
	}

	static PromiseDetailResponse from(Promise promise, List<Evidence> evidence, List<EventItem> events,
			List<ObservationItem> observations, List<AssessmentItem> assessments, List<TimelineItem> timeline,
			List<RelationshipItem> promiseRelationships) {
		Transcript transcript = promise.getTranscript();
		Company company = transcript.getCompany();
		return new PromiseDetailResponse(promise.getId(), promise.getStatement(), promise.getSourceQuote(),
				promise.getCategory(), promise.getImportance(), promise.getTimeframe(), promise.getStatus(),
				PromiseAssessment.labelFor(promise.getStatus()), promise.getLifecycleStatus(), null,
				new CompanyRef(company.getId(), company.getName(), company.getTicker()),
				new TranscriptRef(transcript.getId(), transcript.getFiscalYear(), transcript.getFiscalQuarter()),
				evidence.stream()
					.map((item) -> new EvidenceItem(item.getId(), item.getSourceType(), item.getText(),
							item.getConfidence()))
					.toList(),
				events, observations, assessments, timeline, promiseRelationships);
	}

}
