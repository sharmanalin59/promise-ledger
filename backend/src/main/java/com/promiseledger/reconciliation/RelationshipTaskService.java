package com.promiseledger.reconciliation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.development.DevelopmentReconciliationService;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.extraction.LlmClient;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseRelationship;
import com.promiseledger.promise.PromiseRelationshipRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.statement.StatementReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class RelationshipTaskService {

	private static final Logger logger = LoggerFactory.getLogger(RelationshipTaskService.class);

	private static final Set<String> TYPES = Set.of("DEPENDS_ON", "ENABLES", "BLOCKS", "CONTRIBUTES_TO",
			"PREREQUISITE_FOR");

	private final PromiseRepository promiseRepository;

	private final PromiseReconciliationRepository reconciliationRepository;

	private final PromiseRelationshipRepository relationshipRepository;

	private final DevelopmentUpdateRepository updateRepository;

	private final DevelopmentReconciliationService developmentReconciliationService;

	private final LlmClient llmClient;

	private final JsonMapper jsonMapper;

	private final String systemPrompt;

	public RelationshipTaskService(PromiseRepository promiseRepository,
			PromiseReconciliationRepository reconciliationRepository,
			PromiseRelationshipRepository relationshipRepository, DevelopmentUpdateRepository updateRepository,
			DevelopmentReconciliationService developmentReconciliationService, LlmClient llmClient,
			JsonMapper jsonMapper) {
		this.promiseRepository = promiseRepository;
		this.reconciliationRepository = reconciliationRepository;
		this.relationshipRepository = relationshipRepository;
		this.updateRepository = updateRepository;
		this.developmentReconciliationService = developmentReconciliationService;
		this.llmClient = llmClient;
		this.jsonMapper = jsonMapper;
		this.systemPrompt = loadPrompt();
	}

	@Transactional
	public int relatePromise(UUID promiseId, UUID runId) {
		Promise promise = this.promiseRepository.findById(promiseId).orElse(null);
		if (promise == null) {
			return 0;
		}
		PromiseReconciliation source = this.reconciliationRepository.findByRunId(runId)
			.stream()
			.filter((row) -> "NEW_PROMISE".equals(row.getOutcome()) && row.getPromise() != null
					&& promiseId.equals(row.getPromise().getId()))
			.findFirst()
			.orElse(null);
		if (source == null) {
			return 0;
		}
		UUID companyId = promise.getTranscript().getCompany().getId();
		List<Promise> others = this.promiseRepository.findByTranscriptCompanyId(companyId)
			.stream()
			.filter((candidate) -> !candidate.getId().equals(promiseId))
			.limit(20)
			.toList();
		if (others.isEmpty()) {
			logger.info(
					"promiseId={} reconciliationRunId={} stage=relationship-search task=promise-relationship status=skipped reason=no-other-promises",
					promiseId, runId);
			return 0;
		}
		String output;
		try {
			output = this.llmClient.complete(this.systemPrompt, payload(source.getStatementReference(), promise, others));
		}
		catch (RuntimeException ex) {
			throw new IllegalStateException("Promise relationship request failed.", ex);
		}
		int stored = store(promise, source.getStatementReference(), output, runId);
		logger.info(
				"promiseId={} reconciliationRunId={} stage=relationship-search task=promise-relationship candidateCount={} stored={} status=applied",
				promiseId, runId, others.size(), stored);
		return stored;
	}

	@Transactional
	public int linkLaterUpdates(UUID promiseId, UUID runId) {
		Promise promise = this.promiseRepository.findById(promiseId).orElse(null);
		if (promise == null || promise.getOriginDate() == null) {
			return 0;
		}
		UUID companyId = promise.getTranscript().getCompany().getId();
		List<DevelopmentUpdate> updates = this.updateRepository.findLaterThan(companyId, promise.getOriginDate());
		int linked = 0;
		for (DevelopmentUpdate update : updates) {
			if (this.developmentReconciliationService.linkPersistedUpdate(update.getId(), promiseId, runId)) {
				linked++;
			}
		}
		logger.info(
				"promiseId={} reconciliationRunId={} stage=relationship-search task=development-update candidateCount={} stored={} status=applied",
				promiseId, runId, updates.size(), linked);
		return linked;
	}

	private int store(Promise source, StatementReference evidence, String output, UUID runId) {
		JsonNode root;
		try {
			root = this.jsonMapper.readTree(stripFence(output));
		}
		catch (RuntimeException ex) {
			throw new IllegalStateException("Promise relationship output was rejected.", ex);
		}
		if (root == null || root.isNull()) {
			return 0;
		}
		JsonNode relationships = root.get("relationships");
		if (relationships != null && relationships.isArray()) {
			int stored = 0;
			for (JsonNode item : relationships) {
				if (storeOne(source, evidence, item, runId)) {
					stored++;
				}
			}
			return stored;
		}
		return storeOne(source, evidence, root, runId) ? 1 : 0;
	}

	private boolean storeOne(Promise source, StatementReference evidence, JsonNode item, UUID runId) {
		String type = text(item, "relationshipType");
		String attribution = text(item, "attribution");
		String reviewStatus = text(item, "reviewStatus");
		String explanation = text(item, "explanation");
		UUID fromId = parseId(text(item, "fromPromiseId"));
		UUID toId = parseId(text(item, "toPromiseId"));
		if (!TYPES.contains(type) || fromId == null || toId == null || fromId.equals(toId)) {
			return false;
		}
		if (!"REPORTED".equals(attribution) && !"INFERRED".equals(attribution)) {
			return false;
		}
		if (!"ACCEPTED".equals(reviewStatus) && !"REVIEW_REQUIRED".equals(reviewStatus)) {
			return false;
		}
		if ("ACCEPTED".equals(reviewStatus) && (explanation == null || explanation.isBlank())) {
			return false;
		}
		boolean citesEvidence = false;
		JsonNode statementIds = item.get("statementReferenceIds");
		if (statementIds != null && statementIds.isArray()) {
			for (JsonNode statementId : statementIds) {
				if (evidence.getId().toString().equals(statementId.asString())) {
					citesEvidence = true;
				}
				else if (statementId != null && !statementId.isNull()) {
					return false;
				}
			}
		}
		if (!citesEvidence) {
			return false;
		}
		if (!fromId.equals(source.getId()) && !toId.equals(source.getId())) {
			return false;
		}
		Promise from = this.promiseRepository.findById(fromId).orElse(null);
		Promise to = this.promiseRepository.findById(toId).orElse(null);
		if (from == null || to == null) {
			return false;
		}
		UUID companyId = source.getTranscript().getCompany().getId();
		if (!companyId.equals(from.getTranscript().getCompany().getId())
				|| !companyId.equals(to.getTranscript().getCompany().getId())) {
			return false;
		}
		if (this.relationshipRepository.existsByFromPromise_IdAndToPromise_IdAndRelationshipType(fromId, toId, type)) {
			logger.info(
					"fromPromiseId={} toPromiseId={} reconciliationRunId={} stage=relationship-search task=promise-relationship status=skipped reason=already-stored",
					fromId, toId, runId);
			return false;
		}
		PromiseRelationship relationship = new PromiseRelationship(from, to, type, explanation, attribution, reviewStatus,
				runId);
		relationship.getStatements().add(evidence);
		return saveOnce(relationship, fromId, toId, runId);
	}

	private boolean saveOnce(PromiseRelationship relationship, UUID fromId, UUID toId, UUID runId) {
		try {
			this.relationshipRepository.saveAndFlush(relationship);
			return true;
		}
		catch (DataIntegrityViolationException ex) {
			logger.info(
					"fromPromiseId={} toPromiseId={} reconciliationRunId={} stage=relationship-search task=promise-relationship status=skipped reason=duplicate",
					fromId, toId, runId);
			return false;
		}
	}

	private String payload(StatementReference evidence, Promise promise, List<Promise> others) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("statementReferenceId", evidence.getId());
		body.put("exactQuote", evidence.getExactText());
		body.put("sourcePromiseId", promise.getId());
		body.put("sourceStatement", promise.getStatement());
		body.put("sourceOriginDate", promise.getOriginDate() == null ? null : promise.getOriginDate().toString());
		body.put("candidates", others.stream().map((candidate) -> {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("promiseId", candidate.getId());
			item.put("statement", candidate.getStatement());
			item.put("originDate", candidate.getOriginDate() == null ? null : candidate.getOriginDate().toString());
			return item;
		}).toList());
		try {
			return this.jsonMapper.writeValueAsString(body);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Promise relationship request could not be built.", ex);
		}
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node == null ? null : node.get(field);
		if (value == null || value.isNull()) {
			return null;
		}
		String text = value.asString();
		return text == null || text.isBlank() ? null : text.strip();
	}

	private static UUID parseId(String value) {
		if (value == null || value.isBlank()) {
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
			return new ClassPathResource("prompts/promise-relationship.txt").getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
