package com.promiseledger.promise;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.promiseledger.assessment.PromisePeriodAssessment;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.evidence.EvidenceRepository;
import com.promiseledger.statement.StatementReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

@Service
public class PromiseQueryService {

	private final PromiseRepository promiseRepository;

	private final EvidenceRepository evidenceRepository;

	private final PromiseEventRepository promiseEventRepository;

	private final ProgressObservationRepository progressObservationRepository;

	private final PromisePeriodAssessmentRepository assessmentRepository;

	private final DevelopmentUpdateRepository developmentUpdateRepository;

	private final PromiseRelationshipRepository relationshipRepository;

	public PromiseQueryService(PromiseRepository promiseRepository, EvidenceRepository evidenceRepository,
			PromiseEventRepository promiseEventRepository, ProgressObservationRepository progressObservationRepository,
			PromisePeriodAssessmentRepository assessmentRepository, DevelopmentUpdateRepository developmentUpdateRepository,
			PromiseRelationshipRepository relationshipRepository) {
		this.promiseRepository = promiseRepository;
		this.evidenceRepository = evidenceRepository;
		this.promiseEventRepository = promiseEventRepository;
		this.progressObservationRepository = progressObservationRepository;
		this.assessmentRepository = assessmentRepository;
		this.developmentUpdateRepository = developmentUpdateRepository;
		this.relationshipRepository = relationshipRepository;
	}

	@Transactional(readOnly = true)
	public PromiseDetailResponse getPromise(UUID promiseId) {
		Promise promise = this.promiseRepository.findById(promiseId)
			.orElseThrow(() -> new ErrorResponseException(HttpStatus.NOT_FOUND,
					ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Promise " + promiseId + " was not found."),
					null));
		// Touch associations while the session is open.
		promise.getTranscript().getCompany().getName();
		List<PromiseDetailResponse.EventItem> events = this.promiseEventRepository.findByPromiseId(promiseId)
			.stream()
			.sorted(Comparator.comparing(PromiseEvent::getOccurredAt))
			.map((event) -> new PromiseDetailResponse.EventItem(event.getId(), event.getEventType(),
					event.getPreviousTerms(), event.getNewTerms(), event.getReason(), event.getOccurredAt().toString(),
					quotes(event.getStatements())))
			.toList();
		List<PromiseDetailResponse.ObservationItem> observations = this.progressObservationRepository
			.findByPromiseId(promiseId)
			.stream()
			.sorted(Comparator.comparing(ProgressObservation::getObservedAt))
			.map((observation) -> new PromiseDetailResponse.ObservationItem(observation.getId(),
					observation.getObservedAt().toString(), observation.getSummary(), observation.getProgressPercent(),
					quotes(observation.getStatements())))
			.toList();
		List<PromiseDetailResponse.AssessmentItem> assessments = this.assessmentRepository
			.findByPromiseIdOrderByVersionAsc(promiseId)
			.stream()
			.sorted(Comparator.comparing(PromisePeriodAssessment::getPeriodStart)
				.thenComparingInt(PromisePeriodAssessment::getVersion))
			.map((assessment) -> new PromiseDetailResponse.AssessmentItem(assessment.getId(),
					assessment.getPeriodStart().toString(), assessment.getPeriodEnd().toString(),
					assessment.getVersion(), assessment.getStatus(), assessment.getOutcome(),
					assessment.getLifecycleStatus(), assessment.getExplanation(), assessment.getInterpretation(),
					assessment.getAttribution(), assessment.getUncertainty(),
					"INSUFFICIENT_EVIDENCE".equals(assessment.getStatus()), quotes(assessment.getStatements()),
					assessment.getGeneratedAt().toString(), assessment.getRegenerationReason(),
					assessment.getSupersededVersion()))
			.toList();
		List<PromiseDetailResponse.TimelineItem> timeline = timeline(promiseId);
		List<PromiseDetailResponse.RelationshipItem> relationships = relationships(promiseId);
		return PromiseDetailResponse.from(promise, this.evidenceRepository.findByPromiseId(promiseId), events,
				observations, assessments, timeline, relationships);
	}

	private List<PromiseDetailResponse.TimelineItem> timeline(UUID promiseId) {
		List<PromiseDetailResponse.TimelineItem> items = new ArrayList<>();
		for (PromiseEvent event : this.promiseEventRepository.findByPromiseId(promiseId)) {
			LocalDate date = event.getEffectiveDate() != null ? event.getEffectiveDate()
					: event.getOccurredAt().atZone(ZoneOffset.UTC).toLocalDate();
			String precision = event.getDatePrecision();
			items.add(new PromiseDetailResponse.TimelineItem("PROMISE_EVENT", date.toString(), precision,
					event.getEventType(), event.getId()));
		}
		for (ProgressObservation observation : this.progressObservationRepository.findByPromiseId(promiseId)) {
			LocalDate date = observation.getEffectiveDate() != null ? observation.getEffectiveDate()
					: observation.getObservedAt().atZone(ZoneOffset.UTC).toLocalDate();
			String precision = observation.getDatePrecision();
			items.add(new PromiseDetailResponse.TimelineItem("PROMISE_PROGRESS", date.toString(), precision,
					observation.getSummary(), observation.getId()));
		}
		for (DevelopmentUpdate update : this.developmentUpdateRepository.findByPromiseId(promiseId)) {
			LocalDate date = update.getEffectiveDate() != null ? update.getEffectiveDate()
					: update.getReportedAt().atZone(ZoneOffset.UTC).toLocalDate();
			String precision = update.getDatePrecision();
			items.add(new PromiseDetailResponse.TimelineItem("COMPANY_DEVELOPMENT_UPDATE", date.toString(), precision,
					update.getSummary(), update.getId()));
		}
		items.sort(Comparator.comparing(PromiseDetailResponse.TimelineItem::date)
			.thenComparing(PromiseDetailResponse.TimelineItem::kind));
		return items;
	}

	private List<PromiseDetailResponse.RelationshipItem> relationships(UUID promiseId) {
		List<PromiseDetailResponse.RelationshipItem> items = new ArrayList<>();
		for (PromiseRelationship relationship : this.relationshipRepository.findByFromPromise_Id(promiseId)) {
			items.add(new PromiseDetailResponse.RelationshipItem(relationship.getId(), relationship.getRelationshipType(),
					"OUTGOING", relationship.getToPromise().getId(), relationship.getExplanation(),
					relationship.getAttribution(), relationship.getReviewStatus()));
		}
		for (PromiseRelationship relationship : this.relationshipRepository.findByToPromise_Id(promiseId)) {
			items.add(new PromiseDetailResponse.RelationshipItem(relationship.getId(), relationship.getRelationshipType(),
					"INCOMING", relationship.getFromPromise().getId(), relationship.getExplanation(),
					relationship.getAttribution(), relationship.getReviewStatus()));
		}
		return items;
	}

	private static List<PromiseDetailResponse.QuoteItem> quotes(java.util.Set<StatementReference> statements) {
		return statements.stream()
			.sorted(Comparator.comparing(StatementReference::getExactText))
			.map((statement) -> new PromiseDetailResponse.QuoteItem(statement.getId(), statement.getExactText(),
					statement.getSourceDocument().getId(), statement.getFiscalYear(), statement.getFiscalQuarter(),
					statement.getSpeaker(), statement.getSpeakerRole(), statement.getSourceLocation()))
			.toList();
	}

}
