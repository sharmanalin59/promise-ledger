package com.promiseledger.reconciliation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.extraction.LlmClient;
import com.promiseledger.promise.ProgressObservation;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEvent;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.statement.ReportingDate;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ReconciliationService {

	private static final Logger logger = LoggerFactory.getLogger(ReconciliationService.class);

	private static final Set<String> PROMISE_CATEGORIES = Set.of("PROMISE_NEW", "PROMISE_REAFFIRMED",
			"PROMISE_REVISED", "PROMISE_PROGRESS");

	private static final Set<String> LINKED_OUTCOMES = Set.of("SAME_PROMISE_OR_REAFFIRMATION", "REVISED_PROMISE",
			"PROGRESS_UPDATE", "CONTRADICTION", "WITHDRAWAL_OR_CLOSURE");

	private final StatementReferenceRepository statementReferenceRepository;

	private final PromiseRepository promiseRepository;

	private final PromiseEventRepository promiseEventRepository;

	private final ProgressObservationRepository progressObservationRepository;

	private final PromiseReconciliationRepository reconciliationRepository;

	private final CandidateRetriever candidateRetriever;

	private final PromiseEmbeddingStore embeddingStore;

	private final LlmClient llmClient;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionTemplate transactionTemplate;

	private final String systemPrompt;

	public ReconciliationService(StatementReferenceRepository statementReferenceRepository,
			PromiseRepository promiseRepository, PromiseEventRepository promiseEventRepository,
			ProgressObservationRepository progressObservationRepository,
			PromiseReconciliationRepository reconciliationRepository, CandidateRetriever candidateRetriever,
			PromiseEmbeddingStore embeddingStore, LlmClient llmClient, JsonMapper jsonMapper, Validator validator,
			TransactionTemplate transactionTemplate) {
		this.statementReferenceRepository = statementReferenceRepository;
		this.promiseRepository = promiseRepository;
		this.promiseEventRepository = promiseEventRepository;
		this.progressObservationRepository = progressObservationRepository;
		this.reconciliationRepository = reconciliationRepository;
		this.candidateRetriever = candidateRetriever;
		this.embeddingStore = embeddingStore;
		this.llmClient = llmClient;
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.transactionTemplate = transactionTemplate;
		this.systemPrompt = loadPrompt();
	}

	public int reconcile(List<StatementReference> references, UUID runId) {
		List<StatementReference> ordered = new ArrayList<>();
		if (references != null) {
			ordered.addAll(references);
		}
		ordered.sort(Comparator.comparingInt(ReconciliationService::persistenceOrder));
		List<UUID> seen = new ArrayList<>();
		int failures = 0;
		for (StatementReference incoming : ordered) {
			if (incoming == null || incoming.getId() == null || seen.contains(incoming.getId())) {
				continue;
			}
			seen.add(incoming.getId());
			try {
				this.transactionTemplate.executeWithoutResult((status) -> reconcileOne(incoming.getId(), runId));
			}
			catch (RuntimeException ex) {
				failures++;
				logger.error("statementReferenceId={} runId={} stage=reconciliation status=failed reason={}",
						incoming.getId(), runId, ex.getMessage(), ex);
			}
		}
		return failures;
	}

	public int linkUnlinkedProgress(UUID progressId, UUID runId) {
		UUID statementId = this.transactionTemplate.execute((status) -> {
			ProgressObservation observation = this.progressObservationRepository.findById(progressId).orElse(null);
			if (observation == null || observation.getPromise() != null || observation.getStatements().isEmpty()) {
				return null;
			}
			StatementReference reference = observation.getStatements().iterator().next();
			LocalDate asOf = observation.getEffectiveDate() == null ? ReportingDate.of(reference).date()
					: observation.getEffectiveDate();
			UUID companyId = reference.getSourceDocument().getCompany().getId();
			boolean eligible = this.promiseRepository.findByTranscriptCompanyId(companyId)
				.stream()
				.anyMatch((promise) -> promise.getOriginDate() == null || !promise.getOriginDate().isAfter(asOf));
			return eligible ? reference.getId() : null;
		});
		if (statementId == null) {
			return 0;
		}
		this.releaseUnlinked(statementId);
		StatementReference reference = this.statementReferenceRepository.findById(statementId).orElse(null);
		if (reference == null) {
			return 0;
		}
		int failures = this.reconcile(List.of(reference), runId);
		if (failures > 0) {
			throw new IllegalStateException("Unlinked progress search failed.");
		}
		ProgressObservation linked = this.progressObservationRepository.findById(progressId).orElse(null);
		return linked != null && linked.getPromise() != null ? 1 : 0;
	}

	public boolean releaseUnlinked(UUID statementReferenceId) {
		Boolean released = this.transactionTemplate.execute((status) -> {
			PromiseReconciliation existing = this.reconciliationRepository.findByStatementReferenceId(statementReferenceId)
				.orElse(null);
			if (existing == null || !isUnlinked(existing.getOutcome())) {
				return false;
			}
			this.reconciliationRepository.delete(existing);
			this.reconciliationRepository.flush();
			return true;
		});
		return Boolean.TRUE.equals(released);
	}

	private static boolean isUnlinked(String outcome) {
		return "UNRELATED".equals(outcome) || "REVIEW_REQUIRED".equals(outcome);
	}

	private void reconcileOne(UUID statementReferenceId, UUID runId) {
		StatementReference reference = this.statementReferenceRepository.findById(statementReferenceId).orElse(null);
		if (reference == null || reference.getCategories().stream().noneMatch(PROMISE_CATEGORIES::contains)) {
			return;
		}
		if (this.reconciliationRepository.findByStatementReferenceId(statementReferenceId).isPresent()) {
			logger.info("statementReferenceId={} runId={} stage=reconciliation status=skipped reason=already-reconciled",
					statementReferenceId, runId);
			return;
		}
		UUID companyId = reference.getSourceDocument().getCompany().getId();
		Retrieval retrieved = this.candidateRetriever.retrieve(companyId, reference.getExactText());
		LocalDate asOf = ReportingDate.of(reference).date();
		List<Candidate> eligible = retrieved.candidates()
			.stream()
			.filter((candidate) -> originOnOrBefore(candidate.promiseId(), asOf))
			.toList();
		Retrieval retrieval = new Retrieval(retrieved.mode(), eligible);
		logger.info(
				"statementReferenceId={} runId={} stage=retrieval retrievalMode={} candidateCount={} status=ok",
				statementReferenceId, runId, retrieval.mode(), retrieval.candidates().size());
		Decision decision = classify(reference, retrieval);
		Promise promise = apply(reference, retrieval, decision);
		if (promise == null && reference.getCategories().contains("PROMISE_PROGRESS")) {
			recordProgress(null, reference, decision.progressPercent());
		}
		this.embeddingStore.refresh(companyId);
		this.reconciliationRepository.saveAndFlush(new PromiseReconciliation(reference, decision.outcome(), promise,
				retrieval.mode(), retrieval.candidates().size(), trim(decision.reason()), runId));
		logger.info(
				"statementReferenceId={} runId={} stage=reconciliation outcome={} promiseId={} retrievalMode={} candidateCount={} status=applied",
				statementReferenceId, runId, decision.outcome(), promise == null ? null : promise.getId(),
				retrieval.mode(), retrieval.candidates().size());
	}

	private Decision classify(StatementReference reference, Retrieval retrieval) {
		String output;
		try {
			output = this.llmClient.complete(this.systemPrompt, payload(reference, retrieval.candidates()));
		}
		catch (ClaudeException ex) {
			throw new IllegalStateException("Classifier request failed.", ex);
		}
		Decision decision;
		try {
			decision = this.jsonMapper.readValue(stripFence(output), Decision.class);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		var violations = decision == null ? java.util.Set.<jakarta.validation.ConstraintViolation<Decision>>of()
				: this.validator.validate(decision);
		if (decision == null || !violations.isEmpty()) {
			throw new IllegalStateException("Classifier output was rejected. " + validationDetail(violations));
		}
		String outcome = "UNCERTAIN".equals(decision.outcome()) ? "REVIEW_REQUIRED" : decision.outcome();
		UUID parsedPromiseId = parseId(decision.promiseId());
		List<UUID> statementIds = decision.statementReferenceIds().stream().map(ReconciliationService::parseId).toList();
		if (statementIds.stream().anyMatch((id) -> id == null || !id.equals(reference.getId()))) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		boolean needsCandidate = LINKED_OUTCOMES.contains(outcome);
		boolean knownCandidate = parsedPromiseId != null && retrieval.candidates()
			.stream()
			.anyMatch((candidate) -> candidate.promiseId().equals(parsedPromiseId));
		if (needsCandidate && !knownCandidate) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		UUID promiseId = needsCandidate ? parsedPromiseId : null;
		return new Decision(outcome, promiseId == null ? null : promiseId.toString(), decision.statementReferenceIds(),
				decision.previousTerms(), decision.newTerms(), decision.reason(), decision.progressPercent());
	}

	private Promise apply(StatementReference reference, Retrieval retrieval, Decision decision) {
		Promise existing = decision.promiseId() == null ? null
				: this.promiseRepository.findById(UUID.fromString(decision.promiseId())).orElseThrow();
		return switch (decision.outcome()) {
			case "NEW_PROMISE" -> createPromise(reference, decision.reason());
			case "SAME_PROMISE_OR_REAFFIRMATION" -> reaffirm(existing, reference, decision.reason());
			case "REVISED_PROMISE" -> revise(existing, reference, decision);
			case "PROGRESS_UPDATE" -> observe(existing, reference, decision);
			case "WITHDRAWAL_OR_CLOSURE" -> withdraw(existing, reference, decision.reason());
			default -> existing;
		};
	}

	private Promise createPromise(StatementReference reference, String reason) {
		ReportingDate.Value reported = ReportingDate.of(reference);
		Promise promise = new Promise(reference.getSourceDocument(), reference.getExactText(), PromiseImportance.MEDIUM);
		promise.setSourceQuote(reference.getExactText());
		promise.setOriginDate(reported.date());
		promise.setOriginDatePrecision(reported.precision());
		promise = this.promiseRepository.saveAndFlush(promise);
		saveEvent(promise, "CREATED", null, reference.getExactText(), reason, reference);
		return promise;
	}

	private Promise reaffirm(Promise promise, StatementReference reference, String reason) {
		saveEvent(promise, "REAFFIRMED", promise.getStatement(), promise.getStatement(), reason, reference);
		return promise;
	}

	private Promise revise(Promise promise, StatementReference reference, Decision decision) {
		String previous = promise.getStatement();
		String updated = blank(decision.newTerms()) ? reference.getExactText() : decision.newTerms().strip();
		saveEvent(promise, "REVISED", previous, updated, decision.reason(), reference);
		promise.setStatement(updated);
		return this.promiseRepository.saveAndFlush(promise);
	}

	private Promise observe(Promise promise, StatementReference reference, Decision decision) {
		recordProgress(promise, reference, decision.progressPercent());
		return promise;
	}

	private Promise withdraw(Promise promise, StatementReference reference, String reason) {
		saveEvent(promise, "WITHDRAWN", promise.getStatement(), reference.getExactText(), reason, reference);
		promise.setLifecycleStatus("WITHDRAWN");
		return this.promiseRepository.saveAndFlush(promise);
	}

	private void saveEvent(Promise promise, String type, String previous, String updated, String reason,
			StatementReference reference) {
		ReportingDate.Value reported = ReportingDate.of(reference);
		PromiseEvent event = new PromiseEvent(promise, type, previous, updated, trim(reason),
				ReportingDate.instant(reported.date()));
		event.setReportedDate(reported.date(), reported.precision());
		event.getStatements().add(reference);
		this.promiseEventRepository.saveAndFlush(event);
	}

	private void recordProgress(Promise promise, StatementReference reference, BigDecimal percent) {
		if (percent != null && (percent.compareTo(BigDecimal.ZERO) < 0 || percent.compareTo(new BigDecimal("100")) > 0)) {
			percent = null;
		}
		ReportingDate.Value reported = ReportingDate.of(reference);
		ProgressObservation observation = this.progressObservationRepository.findByStatementId(reference.getId())
			.stream()
			.findFirst()
			.orElse(null);
		if (observation == null) {
			observation = new ProgressObservation(promise, ReportingDate.instant(reported.date()), reference.getExactText(),
					percent);
			observation.getStatements().add(reference);
		}
		else if (promise != null) {
			observation.attachPromise(promise);
			if (percent != null) {
				observation.setProgressPercent(percent);
			}
		}
		observation.setReportedDate(reported.date(), reported.precision());
		this.progressObservationRepository.saveAndFlush(observation);
	}

	private boolean originOnOrBefore(UUID promiseId, LocalDate asOf) {
		Promise promise = this.promiseRepository.findById(promiseId).orElse(null);
		if (promise == null) {
			return false;
		}
		return promise.getOriginDate() == null || !promise.getOriginDate().isAfter(asOf);
	}

	private static int persistenceOrder(StatementReference reference) {
		if (reference == null || reference.getCategories() == null) {
			return 0;
		}
		boolean progress = reference.getCategories().contains("PROMISE_PROGRESS");
		boolean commitment = reference.getCategories().contains("PROMISE_NEW")
				|| reference.getCategories().contains("PROMISE_REAFFIRMED")
				|| reference.getCategories().contains("PROMISE_REVISED");
		return progress && !commitment ? 1 : 0;
	}

	private String payload(StatementReference reference, List<Candidate> candidates) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("statementReferenceId", reference.getId());
		body.put("exactQuote", reference.getExactText());
		body.put("speaker", reference.getSpeaker());
		body.put("speakerRole", reference.getSpeakerRole());
		body.put("fiscalYear", reference.getFiscalYear());
		body.put("fiscalQuarter", reference.getFiscalQuarter());
		body.put("categories", reference.getCategories());
		body.put("attribution", reference.getAttribution());
		body.put("normalizedObjective", ObjectiveText.normalize(reference.getExactText()));
		body.put("candidates", candidates.stream().map(this::candidatePayload).toList());
		try {
			return this.jsonMapper.writeValueAsString(body);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier request could not be built.");
		}
	}

	private Map<String, Object> candidatePayload(Candidate candidate) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("promiseId", candidate.promiseId());
		body.put("statement", candidate.statement());
		body.put("category", candidate.category());
		body.put("project", candidate.project());
		body.put("segment", candidate.segment());
		body.put("metric", candidate.metric());
		body.put("timeframe", candidate.timeframe());
		body.put("similarityRank", candidate.similarityRank());
		body.put("events", this.promiseEventRepository.findByPromiseId(candidate.promiseId()).stream().limit(5).map((event) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("eventType", event.getEventType());
			item.put("previousTerms", event.getPreviousTerms());
			item.put("newTerms", event.getNewTerms());
			item.put("reason", event.getReason());
			return item;
		}).toList());
		body.put("observations", this.progressObservationRepository.findByPromiseId(candidate.promiseId())
			.stream()
			.limit(5)
			.map((observation) -> {
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("summary", observation.getSummary());
				item.put("progressPercent", observation.getProgressPercent());
				return item;
			})
			.toList());
		return body;
	}

	private static UUID parseId(String value) {
		if (value == null || value.isBlank() || "null".equals(value)) {
			return null;
		}
		try {
			return UUID.fromString(value.trim());
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static String validationDetail(java.util.Set<jakarta.validation.ConstraintViolation<Decision>> violations) {
		return violations.stream()
			.map((violation) -> violation.getPropertyPath() + ": " + violation.getMessage())
			.sorted()
			.reduce((left, right) -> left + "; " + right)
			.orElse("empty");
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}

	private static String trim(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String stripped = value.strip();
		return stripped.length() <= 500 ? stripped : stripped.substring(0, 500);
	}

	private static String stripFence(String output) {
		String text = output == null ? "" : output.strip();
		if (text.startsWith("```")) {
			int lineEnd = text.indexOf('\n');
			text = lineEnd >= 0 ? text.substring(lineEnd + 1) : "";
			if (text.endsWith("```")) {
				text = text.substring(0, text.length() - 3);
			}
		}
		return text.strip();
	}

	private static String loadPrompt() {
		try {
			return new ClassPathResource("prompts/promise-reconciliation.txt").getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load the reconciliation prompt", ex);
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Decision(
			@NotBlank @Pattern(
					regexp = "NEW_PROMISE|SAME_PROMISE_OR_REAFFIRMATION|REVISED_PROMISE|PROGRESS_UPDATE|CONTRADICTION|WITHDRAWAL_OR_CLOSURE|UNRELATED|REVIEW_REQUIRED|UNCERTAIN",
					message = "unsupported") String outcome,
			String promiseId,
			@NotEmpty List<@NotBlank String> statementReferenceIds,
			String previousTerms, String newTerms, String reason, BigDecimal progressPercent) {
	}

}
