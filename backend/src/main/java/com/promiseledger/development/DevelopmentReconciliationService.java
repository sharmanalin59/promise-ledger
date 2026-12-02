package com.promiseledger.development;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.statement.ReportingDate;
import com.promiseledger.reconciliation.ObjectiveText;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.extraction.LlmClient;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DevelopmentReconciliationService {

	private static final Logger logger = LoggerFactory.getLogger(DevelopmentReconciliationService.class);

	private static final Set<String> DEVELOPMENT_CATEGORIES = Set.of("DEVELOPMENT", "DEVELOPMENT_UPDATE");

	private static final Set<String> LINKED_OUTCOMES = Set.of("UPDATE", "RESOLUTION");

	private static final Set<String> TYPES = Set.of("FINANCIAL", "LEGAL_REGULATORY", "OPERATIONAL", "STRATEGIC",
			"EXTERNAL");

	private static final Set<String> ATTRIBUTIONS = Set.of("REPORTED", "EVIDENCE", "INFERRED");

	private static final Set<String> RELATIONSHIPS = Set.of("AFFECTS", "ENABLES", "BLOCKS", "CONTRADICTS");

	private static final List<String> IMPACT_AREAS = List.of("REVENUE", "MARGIN", "COSTS", "ASSETS", "LIABILITIES",
			"OPERATIONS");

	private final StatementReferenceRepository statementReferenceRepository;

	private final CompanyDevelopmentRepository developmentRepository;

	private final DevelopmentUpdateRepository updateRepository;

	private final PromiseRepository promiseRepository;

	private final PromiseDevelopmentRepository promiseDevelopmentRepository;

	private final PromiseDevelopmentSupportRepository supportRepository;

	private final DevelopmentReconciliationRepository reconciliationRepository;

	private final LlmClient llmClient;

	private final JdbcTemplate jdbcTemplate;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionTemplate transactionTemplate;

	private final String systemPrompt;

	public DevelopmentReconciliationService(StatementReferenceRepository statementReferenceRepository,
			CompanyDevelopmentRepository developmentRepository, DevelopmentUpdateRepository updateRepository,
			PromiseRepository promiseRepository, PromiseDevelopmentRepository promiseDevelopmentRepository,
			PromiseDevelopmentSupportRepository supportRepository,
			DevelopmentReconciliationRepository reconciliationRepository, LlmClient llmClient, JdbcTemplate jdbcTemplate,
			JsonMapper jsonMapper, Validator validator, TransactionTemplate transactionTemplate) {
		this.statementReferenceRepository = statementReferenceRepository;
		this.developmentRepository = developmentRepository;
		this.updateRepository = updateRepository;
		this.promiseRepository = promiseRepository;
		this.promiseDevelopmentRepository = promiseDevelopmentRepository;
		this.supportRepository = supportRepository;
		this.reconciliationRepository = reconciliationRepository;
		this.llmClient = llmClient;
		this.jdbcTemplate = jdbcTemplate;
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.transactionTemplate = transactionTemplate;
		this.systemPrompt = loadPrompt();
	}

	public int reconcile(List<StatementReference> references, UUID runId) {
		List<UUID> seen = new ArrayList<>();
		int failures = 0;
		for (StatementReference incoming : references) {
			if (incoming == null || incoming.getId() == null || seen.contains(incoming.getId())) {
				continue;
			}
			seen.add(incoming.getId());
			try {
				this.transactionTemplate.executeWithoutResult((status) -> reconcileOne(incoming.getId(), runId));
			}
			catch (RuntimeException ex) {
				failures++;
				logger.error("statementReferenceId={} runId={} stage=development-reconciliation status=failed reason={}",
						incoming.getId(), runId, ex.getMessage(), ex);
			}
		}
		return failures;
	}

	public boolean releaseUnlinked(UUID statementReferenceId) {
		Boolean released = this.transactionTemplate.execute((status) -> {
			DevelopmentReconciliation existing = this.reconciliationRepository
				.findByStatementReferenceId(statementReferenceId)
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
		if (reference == null || reference.getCategories().stream().noneMatch(DEVELOPMENT_CATEGORIES::contains)) {
			return;
		}
		if (this.reconciliationRepository.findByStatementReferenceId(statementReferenceId).isPresent()) {
			logger.info(
					"statementReferenceId={} runId={} stage=development-reconciliation status=skipped reason=already-reconciled",
					statementReferenceId, runId);
			return;
		}
		UUID companyId = reference.getSourceDocument().getCompany().getId();
		List<String> terms = ObjectiveText.terms(ObjectiveText.normalize(reference.getExactText()));
		List<DevelopmentCandidate> candidates = developments(companyId, terms);
		List<PromiseCandidate> promises = promises(companyId, terms, ReportingDate.of(reference).date());
		logger.info(
				"statementReferenceId={} runId={} stage=development-retrieval candidateCount={} promiseCandidateCount={} status=ok",
				statementReferenceId, runId, candidates.size(), promises.size());
		Decision decision = classify(reference, candidates, promises);
		CompanyDevelopment development = apply(reference, decision);
		this.reconciliationRepository.saveAndFlush(new DevelopmentReconciliation(reference, decision.outcome(),
				development, decision.attribution(), candidates.size(), trim(decision.reason()), runId));
		logger.info(
				"statementReferenceId={} runId={} stage=development-reconciliation outcome={} developmentId={} candidateCount={} status=applied",
				statementReferenceId, runId, decision.outcome(), development == null ? null : development.getId(),
				candidates.size());
	}

	private Decision classify(StatementReference reference, List<DevelopmentCandidate> candidates,
			List<PromiseCandidate> promises) {
		String body = payload(reference, candidates, promises);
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
		String outcome = "UNCERTAIN".equals(decision.outcome()) ? "REVIEW_REQUIRED" : decision.outcome();
		List<UUID> statementIds = decision.statementReferenceIds().stream().map(DevelopmentReconciliationService::parseId)
			.toList();
		if (statementIds.stream().anyMatch((id) -> id == null || !id.equals(reference.getId()))) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		UUID parsedDevelopmentId = parseId(decision.developmentId());
		boolean knownDevelopment = parsedDevelopmentId != null && candidates.stream()
			.anyMatch((candidate) -> candidate.id().equals(parsedDevelopmentId));
		if (LINKED_OUTCOMES.contains(outcome) && !knownDevelopment) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		String attribution = attribution(decision.attribution());
		if (LINKED_OUTCOMES.contains(outcome) || "NEW_DEVELOPMENT".equals(outcome)) {
			if (attribution == null) {
				throw new IllegalStateException("Classifier output was rejected.");
			}
		}
		if ("NEW_DEVELOPMENT".equals(outcome) && developmentType(decision.developmentType()) == null) {
			throw new IllegalStateException("Classifier output was rejected.");
		}
		UUID developmentId = LINKED_OUTCOMES.contains(outcome) ? parsedDevelopmentId : null;
		UUID promiseId = suppliedPromise(parseId(decision.promiseId()), promises);
		String relationship = promiseId == null ? null : relationship(decision.relationshipType());
		String relationshipAttribution = relationship == null ? null : attribution(decision.relationshipAttribution());
		if (relationship == null || relationshipAttribution == null) {
			promiseId = null;
			relationship = null;
			relationshipAttribution = null;
		}
		return new Decision(outcome, developmentId == null ? null : developmentId.toString(),
				decision.statementReferenceIds(), decision.developmentType(), decision.status(),
				decision.impactDirection(), decision.impactAreas(), attribution,
				promiseId == null ? null : promiseId.toString(), relationship, relationshipAttribution, decision.reason());
	}

	private CompanyDevelopment apply(StatementReference reference, Decision decision) {
		CompanyDevelopment existing = decision.developmentId() == null ? null
				: this.developmentRepository.findById(UUID.fromString(decision.developmentId())).orElseThrow();
		return switch (decision.outcome()) {
			case "NEW_DEVELOPMENT" -> create(reference, decision);
			case "UPDATE" -> continueDevelopment(existing, reference, decision);
			case "RESOLUTION" -> resolve(existing, reference, decision);
			default -> null;
		};
	}

	private CompanyDevelopment create(StatementReference reference, Decision decision) {
		String status = "OPEN".equals(token(decision.status())) ? "OPEN" : "ONGOING";
		CompanyDevelopment development = new CompanyDevelopment(reference.getSourceDocument().getCompany(),
				developmentType(decision.developmentType()), status, reference.getExactText());
		development.setAttribution(decision.attribution());
		ReportingDate.Value reported = ReportingDate.of(reference);
		development.setFirstReportedDate(reported.date());
		development.setFirstReportedPrecision(reported.precision());
		development.setLatestActivityDate(reported.date());
		applyReportedImpact(development, decision);
		development = this.developmentRepository.saveAndFlush(development);
		DevelopmentUpdate update = saveUpdate(development, reference, decision);
		linkPromise(development, update, decision);
		return development;
	}

	private CompanyDevelopment continueDevelopment(CompanyDevelopment development, StatementReference reference,
			Decision decision) {
		applyReportedImpact(development, decision);
		this.developmentRepository.saveAndFlush(development);
		DevelopmentUpdate update = saveUpdate(development, reference, decision);
		linkPromise(development, update, decision);
		return development;
	}

	private CompanyDevelopment resolve(CompanyDevelopment development, StatementReference reference, Decision decision) {
		development.setStatus("RESOLVED");
		applyReportedImpact(development, decision);
		this.developmentRepository.saveAndFlush(development);
		DevelopmentUpdate update = saveUpdate(development, reference, decision);
		linkPromise(development, update, decision);
		return development;
	}

	public boolean linkPersistedUpdate(UUID updateId, UUID promiseId, UUID runId) {
		Boolean linked = this.transactionTemplate.execute((status) -> {
			DevelopmentUpdate update = this.updateRepository.findById(updateId).orElse(null);
			Promise promise = this.promiseRepository.findById(promiseId).orElse(null);
			if (update == null || promise == null || update.getStatements().isEmpty()) {
				return false;
			}
			LocalDate updateDate = update.getEffectiveDate();
			if (promise.getOriginDate() != null && updateDate != null && promise.getOriginDate().isAfter(updateDate)) {
				return false;
			}
			if (!promise.getTranscript().getCompany().getId().equals(update.getDevelopment().getCompanyId())) {
				return false;
			}
			StatementReference reference = update.getStatements().iterator().next();
			CompanyDevelopment development = update.getDevelopment();
			List<DevelopmentCandidate> candidates = List.of(new DevelopmentCandidate(development.getId(),
					development.getDevelopmentType(), development.getStatus(), development.getDescription()));
			List<PromiseCandidate> promises = List.of(new PromiseCandidate(promise.getId(), promise.getStatement()));
			Decision decision;
			try {
				decision = classify(reference, candidates, promises);
			}
			catch (RuntimeException ex) {
				logger.error(
						"updateId={} promiseId={} runId={} stage=relationship-search task=development-update status=failed reason={}",
						updateId, promiseId, runId, ex.getMessage(), ex);
				return false;
			}
			if (decision.promiseId() == null || !promise.getId().toString().equals(decision.promiseId())) {
				logger.info(
						"updateId={} promiseId={} runId={} stage=relationship-search task=development-update status=skipped reason=not-accepted",
						updateId, promiseId, runId);
				return false;
			}
			linkPromise(development, update, decision);
			return true;
		});
		return Boolean.TRUE.equals(linked);
	}

	private DevelopmentUpdate saveUpdate(CompanyDevelopment development, StatementReference reference, Decision decision) {
		ReportingDate.Value reported = ReportingDate.of(reference);
		DevelopmentUpdate update = new DevelopmentUpdate(development, ReportingDate.instant(reported.date()),
				reference.getExactText());
		update.setReportedDate(reported.date(), reported.precision());
		update.setAttribution(decision.attribution());
		update.getStatements().add(reference);
		if (development.getLatestActivityDate() == null || reported.date().isAfter(development.getLatestActivityDate())) {
			development.setLatestActivityDate(reported.date());
			this.developmentRepository.saveAndFlush(development);
		}
		return this.updateRepository.saveAndFlush(update);
	}

	private void linkPromise(CompanyDevelopment development, DevelopmentUpdate update, Decision decision) {
		if (decision.promiseId() == null || update == null) {
			return;
		}
		Promise promise = this.promiseRepository.findById(UUID.fromString(decision.promiseId())).orElse(null);
		if (promise == null || !promise.getTranscript().getCompany().getId().equals(development.getCompanyId())) {
			return;
		}
		LocalDate updateDate = update.getEffectiveDate();
		if (promise.getOriginDate() != null && updateDate != null && promise.getOriginDate().isAfter(updateDate)) {
			return;
		}
		PromiseDevelopment link = this.promiseDevelopmentRepository.findByDevelopment_Id(development.getId())
			.stream()
			.filter((existing) -> existing.getPromise().getId().equals(promise.getId())
					&& existing.getRelationshipType().equals(decision.relationshipType()))
			.findFirst()
			.orElse(null);
		if (link == null) {
			link = new PromiseDevelopment(promise, development, decision.relationshipType(), null, null);
			link.setAttribution(decision.relationshipAttribution());
			link = this.promiseDevelopmentRepository.saveAndFlush(link);
		}
		if (this.supportRepository.existsByPromiseDevelopment_IdAndDevelopmentUpdate_Id(link.getId(), update.getId())) {
			return;
		}
		StatementReference statement = update.getStatements().isEmpty() ? null : update.getStatements().iterator().next();
		if (statement == null) {
			return;
		}
		PromiseDevelopmentSupport support = new PromiseDevelopmentSupport(link, update, statement, decision.reason(),
				decision.relationshipAttribution(), direction(decision.impactDirection()),
				impactAreas(decision.impactAreas()), updateDate);
		try {
			this.supportRepository.saveAndFlush(support);
		}
		catch (DataIntegrityViolationException ex) {
			logger.info(
					"promiseDevelopmentId={} updateId={} stage=development-reconciliation status=skipped reason=duplicate-support",
					link.getId(), update.getId());
		}
	}

	private void applyReportedImpact(CompanyDevelopment development, Decision decision) {
		if (!"REPORTED".equals(decision.attribution())) {
			return;
		}
		if (development.getImpactDirection() == null) {
			String direction = direction(decision.impactDirection());
			if (direction != null) {
				development.setImpactDirection(direction);
			}
		}
		if (development.getImpactAreas() == null) {
			String areas = impactAreas(decision.impactAreas());
			if (areas != null) {
				development.setImpactAreas(areas);
			}
		}
	}

	private List<DevelopmentCandidate> developments(UUID companyId, List<String> terms) {
		if (terms.isEmpty()) {
			return List.of();
		}
		StringBuilder sql = new StringBuilder("""
				SELECT id, development_type, status, description
				FROM company_developments
				WHERE company_id = ?::char(36)
				  AND (
				""");
		List<Object> args = new ArrayList<>();
		args.add(companyId.toString());
		for (int i = 0; i < terms.size(); i++) {
			if (i > 0) {
				sql.append(" OR ");
			}
			sql.append("description ILIKE ? ESCAPE '\\'");
			args.add(like(terms.get(i)));
		}
		sql.append(") ORDER BY updated_at DESC LIMIT 8");
		return this.jdbcTemplate.query(sql.toString(), (rs, row) -> new DevelopmentCandidate(
				UUID.fromString(rs.getString("id").trim()), rs.getString("development_type"), rs.getString("status"),
				rs.getString("description")), args.toArray());
	}

	private List<PromiseCandidate> promises(UUID companyId, List<String> terms, LocalDate notAfter) {
		if (terms.isEmpty()) {
			return List.of();
		}
		StringBuilder sql = new StringBuilder("""
				SELECT p.id, p.statement
				FROM promises p
				JOIN transcripts t ON t.id = p.transcript_id
				WHERE t.company_id = ?::char(36)
				  AND (
				""");
		List<Object> args = new ArrayList<>();
		args.add(companyId.toString());
		for (int i = 0; i < terms.size(); i++) {
			if (i > 0) {
				sql.append(" OR ");
			}
			sql.append("p.statement ILIKE ? ESCAPE '\\'");
			args.add(like(terms.get(i)));
		}
		sql.append(") AND (p.origin_date IS NULL OR p.origin_date <= ?) ORDER BY p.updated_at DESC LIMIT 8");
		args.add(java.sql.Date.valueOf(notAfter));
		return this.jdbcTemplate.query(sql.toString(),
				(rs, row) -> new PromiseCandidate(UUID.fromString(rs.getString("id").trim()), rs.getString("statement")),
				args.toArray());
	}

	private String payload(StatementReference reference, List<DevelopmentCandidate> candidates,
			List<PromiseCandidate> promises) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("statementReferenceId", reference.getId());
		body.put("exactQuote", reference.getExactText());
		body.put("speaker", reference.getSpeaker());
		body.put("speakerRole", reference.getSpeakerRole());
		body.put("fiscalYear", reference.getFiscalYear());
		body.put("fiscalQuarter", reference.getFiscalQuarter());
		body.put("categories", reference.getCategories());
		body.put("attribution", reference.getAttribution());
		body.put("candidates", candidates.stream().map((candidate) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("developmentId", candidate.id());
			item.put("developmentType", candidate.developmentType());
			item.put("status", candidate.status());
			item.put("description", candidate.description());
			return item;
		}).toList());
		body.put("promises", promises.stream().map((candidate) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("promiseId", candidate.id());
			item.put("statement", candidate.statement());
			return item;
		}).toList());
		try {
			return this.jsonMapper.writeValueAsString(body);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Classifier request could not be built.");
		}
	}

	private static UUID suppliedPromise(UUID promiseId, List<PromiseCandidate> promises) {
		if (promiseId == null) {
			return null;
		}
		return promises.stream().anyMatch((candidate) -> candidate.id().equals(promiseId)) ? promiseId : null;
	}

	private static String developmentType(String value) {
		String token = token(value).replace('/', '_').replace('-', '_').replace(' ', '_');
		return TYPES.contains(token) ? token : null;
	}

	private static String attribution(String value) {
		String token = token(value).replace('-', '_').replace(' ', '_');
		if ("EVIDENCE_SUPPORTED".equals(token)) {
			token = "EVIDENCE";
		}
		return ATTRIBUTIONS.contains(token) ? token : null;
	}

	private static String relationship(String value) {
		String token = token(value);
		return RELATIONSHIPS.contains(token) ? token : null;
	}

	private static String direction(String value) {
		String token = token(value);
		return switch (token) {
			case "POSITIVE", "NEGATIVE", "MIXED" -> token;
			default -> null;
		};
	}

	private static String impactAreas(List<String> raw) {
		if (raw == null || raw.isEmpty()) {
			return null;
		}
		List<String> kept = new ArrayList<>();
		for (String area : IMPACT_AREAS) {
			for (String supplied : raw) {
				if (area.equals(canonicalArea(supplied))) {
					kept.add(area);
					break;
				}
			}
		}
		return kept.isEmpty() ? null : String.join(", ", kept);
	}

	private static String canonicalArea(String value) {
		if (value == null || value.chars().anyMatch(Character::isDigit)) {
			return null;
		}
		String token = value.strip().toUpperCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "")
			.replace("/", "");
		return switch (token) {
			case "REVENUE" -> "REVENUE";
			case "MARGIN" -> "MARGIN";
			case "COST", "COSTS" -> "COSTS";
			case "ASSET", "ASSETS" -> "ASSETS";
			case "DEBT", "LIABILITY", "LIABILITIES", "LIABILITIESDEBT" -> "LIABILITIES";
			case "OPERATION", "OPERATIONS" -> "OPERATIONS";
			default -> null;
		};
	}

	private static String token(String value) {
		if (value == null || value.isBlank()) {
			return "";
		}
		return value.strip().toUpperCase(Locale.ROOT);
	}

	private static String like(String term) {
		return "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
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
			return new ClassPathResource("prompts/development-reconciliation.txt")
				.getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load the development reconciliation prompt", ex);
		}
	}

	private record DevelopmentCandidate(UUID id, String developmentType, String status, String description) {
	}

	private record PromiseCandidate(UUID id, String statement) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Decision(
			@NotBlank @Pattern(
					regexp = "NEW_DEVELOPMENT|UPDATE|RESOLUTION|UNRELATED|REVIEW_REQUIRED|UNCERTAIN",
					message = "unsupported") String outcome,
			String developmentId, @NotEmpty List<@NotBlank String> statementReferenceIds, String developmentType,
			String status, String impactDirection, List<String> impactAreas, String attribution, String promiseId,
			String relationshipType, String relationshipAttribution, String reason) {
	}

}
