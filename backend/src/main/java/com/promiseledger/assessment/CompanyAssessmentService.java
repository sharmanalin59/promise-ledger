package com.promiseledger.assessment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.promiseledger.company.Company;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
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
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ContentHash;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CompanyAssessmentService {

	private static final Logger logger = LoggerFactory.getLogger(CompanyAssessmentService.class);

	private static final String QUARTERLY = "QUARTERLY";

	private static final Set<String> SOURCE_CATEGORIES = Set.of("FINANCIAL_FACT", "RISK", "OPPORTUNITY", "OUTLOOK",
			"DEVELOPMENT", "DEVELOPMENT_UPDATE");

	private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");

	private static final List<Pattern> RECOMMENDATIONS = List.of("buy", "sell", "hold", "outperform", "underperform",
			"overweight", "underweight", "price target", "investment score")
		.stream()
		.map((phrase) -> Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b", Pattern.CASE_INSENSITIVE))
		.toList();

	private final TranscriptRepository transcriptRepository;

	private final CompanyRepository companyRepository;

	private final CompanyDevelopmentRepository developmentRepository;

	private final DevelopmentUpdateRepository updateRepository;

	private final PromiseRepository promiseRepository;

	private final PromiseEventRepository promiseEventRepository;

	private final ProgressObservationRepository progressObservationRepository;

	private final EvidenceRepository evidenceRepository;

	private final PromisePeriodAssessmentRepository promiseAssessmentRepository;

	private final StatementReferenceRepository statementReferenceRepository;

	private final CompanyAssessmentRepository assessmentRepository;

	private final CompanyAssessmentInputRepository inputRepository;

	private final LlmClient llmClient;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionTemplate transactionTemplate;

	private final String systemPrompt;

	public CompanyAssessmentService(TranscriptRepository transcriptRepository, CompanyRepository companyRepository,
			CompanyDevelopmentRepository developmentRepository, DevelopmentUpdateRepository updateRepository,
			PromiseRepository promiseRepository, PromiseEventRepository promiseEventRepository,
			ProgressObservationRepository progressObservationRepository, EvidenceRepository evidenceRepository,
			PromisePeriodAssessmentRepository promiseAssessmentRepository,
			StatementReferenceRepository statementReferenceRepository, CompanyAssessmentRepository assessmentRepository,
			CompanyAssessmentInputRepository inputRepository, LlmClient llmClient, JsonMapper jsonMapper,
			Validator validator, TransactionTemplate transactionTemplate) {
		this.transcriptRepository = transcriptRepository;
		this.companyRepository = companyRepository;
		this.developmentRepository = developmentRepository;
		this.updateRepository = updateRepository;
		this.promiseRepository = promiseRepository;
		this.promiseEventRepository = promiseEventRepository;
		this.progressObservationRepository = progressObservationRepository;
		this.evidenceRepository = evidenceRepository;
		this.promiseAssessmentRepository = promiseAssessmentRepository;
		this.statementReferenceRepository = statementReferenceRepository;
		this.assessmentRepository = assessmentRepository;
		this.inputRepository = inputRepository;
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
		try {
			this.transactionTemplate.executeWithoutResult(
					(status) -> assessOne(companyId, fiscalYear, fiscalQuarter, runId));
		}
		catch (RuntimeException ex) {
			logger.error("companyId={} runId={} stage=company-assessment status=failed reason={}", companyId, runId,
					ex.getMessage(), ex);
		}
	}

	private void assessOne(UUID companyId, int fiscalYear, int fiscalQuarter, UUID runId) {
		Company company = this.companyRepository.findById(companyId).orElse(null);
		if (company == null) {
			return;
		}
		LocalDate periodStart = periodStart(fiscalYear, fiscalQuarter);
		LocalDate periodEnd = periodStart.plusMonths(3).minusDays(1);
		RecordSet records = load(companyId, fiscalYear, fiscalQuarter, periodEnd);
		List<CompanyAssessment> quarterly = this.assessmentRepository.findByCompany_IdAndAssessmentType(companyId,
				QUARTERLY);
		CompanyAssessment previous = previous(quarterly, periodStart);
		String runKey = runKey(companyId, periodStart, periodEnd, records, previous);
		if (quarterly.stream().anyMatch((assessment) -> periodStart.equals(assessment.getPeriodStart())
				&& periodEnd.equals(assessment.getPeriodEnd()) && runKey.equals(assessment.getRunKey()))) {
			logger.info("companyId={} runId={} stage=company-assessment status=skipped reason=same-run-key periodStart={}",
					companyId, runId, periodStart);
			return;
		}
		if (!records.material()) {
			save(company, periodStart, periodEnd, "There is not enough evidence to assess this company for the quarter.",
					null, null, null, null, null, runKey, quarterly, List.of(), runId);
			return;
		}
		Decision decision = classify(company, periodStart, periodEnd, records, previous);
		save(company, periodStart, periodEnd, decision.summary(), blankToNull(decision.businessDirection()),
				blankToNull(decision.keyChanges()), blankToNull(decision.inferredMeaning()), blankToNull(decision.risks()),
				blankToNull(decision.opportunities()), runKey, quarterly, records.inputs(), runId);
	}

	private Decision classify(Company company, LocalDate periodStart, LocalDate periodEnd, RecordSet records,
			CompanyAssessment previous) {
		String output;
		try {
			output = this.llmClient.complete(this.systemPrompt, payload(company, periodStart, periodEnd, records, previous));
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
		var violations = decision == null ? java.util.Set.<jakarta.validation.ConstraintViolation<Decision>>of()
				: this.validator.validate(decision);
		if (decision == null || !violations.isEmpty()) {
			String detail = violations.stream()
				.map((violation) -> violation.getPropertyPath() + ": " + violation.getMessage())
				.sorted()
				.reduce((left, right) -> left + "; " + right)
				.orElse("empty");
			throw new IllegalStateException("Classifier output was rejected. " + detail);
		}
		Set<UUID> suppliedStatements = new HashSet<>();
		records.inputs().stream().filter((input) -> "STATEMENT".equals(input.type())).forEach((input) -> suppliedStatements
			.add(input.id()));
		List<String> cited = new ArrayList<>();
		if (decision.statementReferenceIds() != null) {
			for (String raw : decision.statementReferenceIds()) {
				UUID id = parseId(raw);
				if (id == null || !suppliedStatements.contains(id)) {
					throw new IllegalStateException("Classifier output was rejected.");
				}
				cited.add(id.toString());
			}
		}
		if (!suppliedStatements.isEmpty() && cited.isEmpty()) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		String summary = decision.summary().strip();
		String businessDirection = blankToNull(decision.businessDirection());
		String keyChanges = blankToNull(decision.keyChanges());
		String inferred = blankToNull(decision.inferredMeaning());
		String risks = blankToNull(decision.risks());
		String opportunities = blankToNull(decision.opportunities());
		if (records.reportedText().contains(summary) || (previous != null && summary.equals(previous.getSummary()))) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		if (copied(businessDirection, records) || copied(keyChanges, records) || copied(risks, records)
				|| copied(opportunities, records)) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		if (inferred != null && records.reportedText().contains(inferred)) {
			inferred = null;
		}
		String written = String.join("\n", summary, text(businessDirection), text(keyChanges), text(inferred), text(risks),
				text(opportunities));
		String corpus = corpus(records, periodStart, periodEnd, previous);
		if (inventedNumber(written, corpus) || inventedRecommendation(written, corpus)) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		return new Decision(summary, businessDirection, keyChanges, inferred, risks, opportunities, cited);
	}

	private void save(Company company, LocalDate periodStart, LocalDate periodEnd, String summary,
			String businessDirection, String keyChanges, String inferredMeaning, String risks, String opportunities,
			String runKey, List<CompanyAssessment> existing, List<InputRef> inputs, UUID runId) {
		int version = existing.stream()
			.filter((assessment) -> periodStart.equals(assessment.getPeriodStart())
					&& periodEnd.equals(assessment.getPeriodEnd()))
			.mapToInt(CompanyAssessment::getVersion)
			.max()
			.orElse(0) + 1;
		CompanyAssessment assessment = new CompanyAssessment(company, QUARTERLY, periodStart, periodEnd, Instant.now(),
				version, summary, "DRAFT");
		assessment.setBusinessDirection(businessDirection);
		assessment.setKeyChanges(keyChanges);
		assessment.setInferredMeaning(inferredMeaning);
		assessment.setRisks(risks);
		assessment.setOpportunities(opportunities);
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
		assessment = this.assessmentRepository.saveAndFlush(assessment);
		for (InputRef input : inputs) {
			this.inputRepository.save(new CompanyAssessmentInput(assessment, input.type(), input.id()));
		}
		this.inputRepository.flush();
		logger.info(
				"companyId={} runId={} stage=company-assessment status=applied periodStart={} version={} inputCount={}",
				company.getId(), runId, periodStart, version, inputs.size());
	}

	private RecordSet load(UUID companyId, int fiscalYear, int fiscalQuarter, LocalDate periodEnd) {
		List<InputRef> inputs = new ArrayList<>();
		Set<String> reported = new HashSet<>();
		StringBuilder corpus = new StringBuilder();
		List<Map<String, Object>> developments = new ArrayList<>();
		for (CompanyDevelopment development : this.developmentRepository.findByCompany_Id(companyId)) {
			inputs.add(new InputRef("DEVELOPMENT", development.getId()));
			addText(reported, corpus, development.getDescription());
			List<DevelopmentUpdate> updates = this.updateRepository
				.findByDevelopmentIdOrderByReportedAtAsc(development.getId());
			List<Map<String, Object>> updateRows = new ArrayList<>();
			for (DevelopmentUpdate update : updates) {
				inputs.add(new InputRef("DEVELOPMENT_UPDATE", update.getId()));
				addText(reported, corpus, update.getSummary());
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("updateId", update.getId());
				row.put("reportedAt", update.getReportedAt());
				row.put("summary", update.getSummary());
				updateRows.add(row);
			}
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("developmentId", development.getId());
			row.put("developmentType", development.getDevelopmentType());
			row.put("status", development.getStatus());
			row.put("description", development.getDescription());
			row.put("impactDirection", development.getImpactDirection());
			row.put("impactAreas", development.getImpactAreas());
			row.put("updates", updateRows);
			developments.add(row);
		}
		List<Map<String, Object>> promises = new ArrayList<>();
		boolean promiseProgress = false;
		for (Promise promise : this.promiseRepository.findByTranscriptCompanyId(companyId)) {
			List<PromiseEvent> events = this.promiseEventRepository.findByPromiseId(promise.getId());
			List<ProgressObservation> observations = this.progressObservationRepository.findByPromiseId(promise.getId());
			List<Evidence> evidence = this.evidenceRepository.findByPromiseId(promise.getId());
			List<PromisePeriodAssessment> assessments = this.promiseAssessmentRepository
				.findByPromiseIdOrderByVersionAsc(promise.getId())
				.stream()
				.filter((assessment) -> !assessment.getPeriodEnd().isAfter(periodEnd))
				.toList();
			boolean progress = observations.stream().findAny().isPresent() || !evidence.isEmpty()
					|| events.stream().anyMatch((event) -> !"CREATED".equals(event.getEventType()))
					|| assessments.stream().anyMatch((assessment) -> !"INSUFFICIENT_EVIDENCE".equals(assessment.getStatus()));
			if (!progress && developments.isEmpty()) {
				continue;
			}
			if (progress) {
				promiseProgress = true;
			}
			inputs.add(new InputRef("PROMISE", promise.getId()));
			addText(reported, corpus, promise.getStatement());
			addText(reported, corpus, promise.getSourceQuote());
			List<Map<String, Object>> eventRows = new ArrayList<>();
			for (PromiseEvent event : events) {
				inputs.add(new InputRef("PROMISE_EVENT", event.getId()));
				addText(reported, corpus, event.getPreviousTerms());
				addText(reported, corpus, event.getNewTerms());
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("eventId", event.getId());
				row.put("eventType", event.getEventType());
				row.put("previousTerms", event.getPreviousTerms());
				row.put("newTerms", event.getNewTerms());
				eventRows.add(row);
			}
			List<Map<String, Object>> observationRows = new ArrayList<>();
			for (ProgressObservation observation : observations) {
				inputs.add(new InputRef("PROGRESS_OBSERVATION", observation.getId()));
				addText(reported, corpus, observation.getSummary());
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("observationId", observation.getId());
				row.put("summary", observation.getSummary());
				row.put("progressPercent", observation.getProgressPercent());
				observationRows.add(row);
			}
			for (Evidence item : evidence) {
				inputs.add(new InputRef("EVIDENCE", item.getId()));
				addText(reported, corpus, item.getText());
			}
			List<Map<String, Object>> assessmentRows = new ArrayList<>();
			for (PromisePeriodAssessment assessment : assessments) {
				inputs.add(new InputRef("PROMISE_ASSESSMENT", assessment.getId()));
				addText(reported, corpus, assessment.getExplanation());
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("assessmentId", assessment.getId());
				row.put("periodStart", assessment.getPeriodStart());
				row.put("progress", assessment.getStatus());
				row.put("outcome", assessment.getOutcome());
				row.put("lifecycle", assessment.getLifecycleStatus());
				row.put("explanation", assessment.getExplanation());
				assessmentRows.add(row);
			}
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("promiseId", promise.getId());
			row.put("statement", promise.getStatement());
			row.put("lifecycle", promise.getLifecycleStatus());
			row.put("events", eventRows);
			row.put("observations", observationRows);
			row.put("assessments", assessmentRows);
			promises.add(row);
		}
		List<Map<String, Object>> statements = new ArrayList<>();
		for (StatementReference reference : this.statementReferenceRepository
			.findBySourceDocument_Company_IdAndFiscalYearAndFiscalQuarter(companyId, fiscalYear, fiscalQuarter)) {
			if (reference.getCategories().stream().noneMatch(SOURCE_CATEGORIES::contains)) {
				continue;
			}
			inputs.add(new InputRef("STATEMENT", reference.getId()));
			addText(reported, corpus, reference.getExactText());
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("statementReferenceId", reference.getId());
			row.put("exactQuote", reference.getExactText());
			row.put("categories", reference.getCategories());
			row.put("attribution", reference.getAttribution());
			statements.add(row);
		}
		boolean material = !developments.isEmpty() || promiseProgress || !statements.isEmpty();
		return new RecordSet(inputs, reported, corpus.toString(), developments, promises, statements, material);
	}

	private String payload(Company company, LocalDate periodStart, LocalDate periodEnd, RecordSet records,
			CompanyAssessment previous) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("companyId", company.getId());
		body.put("assessmentType", QUARTERLY);
		body.put("periodStart", periodStart);
		body.put("periodEnd", periodEnd);
		body.put("developments", records.developments());
		body.put("promises", records.promises());
		body.put("statements", records.statements());
		if (previous != null) {
			Map<String, Object> prior = new LinkedHashMap<>();
			prior.put("periodStart", previous.getPeriodStart());
			prior.put("version", previous.getVersion());
			prior.put("summary", previous.getSummary());
			prior.put("businessDirection", previous.getBusinessDirection());
			prior.put("keyChanges", previous.getKeyChanges());
			prior.put("risks", previous.getRisks());
			prior.put("opportunities", previous.getOpportunities());
			prior.put("inferredMeaning", previous.getInferredMeaning());
			body.put("previousQuarterlyAssessment", prior);
		}
		try {
			return this.jsonMapper.writeValueAsString(body);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier request could not be built.");
		}
	}

	private static CompanyAssessment previous(List<CompanyAssessment> quarterly, LocalDate periodStart) {
		return quarterly.stream()
			.filter((assessment) -> assessment.getPeriodEnd().isBefore(periodStart))
			.max(Comparator.comparing(CompanyAssessment::getPeriodEnd).thenComparingInt(CompanyAssessment::getVersion))
			.orElse(null);
	}

	private static String runKey(UUID companyId, LocalDate periodStart, LocalDate periodEnd, RecordSet records,
			CompanyAssessment previous) {
		StringBuilder text = new StringBuilder();
		text.append(companyId).append('|').append(QUARTERLY).append('|').append(periodStart).append('|')
			.append(periodEnd).append('\n');
		records.inputs().stream()
			.sorted(Comparator.comparing(InputRef::type).thenComparing(InputRef::id))
			.forEach((input) -> text.append(input.type()).append('|').append(input.id()).append('\n'));
		text.append(previous == null ? "none" : previous.getId());
		return ContentHash.sha256(text.toString());
	}

	private static String corpus(RecordSet records, LocalDate periodStart, LocalDate periodEnd,
			CompanyAssessment previous) {
		StringBuilder text = new StringBuilder(records.corpus());
		text.append('\n').append(periodStart).append('\n').append(periodEnd);
		if (previous != null) {
			text.append('\n').append(text(previous.getSummary()));
			text.append('\n').append(text(previous.getBusinessDirection()));
			text.append('\n').append(text(previous.getKeyChanges()));
			text.append('\n').append(text(previous.getRisks()));
			text.append('\n').append(text(previous.getOpportunities()));
			text.append('\n').append(text(previous.getInferredMeaning()));
		}
		return text.toString();
	}

	private static boolean inventedNumber(String written, String corpus) {
		Matcher matcher = NUMBER.matcher(written);
		while (matcher.find()) {
			if (!corpus.contains(matcher.group())) {
				return true;
			}
		}
		return false;
	}

	private static boolean inventedRecommendation(String written, String corpus) {
		for (Pattern recommendation : RECOMMENDATIONS) {
			if (recommendation.matcher(written).find() && !recommendation.matcher(corpus).find()) {
				return true;
			}
		}
		return false;
	}

	private static void addText(Set<String> reported, StringBuilder corpus, String value) {
		if (value == null || value.isBlank()) {
			return;
		}
		reported.add(value.strip());
		corpus.append('\n').append(value.strip());
	}

	private static boolean copied(String field, RecordSet records) {
		return field != null && records.reportedText().contains(field);
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static String text(String value) {
		return value == null ? "" : value;
	}

	private static LocalDate periodStart(int fiscalYear, int fiscalQuarter) {
		int month = fiscalQuarter >= 1 && fiscalQuarter <= 4 ? ((fiscalQuarter - 1) * 3) + 1 : 1;
		return LocalDate.of(fiscalYear, month, 1);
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
			return new ClassPathResource("prompts/company-assessment.txt").getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load the company assessment prompt", ex);
		}
	}

	private record Quarter(UUID companyId, int year, int quarter) {
	}

	private record InputRef(String type, UUID id) {
	}

	private record RecordSet(List<InputRef> inputs, Set<String> reportedText, String corpus,
			List<Map<String, Object>> developments, List<Map<String, Object>> promises,
			List<Map<String, Object>> statements, boolean material) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Decision(@NotBlank String summary, String businessDirection, String keyChanges, String inferredMeaning,
			String risks, String opportunities, List<String> statementReferenceIds) {
	}

}
