package com.promiseledger.assessment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.promiseledger.evidence.Evidence;
import com.promiseledger.evidence.EvidenceRepository;
import com.promiseledger.extraction.LlmClient;
import com.promiseledger.promise.ProgressObservation;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEvent;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.transcript.ContentHash;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PromiseAssessmentService {

	private static final Logger logger = LoggerFactory.getLogger(PromiseAssessmentService.class);

	private static final Set<String> PROGRESS = Set.of("ON_TRACK", "AT_RISK", "BEHIND", "INSUFFICIENT_EVIDENCE");

	private static final Set<String> OUTCOMES = Set.of("ACHIEVED", "PARTIALLY_ACHIEVED", "MISSED", "UNDETERMINED");

	private static final Set<String> ATTRIBUTIONS = Set.of("REPORTED", "EVIDENCE", "INFERRED");

	private final TranscriptRepository transcriptRepository;

	private final PromiseRepository promiseRepository;

	private final PromiseEventRepository promiseEventRepository;

	private final ProgressObservationRepository progressObservationRepository;

	private final EvidenceRepository evidenceRepository;

	private final PromisePeriodAssessmentRepository assessmentRepository;

	private final LlmClient llmClient;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionTemplate transactionTemplate;

	private final String systemPrompt;

	public PromiseAssessmentService(TranscriptRepository transcriptRepository, PromiseRepository promiseRepository,
			PromiseEventRepository promiseEventRepository, ProgressObservationRepository progressObservationRepository,
			EvidenceRepository evidenceRepository, PromisePeriodAssessmentRepository assessmentRepository,
			LlmClient llmClient, JsonMapper jsonMapper, Validator validator, TransactionTemplate transactionTemplate) {
		this.transcriptRepository = transcriptRepository;
		this.promiseRepository = promiseRepository;
		this.promiseEventRepository = promiseEventRepository;
		this.progressObservationRepository = progressObservationRepository;
		this.evidenceRepository = evidenceRepository;
		this.assessmentRepository = assessmentRepository;
		this.llmClient = llmClient;
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.transactionTemplate = transactionTemplate;
		this.systemPrompt = loadPrompt();
	}

	public void assessTranscriptQuarter(UUID transcriptId, UUID runId) {
		Quarter quarter = this.transactionTemplate.execute((status) -> {
			Transcript transcript = this.transcriptRepository.findById(transcriptId).orElse(null);
			if (transcript == null) {
				return null;
			}
			return new Quarter(transcript.getCompany().getId(), transcript.getFiscalYear(), transcript.getFiscalQuarter());
		});
		if (quarter == null) {
			return;
		}
		assessQuarter(quarter.companyId(), quarter.year(), quarter.quarter(), runId);
	}

	private final ThreadLocal<AssessmentCause> cause = new ThreadLocal<>();

	public void assessQuarter(UUID companyId, int fiscalYear, int fiscalQuarter, UUID runId, AssessmentCause cause) {
		this.cause.set(cause);
		try {
			assessQuarter(companyId, fiscalYear, fiscalQuarter, runId);
		}
		finally {
			this.cause.remove();
		}
	}

	public void assessQuarter(UUID companyId, int fiscalYear, int fiscalQuarter, UUID runId) {
		List<UUID> promiseIds = this.promiseRepository.findByTranscriptCompanyId(companyId)
			.stream()
			.map(Promise::getId)
			.toList();
		for (UUID promiseId : promiseIds) {
			try {
				this.transactionTemplate.executeWithoutResult(
						(status) -> assessOne(promiseId, fiscalYear, fiscalQuarter, runId));
			}
			catch (RuntimeException ex) {
				logger.error("promiseId={} runId={} stage=promise-assessment status=failed reason={}", promiseId, runId,
						ex.getMessage());
			}
		}
	}

	private void assessOne(UUID promiseId, int fiscalYear, int fiscalQuarter, UUID runId) {
		Promise promise = this.promiseRepository.findById(promiseId).orElse(null);
		if (promise == null) {
			return;
		}
		LocalDate periodStart = periodStart(fiscalYear, fiscalQuarter);
		LocalDate periodEnd = periodStart.plusMonths(3).minusDays(1);
		List<PromiseEvent> events = this.promiseEventRepository.findByPromiseId(promiseId);
		List<ProgressObservation> observations = this.progressObservationRepository.findByPromiseId(promiseId);
		List<Evidence> evidence = this.evidenceRepository.findByPromiseId(promiseId);
		List<PromisePeriodAssessment> prior = this.assessmentRepository.findByPromiseIdOrderByVersionAsc(promiseId);
		String lifecycle = lifecycle(promise, events);
		Map<UUID, StatementReference> evidenceStatements = evidenceStatements(events, observations);
		String runKey = runKey(promiseId, periodStart, periodEnd, lifecycle, events, observations, evidence,
				evidenceStatements);
		if (prior.stream().anyMatch((assessment) -> periodStart.equals(assessment.getPeriodStart())
				&& periodEnd.equals(assessment.getPeriodEnd()) && runKey.equals(assessment.getRunKey()))) {
			logger.info(
					"promiseId={} runId={} stage=promise-assessment status=skipped reason=same-run-key periodStart={}",
					promiseId, runId, periodStart);
			return;
		}
		Set<String> reportedText = reportedText(promise, events, observations, evidence, evidenceStatements.values());
		if (!hasProgressRecord(events, observations, evidence)) {
			save(promise, periodStart, periodEnd, lifecycle, "INSUFFICIENT_EVIDENCE", "UNDETERMINED",
					"No progress evidence is recorded for this quarter.", null, null, null,
					"A missing update is not treated as a miss.", runKey, prior, List.of(), runId);
			return;
		}
		Decision decision = classify(promise, lifecycle, periodStart, periodEnd, events, observations, evidence,
				evidenceStatements, prior, reportedText);
		List<StatementReference> cited = decision.statementReferenceIds() == null ? List.of()
				: decision.statementReferenceIds().stream().map(PromiseAssessmentService::parseId).map(evidenceStatements::get)
					.toList();
		save(promise, periodStart, periodEnd, lifecycle, decision.progress(), decision.outcome(), decision.explanation(),
				decision.interpretation(), decision.attribution(), confidence(decision.confidence()), decision.uncertainty(),
				runKey, prior, cited, runId);
	}

	private Decision classify(Promise promise, String lifecycle, LocalDate periodStart, LocalDate periodEnd,
			List<PromiseEvent> events, List<ProgressObservation> observations, List<Evidence> evidence,
			Map<UUID, StatementReference> evidenceStatements, List<PromisePeriodAssessment> prior,
			Set<String> reportedText) {
		String body = payload(promise, lifecycle, periodStart, periodEnd, events, observations, evidence,
				evidenceStatements, prior);
		String output;
		try {
			output = this.llmClient.complete(this.systemPrompt, body);
		}
		catch (RuntimeException ex) {
			throw new IllegalStateException("Classifier request failed.", ex);
		}
		Decision decision;
		try {
			decision = this.jsonMapper.readValue(stripFence(output), Decision.class);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		if (decision == null || !this.validator.validate(decision).isEmpty()) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		String progress = token(decision.progress());
		String outcome = token(decision.outcome());
		if (!PROGRESS.contains(progress) || !OUTCOMES.contains(outcome)) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		List<String> cited = new ArrayList<>();
		if (decision.statementReferenceIds() != null) {
			for (String raw : decision.statementReferenceIds()) {
				UUID id = parseId(raw);
				if (id == null || !evidenceStatements.containsKey(id)) {
					throw new IllegalStateException("Classifier output was rejected.");
				}
				cited.add(id.toString());
			}
		}
		if ("INSUFFICIENT_EVIDENCE".equals(progress)) {
			outcome = "UNDETERMINED";
		}
		else if (cited.isEmpty()) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		String attribution = attribution(decision.attribution());
		if (!"INSUFFICIENT_EVIDENCE".equals(progress) && attribution == null) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		String explanation = decision.explanation() == null ? "" : decision.explanation().strip();
		if (explanation.isBlank() || reportedText.contains(explanation)) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		return new Decision(progress, outcome, cited, explanation, distinctNote(decision.interpretation(), reportedText),
				attribution, decision.confidence(), distinctNote(decision.uncertainty(), reportedText));
	}

	private void save(Promise promise, LocalDate periodStart, LocalDate periodEnd, String lifecycle, String progress,
			String outcome, String explanation, String interpretation, String attribution, BigDecimal confidence,
			String uncertainty, String runKey, List<PromisePeriodAssessment> prior, List<StatementReference> cited,
			UUID runId) {
		int version = prior.stream()
			.filter((assessment) -> periodStart.equals(assessment.getPeriodStart())
					&& periodEnd.equals(assessment.getPeriodEnd()))
			.mapToInt(PromisePeriodAssessment::getVersion)
			.max()
			.orElse(0) + 1;
		PromisePeriodAssessment assessment = new PromisePeriodAssessment(promise, periodStart, periodEnd, progress,
				explanation, version, Instant.now());
		assessment.setLifecycleStatus(lifecycle);
		assessment.setOutcome(outcome);
		assessment.setInterpretation(interpretation);
		assessment.setAttribution(attribution);
		assessment.setConfidence(confidence);
		assessment.setUncertainty(uncertainty);
		assessment.setRunKey(runKey);
		AssessmentCause current = this.cause.get();
		if (current != null) {
			assessment.setRegenerationReason(version == 1
					? "Generated from FY%d Q%d transcript.".formatted(current.fiscalYear(), current.fiscalQuarter())
					: "Regenerated because a newly uploaded FY%d Q%d transcript revealed evidence relevant to this assessment."
						.formatted(current.fiscalYear(), current.fiscalQuarter()));
			assessment.setTriggerTranscriptId(current.transcriptId());
			assessment.setTriggerRunId(current.reconciliationRunId());
			assessment.setSupersededVersion(version > 1 ? version - 1 : null);
		}
		cited.forEach(assessment.getStatements()::add);
		this.assessmentRepository.saveAndFlush(assessment);
		logger.info(
				"promiseId={} runId={} stage=promise-assessment status=applied periodStart={} version={} progress={} outcome={} evidenceCount={}",
				promise.getId(), runId, periodStart, version, progress, outcome, cited.size());
	}

	private String payload(Promise promise, String lifecycle, LocalDate periodStart, LocalDate periodEnd,
			List<PromiseEvent> events, List<ProgressObservation> observations, List<Evidence> evidence,
			Map<UUID, StatementReference> evidenceStatements, List<PromisePeriodAssessment> prior) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("promiseId", promise.getId());
		body.put("originalTerms", promise.getStatement());
		body.put("lifecycle", lifecycle);
		body.put("periodStart", periodStart);
		body.put("periodEnd", periodEnd);
		body.put("events", events.stream().sorted(Comparator.comparing(PromiseEvent::getId)).map((event) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("eventId", event.getId());
			item.put("eventType", event.getEventType());
			item.put("previousTerms", event.getPreviousTerms());
			item.put("newTerms", event.getNewTerms());
			item.put("statementReferenceIds", event.getStatements().stream().map(StatementReference::getId).toList());
			return item;
		}).toList());
		body.put("observations", observations.stream().sorted(Comparator.comparing(ProgressObservation::getId)).map((observation) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("observationId", observation.getId());
			item.put("summary", observation.getSummary());
			item.put("progressPercent", observation.getProgressPercent());
			item.put("statementReferenceIds",
					observation.getStatements().stream().map(StatementReference::getId).toList());
			return item;
		}).toList());
		body.put("evidence", evidence.stream().sorted(Comparator.comparing(Evidence::getId)).map((item) -> {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("evidenceId", item.getId());
			row.put("text", item.getText());
			return row;
		}).toList());
		body.put("evidenceStatementIds", evidenceStatements.keySet().stream().sorted(Comparator.naturalOrder()).toList());
		body.put("priorAssessments", prior.stream().map((assessment) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("periodStart", assessment.getPeriodStart());
			item.put("version", assessment.getVersion());
			item.put("progress", assessment.getStatus());
			item.put("outcome", assessment.getOutcome());
			item.put("explanation", assessment.getExplanation());
			return item;
		}).toList());
		try {
			return this.jsonMapper.writeValueAsString(body);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier request could not be built.");
		}
	}

	private static boolean hasProgressRecord(List<PromiseEvent> events, List<ProgressObservation> observations,
			List<Evidence> evidence) {
		return !observations.isEmpty() || !evidence.isEmpty()
				|| events.stream().anyMatch((event) -> !"CREATED".equals(event.getEventType()));
	}

	private static Map<UUID, StatementReference> evidenceStatements(List<PromiseEvent> events,
			List<ProgressObservation> observations) {
		Map<UUID, StatementReference> statements = new LinkedHashMap<>();
		for (PromiseEvent event : events) {
			if (!"CREATED".equals(event.getEventType())) {
				event.getStatements().forEach((statement) -> statements.put(statement.getId(), statement));
			}
		}
		for (ProgressObservation observation : observations) {
			observation.getStatements().forEach((statement) -> statements.put(statement.getId(), statement));
		}
		return statements;
	}

	private static String lifecycle(Promise promise, List<PromiseEvent> events) {
		if ("WITHDRAWN".equals(promise.getLifecycleStatus())
				|| events.stream().anyMatch((event) -> "WITHDRAWN".equals(event.getEventType()))) {
			return "WITHDRAWN";
		}
		if ("CLOSED".equals(promise.getLifecycleStatus())
				|| events.stream().anyMatch((event) -> "CLOSED".equals(event.getEventType()))) {
			return "CLOSED";
		}
		return "ACTIVE";
	}

	private static String runKey(UUID promiseId, LocalDate periodStart, LocalDate periodEnd, String lifecycle,
			List<PromiseEvent> events, List<ProgressObservation> observations, List<Evidence> evidence,
			Map<UUID, StatementReference> evidenceStatements) {
		StringBuilder text = new StringBuilder();
		text.append(promiseId).append('|').append(periodStart).append('|').append(periodEnd).append('|')
			.append(lifecycle).append('\n');
		events.stream().sorted(Comparator.comparing(PromiseEvent::getId)).forEach((event) -> text.append(event.getId())
			.append('|')
			.append(event.getEventType())
			.append('|')
			.append(blank(event.getPreviousTerms()))
			.append('|')
			.append(blank(event.getNewTerms()))
			.append('\n'));
		observations.stream().sorted(Comparator.comparing(ProgressObservation::getId)).forEach(
				(observation) -> text.append(observation.getId()).append('|').append(observation.getSummary()).append('\n'));
		evidence.stream()
			.sorted(Comparator.comparing(Evidence::getId))
			.forEach((item) -> text.append(item.getId()).append('|').append(item.getText()).append('\n'));
		evidenceStatements.keySet().stream().sorted(Comparator.naturalOrder()).forEach((id) -> text.append(id).append('\n'));
		return ContentHash.sha256(text.toString());
	}

	private static Set<String> reportedText(Promise promise, List<PromiseEvent> events,
			List<ProgressObservation> observations, List<Evidence> evidence,
			java.util.Collection<StatementReference> statements) {
		Set<String> text = new HashSet<>();
		addText(text, promise.getStatement());
		addText(text, promise.getSourceQuote());
		events.forEach((event) -> {
			addText(text, event.getPreviousTerms());
			addText(text, event.getNewTerms());
		});
		observations.forEach((observation) -> addText(text, observation.getSummary()));
		evidence.forEach((item) -> addText(text, item.getText()));
		statements.forEach((statement) -> addText(text, statement.getExactText()));
		return text;
	}

	private static void addText(Set<String> text, String value) {
		if (value != null && !value.isBlank()) {
			text.add(value.strip());
		}
	}

	private static String distinctNote(String value, Set<String> reportedText) {
		if (value == null || value.isBlank() || reportedText.contains(value.strip())) {
			return null;
		}
		return value.strip();
	}

	private static String attribution(String value) {
		String token = token(value);
		return ATTRIBUTIONS.contains(token) ? token : null;
	}

	private static BigDecimal confidence(BigDecimal value) {
		if (value == null || value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(BigDecimal.ONE) > 0) {
			return null;
		}
		return value.setScale(4, RoundingMode.HALF_UP);
	}

	private static LocalDate periodStart(int fiscalYear, int fiscalQuarter) {
		int month = fiscalQuarter >= 1 && fiscalQuarter <= 4 ? ((fiscalQuarter - 1) * 3) + 1 : 1;
		return LocalDate.of(fiscalYear, month, 1);
	}

	private static String token(String value) {
		return value == null ? "" : value.strip().toUpperCase(java.util.Locale.ROOT);
	}

	private static String blank(String value) {
		return value == null ? "" : value;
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
			return new ClassPathResource("prompts/promise-assessment.txt").getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load the promise assessment prompt", ex);
		}
	}

	private record Quarter(UUID companyId, int year, int quarter) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Decision(
			@NotBlank @Pattern(regexp = "ON_TRACK|AT_RISK|BEHIND|INSUFFICIENT_EVIDENCE",
					message = "unsupported") String progress,
			@NotBlank @Pattern(regexp = "ACHIEVED|PARTIALLY_ACHIEVED|MISSED|UNDETERMINED",
					message = "unsupported") String outcome,
			List<String> statementReferenceIds, @NotBlank String explanation, String interpretation, String attribution,
			BigDecimal confidence, String uncertainty) {
	}

}
