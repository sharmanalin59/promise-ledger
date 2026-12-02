package com.promiseledger.extraction;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.promiseledger.extraction.ExtractionOutput.ExtractedPromise;
import com.promiseledger.extraction.ExtractionOutput.ExtractedStatement;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.reconciliation.ReconciliationRunService;
import com.promiseledger.statement.ReportingDate;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ContentHash;
import com.promiseledger.transcript.ExtractionStatus;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PromiseExtractionService {

	private static final Logger logger = LoggerFactory.getLogger(PromiseExtractionService.class);

	private static final Pattern PAGE_MARKER = Pattern.compile("(?i)^page \\d+ of \\d+$");

	private final LlmClient llmClient;

	private final TranscriptRepository transcriptRepository;

	private final PromiseRepository promiseRepository;

	private final StatementReferenceRepository statementReferenceRepository;

	private final ReconciliationRunService reconciliationRunService;

	private final ExtractionRunRepository extractionRunRepository;

	private final TransactionTemplate transactionTemplate;

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final String systemPrompt;

	public PromiseExtractionService(LlmClient llmClient, TranscriptRepository transcriptRepository,
			PromiseRepository promiseRepository, StatementReferenceRepository statementReferenceRepository,
			ReconciliationRunService reconciliationRunService, ExtractionRunRepository extractionRunRepository,
			TransactionTemplate transactionTemplate, JsonMapper jsonMapper, Validator validator) {
		this.llmClient = llmClient;
		this.transcriptRepository = transcriptRepository;
		this.promiseRepository = promiseRepository;
		this.statementReferenceRepository = statementReferenceRepository;
		this.reconciliationRunService = reconciliationRunService;
		this.extractionRunRepository = extractionRunRepository;
		this.transactionTemplate = transactionTemplate;
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.systemPrompt = loadPrompt();
	}

	public ExtractionResult extract(UUID transcriptId) {
		Transcript transcript = this.transcriptRepository.findById(transcriptId).orElseThrow(() -> {
			logger.warn("transcriptId={} stage=lookup status=not-found", transcriptId);
			return problem(HttpStatus.NOT_FOUND, "Transcript " + transcriptId + " was not found.", null);
		});
		if (transcript.getExtractionStatus() == ExtractionStatus.PENDING) {
			logger.warn("transcriptId={} stage=lookup status=rejected reason=already-pending", transcriptId);
			throw problem(HttpStatus.CONFLICT,
					"Extraction is already in progress for transcript " + transcriptId + ".", null);
		}
		if (transcript.getExtractionStatus() == ExtractionStatus.EXTRACTED
				|| this.promiseRepository.existsByTranscriptId(transcriptId)) {
			logger.warn("transcriptId={} stage=lookup status=rejected reason=already-extracted", transcriptId);
			throw problem(HttpStatus.CONFLICT,
					"Promises have already been extracted for transcript " + transcriptId + ".", null);
		}
		if (!this.llmClient.isConfigured()) {
			logger.warn("transcriptId={} provider={} model={} stage=configuration status=unavailable", transcriptId,
					this.llmClient.providerName(), this.llmClient.modelName());
			recordRun(transcriptId, this.llmClient.providerName(), this.llmClient.modelName(), 0, null, null, null, 0,
					ExtractionRunStatus.FAILED, ClaudeFailureCategory.NOT_CONFIGURED);
			throw problem(HttpStatus.SERVICE_UNAVAILABLE,
					"Promise extraction is unavailable: " + this.llmClient.unconfiguredReason(), null);
		}

		recordPending(transcriptId);
		Run run = new Run(transcriptId, UUID.randomUUID(), this.llmClient.providerName(), this.llmClient.modelName(),
				System.nanoTime());
		logger.info(
				"transcriptId={} runId={} provider={} model={} stage=started status=running",
				run.transcriptId, run.runId, run.provider, run.model);
		try {
			String output;
			try {
				output = this.llmClient.completeExtraction(this.systemPrompt,
						"<transcript>\n" + transcript.getText() + "\n</transcript>");
			}
			catch (ClaudeTimeoutException ex) {
				logger.warn(
						"transcriptId={} runId={} provider={} model={} stage=provider-request status=timed-out durationMs={}",
						run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), ex);
				recordRun(run, ex);
				throw problem(HttpStatus.GATEWAY_TIMEOUT, ex.getMessage() + " No promises were saved.", ex);
			}
			catch (ClaudeException ex) {
				logger.error(
						"transcriptId={} runId={} provider={} model={} stage=provider-request status=failed durationMs={} attempts={} category={}",
						run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), ex.attempts(),
						ex.category(), ex);
				recordRun(run, ex);
				throw problem(statusFor(ex), ex.getMessage() + " No promises were saved.", ex);
			}
			logger.info(
					"transcriptId={} runId={} provider={} model={} stage=provider-response status=received durationMs={} responseChars={}",
					run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(),
					output == null ? 0 : output.length());

			ClaudeCompletion completion = lastClaudeCompletion();
			ExtractionOutput parsed;
			try {
				parsed = parseAndValidate(run, output, transcript.getText());
			}
			catch (ErrorResponseException ex) {
				recordRun(run, ExtractionRunStatus.FAILED, ClaudeFailureCategory.INVALID_OUTPUT, completion);
				throw ex;
			}
			List<ExtractedPromise> extracted = parsed.promises();
			List<ExtractedStatement> statements = parsed.statements();
			ExtractionResult saved;
			try {
				saved = this.transactionTemplate.execute((status) -> {
					if (this.promiseRepository.existsByTranscriptId(transcriptId)) {
						logger.warn(
								"transcriptId={} runId={} provider={} model={} stage=persistence status=rejected reason=already-extracted durationMs={}",
								run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs());
						throw problem(HttpStatus.CONFLICT,
								"Promises have already been extracted for transcript " + transcriptId + ".", null);
					}
					List<Promise> stored = this.promiseRepository
						.saveAllAndFlush(extracted.stream().map((item) -> toPromise(transcript, item)).toList());
					List<StatementReference> storedStatements = saveStatements(transcript, statements, run);
					Transcript current = this.transcriptRepository.findById(transcriptId).orElseThrow();
					current.setExtractionStatus(ExtractionStatus.EXTRACTED);
					current.setExtractionError(null);
					this.transcriptRepository.saveAndFlush(current);
					return new ExtractionResult(stored, storedStatements);
				});
			}
			catch (DataAccessException ex) {
				logger.error(
						"transcriptId={} runId={} provider={} model={} stage=persistence status=failed durationMs={}",
						run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), ex);
				recordRun(run, ExtractionRunStatus.FAILED, ClaudeFailureCategory.PERSISTENCE, completion);
				throw problem(HttpStatus.INTERNAL_SERVER_ERROR,
						"Extracted promises could not be saved. No promises were saved.", ex);
			}
			ExtractionResult storedResult = saved == null ? new ExtractionResult(List.of(), List.of()) : saved;
			ExtractionResponse.ExtractionUsage usage = recordRun(run, ExtractionRunStatus.SUCCESS, null, completion);
			ExtractionResult result = new ExtractionResult(storedResult.promises(), storedResult.statements(), usage);
			logger.info(
					"transcriptId={} runId={} provider={} model={} stage=completed status=completed durationMs={} candidateCount={} acceptedCount={} savedCount={} statementCandidateCount={} statementSavedCount={} rejectedCount=0",
					run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), extracted.size(),
					extracted.size(), result.promises().size(), statements.size(), result.statements().size());
			this.reconciliationRunService.executeAfterExtraction(run.transcriptId, run.runId(), result.statements());
			return result;
		}
		catch (ErrorResponseException ex) {
			if (ex.getStatusCode().value() != HttpStatus.CONFLICT.value()) {
				recordFailure(transcriptId, ex.getBody() == null ? null : ex.getBody().getDetail());
			}
			throw ex;
		}
		catch (RuntimeException ex) {
			recordFailure(transcriptId, "Promise extraction failed.");
			throw ex;
		}
	}

	@Transactional(readOnly = true)
	public List<ExtractionRunResponse> extractions(UUID transcriptId) {
		if (!this.transcriptRepository.existsById(transcriptId)) {
			throw problem(HttpStatus.NOT_FOUND, "Transcript " + transcriptId + " was not found.", null);
		}
		return this.extractionRunRepository.findByTranscriptIdOrderByCreatedAtDesc(transcriptId)
			.stream()
			.map(ExtractionRunResponse::from)
			.toList();
	}

	private ClaudeCompletion lastClaudeCompletion() {
		if (this.llmClient instanceof SelectingLlmClient selector) {
			return selector.lastClaudeCompletion();
		}
		if (this.llmClient instanceof ClaudeClient claude) {
			return claude.lastCompletion();
		}
		return null;
	}

	private ExtractionResponse.ExtractionUsage recordRun(Run run, ClaudeException ex) {
		return recordRun(run.transcriptId, ClaudeCompletion.PROVIDER, run.model, ex.attempts(), ex.inputTokens(),
				ex.outputTokens(), ex.estimatedCostUsd(), run.elapsedMs(), ExtractionRunStatus.FAILED, ex.category());
	}

	private ExtractionResponse.ExtractionUsage recordRun(Run run, ExtractionRunStatus status,
			ClaudeFailureCategory category, ClaudeCompletion completion) {
		int attempts = (completion == null) ? 1 : completion.attempts();
		Integer inputTokens = (completion == null) ? null : completion.inputTokens();
		Integer outputTokens = (completion == null) ? null : completion.outputTokens();
		BigDecimal cost = (completion == null) ? null : completion.estimatedCostUsd();
		String provider = (completion == null) ? run.provider : completion.provider();
		String model = (completion == null) ? run.model : completion.model();
		return recordRun(run.transcriptId, provider, model, attempts, inputTokens, outputTokens, cost, run.elapsedMs(),
				status, category);
	}

	private ExtractionResponse.ExtractionUsage recordRun(UUID transcriptId, String provider, String model, int attempts,
			Integer inputTokens, Integer outputTokens, BigDecimal estimatedCostUsd, long latencyMillis,
			ExtractionRunStatus status, ClaudeFailureCategory category) {
		try {
			this.transactionTemplate.executeWithoutResult((tx) -> this.extractionRunRepository
				.saveAndFlush(new ExtractionRun(this.transcriptRepository.getReferenceById(transcriptId), provider,
						model, attempts, inputTokens, outputTokens, estimatedCostUsd, latencyMillis, category,
						status)));
		}
		catch (DataAccessException ex) {
			logger.error("Could not record extraction usage for transcript {}", transcriptId, ex);
		}
		return new ExtractionResponse.ExtractionUsage(provider, model, attempts, inputTokens, outputTokens,
				estimatedCostUsd, latencyMillis);
	}

	private static HttpStatus statusFor(ClaudeException ex) {
		return switch (ex.category()) {
			case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
			case CIRCUIT_OPEN, BUSY, NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
			case INPUT_TOO_LARGE -> HttpStatus.BAD_REQUEST;
			default -> HttpStatus.BAD_GATEWAY;
		};
	}

	private void recordPending(UUID transcriptId) {
		this.transactionTemplate.executeWithoutResult((status) -> {
			Transcript current = this.transcriptRepository.findById(transcriptId).orElseThrow();
			current.setExtractionStatus(ExtractionStatus.PENDING);
			current.setExtractionError(null);
			this.transcriptRepository.saveAndFlush(current);
		});
	}

	private void recordFailure(UUID transcriptId, String message) {
		try {
			this.transactionTemplate.executeWithoutResult((status) -> {
				Transcript current = this.transcriptRepository.findById(transcriptId).orElse(null);
				if (current == null || current.getExtractionStatus() == ExtractionStatus.EXTRACTED) {
					return;
				}
				current.setExtractionStatus(ExtractionStatus.FAILED);
				current.setExtractionError(trimError(message));
				this.transcriptRepository.saveAndFlush(current);
			});
		}
		catch (RuntimeException ex) {
			logger.error("transcriptId={} stage=persistence status=failed reason=status-not-recorded", transcriptId,
					ex);
		}
	}

	private static String trimError(String message) {
		if (message == null || message.isBlank()) {
			return "Promise extraction failed.";
		}
		String trimmed = message.strip();
		return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
	}

	private ExtractionOutput parseAndValidate(Run run, String output, String transcriptText) {
		String json = stripMarkdownFence(output);
		if (json.isEmpty()) {
			throw invalidOutput(run, "Claude returned an empty response.", 0, List.of());
		}
		ExtractionOutput parsed;
		try {
			parsed = this.jsonMapper.readValue(json, ExtractionOutput.class);
		}
		catch (JacksonException ex) {
			throw invalidOutput(run, "Claude returned malformed JSON.", 0, List.of());
		}
		if (parsed == null) {
			throw invalidOutput(run, "Claude returned malformed JSON.", 0, List.of());
		}

		List<String> errors = new ArrayList<>(this.validator.validate(parsed)
			.stream()
			.sorted(Comparator.comparing((ConstraintViolation<ExtractionOutput> violation) -> violation
				.getPropertyPath()
				.toString()))
			.map(PromiseExtractionService::renderViolation)
			.toList());
		if (errors.isEmpty()) {
			for (int i = 0; i < parsed.promises().size(); i++) {
				if (!quoteFound(transcriptText, parsed.promises().get(i).sourceQuote())) {
					errors.add("promises[" + i + "].sourceQuote: was not found in the transcript");
				}
			}
			for (int i = 0; i < parsed.statements().size(); i++) {
				ExtractedStatement statement = parsed.statements().get(i);
				if (!quoteFound(transcriptText, statement.exactQuote())) {
					errors.add("statements[" + i + "].exactQuote: was not found in the transcript");
				}
				if ("INFERRED".equals(statement.attribution()) && blankToNull(statement.interpretation()) == null) {
					errors.add("statements[" + i + "].interpretation: is required when attribution is INFERRED");
				}
			}
		}
		int candidateCount = parsed.promises() == null ? 0 : parsed.promises().size();
		if (!errors.isEmpty()) {
			throw invalidOutput(run, "Claude returned promises that failed validation.", candidateCount, errors);
		}
		int statementCount = parsed.statements().size();
		logger.info(
				"transcriptId={} runId={} provider={} model={} stage=validation status=accepted durationMs={} candidateCount={} acceptedCount={} statementCandidateCount={} rejectedCount=0",
				run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), candidateCount, candidateCount,
				statementCount);
		return parsed;
	}

	private List<StatementReference> saveStatements(Transcript transcript, List<ExtractedStatement> statements, Run run) {
		Map<String, StatementReference> batch = new LinkedHashMap<>();
		for (ExtractedStatement item : statements) {
			String quote = item.exactQuote().strip();
			String location = blankToNull(item.sourceLocation());
			String locationKey = location == null ? "" : location;
			String hash = ContentHash.sha256(quote);
			String key = hash + "\n" + locationKey;
			StatementReference reference = batch.get(key);
			if (reference == null) {
				reference = this.statementReferenceRepository.findByIdentity(transcript.getId(), hash, locationKey)
					.orElse(null);
			}
			if (reference == null) {
				reference = new StatementReference(transcript, quote, transcript.getFiscalYear(),
						transcript.getFiscalQuarter());
				reference.setSpeaker(blankToNull(item.speaker()));
				reference.setSpeakerRole(blankToNull(item.speakerRole()));
				reference.setSourceLocation(location);
				reference.setAttribution(item.attribution());
				reference.setInterpretation(blankToNull(item.interpretation()));
				reference.setConfidence(item.confidence());
				reference.setExtractionRunId(run.runId());
				reference.setExtractionMetadata("provider=" + run.provider() + ";model=" + run.model());
			}
			else if (reference.getExtractionRunId() == null) {
				reference.setExtractionRunId(run.runId());
			}
			reference.getCategories().addAll(item.categories());
			batch.put(key, reference);
		}
		List<StatementReference> stored = new ArrayList<>(
				this.statementReferenceRepository.saveAllAndFlush(batch.values()));
		stored.forEach((reference) -> reference.getCategories().size());
		return stored;
	}

	private static Promise toPromise(Transcript transcript, ExtractedPromise item) {
		Promise promise = new Promise(transcript, item.statement().strip(),
				PromiseImportance.valueOf(item.importance()));
		promise.setSourceQuote(item.sourceQuote().strip());
		promise.setCategory(blankToNull(item.category()));
		promise.setTimeframe(blankToNull(item.timeframe()));
		ReportingDate.Value reported = ReportingDate.quarter(transcript.getFiscalYear(), transcript.getFiscalQuarter());
		promise.setOriginDate(reported.date());
		promise.setOriginDatePrecision(reported.precision());
		return promise;
	}

	private ErrorResponseException invalidOutput(Run run, String detail, int candidateCount, List<String> errors) {
		logger.warn(
				"transcriptId={} runId={} provider={} model={} stage=validation status=rejected durationMs={} candidateCount={} rejectedCount={} reason={}",
				run.transcriptId, run.runId, run.provider, run.model, run.elapsedMs(), candidateCount, errors.size(),
				detail);
		logger.warn("transcriptId={} runId={} stage=validation validationErrors={}", run.transcriptId, run.runId,
				errors);
		ErrorResponseException ex = problem(HttpStatus.BAD_GATEWAY, detail + " No promises were saved.", null);
		if (!errors.isEmpty()) {
			ex.getBody().setProperty("errors", errors);
		}
		return ex;
	}

	private static ErrorResponseException problem(HttpStatus status, String detail, Throwable cause) {
		return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), cause);
	}

	private static String stripMarkdownFence(String output) {
		String text = (output != null) ? output.strip() : "";
		if (text.startsWith("```")) {
			int firstLineEnd = text.indexOf('\n');
			text = (firstLineEnd >= 0) ? text.substring(firstLineEnd + 1) : "";
			if (text.endsWith("```")) {
				text = text.substring(0, text.length() - 3);
			}
		}
		return text.strip();
	}

	static boolean quoteFound(String transcript, String quote) {
		String normalizedQuote = normalize(quote);
		if (normalizedQuote.isEmpty()) {
			return false;
		}
		if (normalize(transcript).contains(normalizedQuote)) {
			return true;
		}
		return normalize(withoutRunningHeaders(transcript)).contains(normalizedQuote);
	}

	/**
	 * Drops a PDF running header that PDFBox inserts between the words of a sentence.
	 * A header counts only when the same short lines sit immediately before "Page N of M"
	 * at least three times. Spoken lines are kept, including a line that merely mentions
	 * the company name.
	 */
	static String withoutRunningHeaders(String text) {
		String[] lines = text.split("\\R", -1);
		List<Integer> markers = new ArrayList<>();
		for (int i = 0; i < lines.length; i++) {
			if (PAGE_MARKER.matcher(lines[i].strip()).matches()) {
				markers.add(i);
			}
		}
		Map<String, Integer> bannerCounts = new HashMap<>();
		for (int marker : markers) {
			int seen = 0;
			for (int j = marker - 1; j >= 0 && seen < 2; j--) {
				String trimmed = lines[j].strip();
				if (trimmed.isEmpty()) {
					continue;
				}
				bannerCounts.merge(trimmed, 1, Integer::sum);
				seen++;
			}
		}
		StringBuilder kept = new StringBuilder();
		for (String line : lines) {
			String trimmed = line.strip();
			int count = bannerCounts.getOrDefault(trimmed, 0);
			if (PAGE_MARKER.matcher(trimmed).matches() || count >= 3) {
				continue;
			}
			kept.append(line).append('\n');
		}
		return kept.toString();
	}

	private static String renderViolation(ConstraintViolation<ExtractionOutput> violation) {
		String rendered = violation.getPropertyPath() + ": " + violation.getMessage();
		if (violation.getInvalidValue() instanceof String value && value.length() <= 64
				&& violation.getPropertyPath().toString().contains("categories")) {
			rendered = rendered + " (was '" + value + "')";
		}
		return rendered;
	}

	static String normalize(String text) {
		return text.replace('\u2018', '\'')
			.replace('\u2019', '\'')
			.replace('\u201C', '"')
			.replace('\u201D', '"')
			.replace('\u2013', '-')
			.replace('\u2014', '-')
			.replaceAll("\\s+", " ")
			.strip()
			.toLowerCase(Locale.ROOT);
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

	private record Run(UUID transcriptId, UUID runId, String provider, String model, long startedNanos) {

		long elapsedMs() {
			return (System.nanoTime() - this.startedNanos) / 1_000_000L;
		}

	}

	private static String loadPrompt() {
		try {
			return new ClassPathResource("prompts/promise-extraction.txt").getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load the promise extraction prompt", ex);
		}
	}

}
