package com.promiseledger.reconciliation;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "embeddings.enabled=true", "llm.provider=claude" })
@Transactional
class ReconciliationTests {

	@Autowired
	private ReconciliationService reconciliationService;

	@Autowired
	private CandidateRetriever candidateRetriever;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private PromiseEventRepository promiseEventRepository;

	@Autowired
	private ProgressObservationRepository progressObservationRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@Autowired
	private PromiseReconciliationRepository reconciliationRepository;

	@Autowired
	private JsonMapper jsonMapper;

	@MockitoBean
	private ClaudeClient claudeClient;

	@MockitoBean
	private EmbeddingClient embeddingClient;

	private final HashEmbeddingClient hashEmbeddingClient = new HashEmbeddingClient(768);

	private Transcript transcript;

	@BeforeEach
	void stubEmbeddings() {
		when(this.embeddingClient.isConfigured()).thenReturn(true);
		when(this.embeddingClient.dimensions()).thenReturn(768);
		when(this.embeddingClient.modelName()).thenReturn("test-hash");
		when(this.embeddingClient.embed(anyString()))
			.thenAnswer((invocation) -> this.hashEmbeddingClient.embed(invocation.getArgument(0)));
		this.transcript = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("KPITTECH").orElseThrow(), 2097, 1, "Earnings call"));
	}

	@Test
	void rejectsExtractionShapedJsonWithoutSavingADecision() {
		StatementReference reference = statement("We will open a design studio in 2028.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn("{\"promises\":[],\"statements\":[]}");
		Logger logger = (Logger) LoggerFactory.getLogger(ReconciliationService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			int failures = this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());
			String joined = appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (left, right) -> left + "\n" + right);
			assertThat(failures).isEqualTo(1);
			assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId())).isEmpty();
			assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isEmpty();
			assertThat(joined).contains("outcome: must not be blank");
			assertThat(joined).contains("statementReferenceIds: must not be empty");
			assertThat(joined).doesNotContain(reference.getExactText());
		}
		finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	void createsAPromiseWhenNothingMatches() {
		StatementReference reference = statement("We will open a design studio in 2028.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("NEW_PROMISE", null, reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		Promise created = this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId()).get(0);
		assertThat(created.getStatement()).isEqualTo(reference.getExactText());
		assertThat(this.promiseEventRepository.findByPromiseId(created.getId())).singleElement()
			.extracting("eventType")
			.isEqualTo("CREATED");
		assertThat(saved(reference).getOutcome()).isEqualTo("NEW_PROMISE");
	}

	@Test
	void reaffirmsTheSamePromise() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We will hire 500 engineers by March 2027.", "PROMISE_REAFFIRMED");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("SAME_PROMISE_OR_REAFFIRMATION", promise.getId(), reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
		assertThat(this.promiseEventRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting("eventType", "previousTerms", "newTerms")
			.containsExactly("REAFFIRMED", "Hire 500 engineers by March 2027", "Hire 500 engineers by March 2027");
	}

	@Test
	void revisesTheSameObjectiveWhenTheDateChanges() {
		Promise promise = promise("Hire 500 engineers by March 2027", LocalDate.of(2027, 3, 31));
		StatementReference reference = statement("We will hire 500 engineers by June 2027.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				decision("REVISED_PROMISE", promise.getId(), reference.getId(), "Hire 500 engineers by June 2027"));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by June 2027");
		assertThat(reloaded(promise).getDeadline()).isEqualTo(LocalDate.of(2027, 3, 31));
		assertThat(this.promiseEventRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting("eventType", "previousTerms", "newTerms")
			.containsExactly("REVISED", "Hire 500 engineers by March 2027", "Hire 500 engineers by June 2027");
	}

	@Test
	void recordsProgressWithoutChangingTheCommitment() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("Hiring of 500 engineers is halfway complete.", "PROMISE_PROGRESS");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn("""
				{"outcome":"PROGRESS_UPDATE","promiseId":"%s","statementReferenceIds":["%s"],"progressPercent":40,"reason":"Halfway."}
				""".formatted(promise.getId(), reference.getId()));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
		assertThat(this.progressObservationRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting("summary")
			.isEqualTo(reference.getExactText());
	}

	@Test
	void keepsAContradictionWithoutRewritingTerms() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We will not hire 500 engineers.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("CONTRADICTION", promise.getId(), reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
		assertThat(this.promiseEventRepository.findByPromiseId(promise.getId())).isEmpty();
		assertThat(saved(reference).getPromise().getId()).isEqualTo(promise.getId());
		assertThat(saved(reference).getOutcome()).isEqualTo("CONTRADICTION");
	}

	@Test
	void closesAPromiseWhenWithdrawalIsEvidenced() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We withdraw the plan to hire 500 engineers.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("WITHDRAWAL_OR_CLOSURE", promise.getId(), reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(reloaded(promise).getLifecycleStatus()).isEqualTo("WITHDRAWN");
		assertThat(this.promiseEventRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting("eventType", "previousTerms")
			.containsExactly("WITHDRAWN", "Hire 500 engineers by March 2027");
	}

	@Test
	void leavesAnUnrelatedQuoteAlone() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("The cafeteria opens at eight.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("UNRELATED", null, reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId())).hasSize(1);
		assertThat(saved(reference).getOutcome()).isEqualTo("UNRELATED");
		assertThat(saved(reference).getPromise()).isNull();
		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
	}

	@Test
	void doesNotChooseWhenCandidatesAreAmbiguous() {
		promise("Hire 500 engineers for the bank", null);
		promise("Hire 500 engineers for the plant", null);
		StatementReference reference = statement("We will hire 500 engineers.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("REVIEW_REQUIRED", null, reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.promiseEventRepository.findAll()).isEmpty();
		assertThat(saved(reference).getOutcome()).isEqualTo("REVIEW_REQUIRED");
		assertThat(saved(reference).getPromise()).isNull();
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId())).hasSize(2);
	}

	@Test
	void reconcilesADuplicateStatementOnce() {
		StatementReference reference = statement("We will open a design studio in 2028.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("NEW_PROMISE", null, reference.getId(), null));

		UUID runId = UUID.randomUUID();
		this.reconciliationService.reconcile(List.of(reference, reference), runId);
		this.reconciliationService.reconcile(List.of(reference), runId);

		verify(this.claudeClient, times(1)).complete(anyString(), anyString());
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId())).hasSize(1);
		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isPresent();
	}

	@Test
	void keepsTheStatementWhenEmbeddingsFailAndStillUsesStructuredSearch() {
		Promise promise = promise("Hire 500 engineers by March 2027", LocalDate.of(2027, 3, 31));
		StatementReference reference = statement("We will hire 500 engineers by June 2027.", "PROMISE_REVISED");
		when(this.embeddingClient.embed(anyString())).thenThrow(new EmbeddingException("down"));
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("SAME_PROMISE_OR_REAFFIRMATION", promise.getId(), reference.getId(), null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.statementReferenceRepository.findById(reference.getId())).isPresent();
		assertThat(saved(reference).getRetrievalMode()).isEqualTo("STRUCTURED");
		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
	}

	@Test
	void keepsTheStatementWhenTheClassifierFails() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We will hire 500 engineers by June 2027.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString())).thenThrow(new ClaudeException("Claude API returned HTTP 529."));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.statementReferenceRepository.findById(reference.getId())).isPresent();
		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isEmpty();
		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
	}

	@Test
	void rejectsAPromiseIdThatWasNotRetrieved() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We will hire 500 engineers by June 2027.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("REVISED_PROMISE", UUID.randomUUID(), reference.getId(), "Changed"));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isEmpty();
		assertThat(reloaded(promise).getStatement()).isEqualTo("Hire 500 engineers by March 2027");
	}

	@Test
	void ranksCandidatesWithoutTreatingSimilarityAsAProbability() {
		Promise promise = promise("Hire 500 engineers by March 2027", null);
		StatementReference reference = statement("We will hire 500 engineers by June 2027.", "PROMISE_REVISED");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				decision("REVISED_PROMISE", promise.getId(), reference.getId(), "Hire 500 engineers by June 2027"));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains("similarityRank");
		assertThat(payload.getValue()).doesNotContain("probability");
		assertThat(reference.getConfidence()).isNull();
	}

	@Test
	void doesNotRetrieveAPromiseFromAnotherCompany() {
		Transcript other = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("COFORGE").orElseThrow(), 2097, 1, "Other call"));
		Promise foreign = new Promise(other, "Hire 500 engineers by March 2027", PromiseImportance.HIGH);
		this.promiseRepository.saveAndFlush(foreign);

		Retrieval retrieval = this.candidateRetriever.retrieve(this.transcript.getCompany().getId(),
				"We will hire 500 engineers by June 2027.");

		assertThat(retrieval.candidates()).extracting(Candidate::promiseId).doesNotContain(foreign.getId());
	}

	@Test
	void evaluationFixtureRecallsTheMatchAheadOfTheDecoy() throws Exception {
		JsonNode pairs;
		try (InputStream input = getClass().getResourceAsStream("/reconciliation/candidate-pairs.json")) {
			pairs = this.jsonMapper.readTree(input);
		}
		int recalled = 0;
		int falseFirst = 0;
		for (JsonNode pair : pairs) {
			Promise match = promise(pair.get("match").asString(), null);
			Promise decoy = promise(pair.get("decoy").asString(), null);
			Retrieval retrieval = this.candidateRetriever.retrieve(this.transcript.getCompany().getId(),
					pair.get("quote").asString());
			int matchRank = rank(retrieval, match.getId());
			int decoyRank = rank(retrieval, decoy.getId());
			if (matchRank > 0) {
				recalled++;
			}
			if (decoyRank > 0 && (matchRank == 0 || decoyRank < matchRank)) {
				falseFirst++;
			}
			this.promiseRepository.deleteAll(List.of(match, decoy));
			this.promiseRepository.flush();
		}
		assertThat(recalled).isEqualTo(pairs.size());
		assertThat(falseFirst).isZero();
	}

	@Test
	void logsRetrievalAndOutcomeWithoutTheQuote() {
		StatementReference reference = statement("We will open a design studio in 2028.", "PROMISE_NEW");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("NEW_PROMISE", null, reference.getId(), null));
		Logger logger = (Logger) LoggerFactory.getLogger(ReconciliationService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			UUID runId = UUID.randomUUID();
			this.reconciliationService.reconcile(List.of(reference), runId);
			String joined = appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (left, right) -> left + "\n" + right);
			assertThat(joined).contains("statementReferenceId=" + reference.getId());
			assertThat(joined).contains("runId=" + runId);
			assertThat(joined).contains("retrievalMode=");
			assertThat(joined).contains("candidateCount=");
			assertThat(joined).contains("outcome=NEW_PROMISE");
			assertThat(joined).doesNotContain(reference.getExactText());
		}
		finally {
			logger.detachAppender(appender);
		}
	}

	private StatementReference statement(String quote, String category) {
		StatementReference reference = new StatementReference(this.transcript, quote, 2097, 1);
		reference.setAttribution("REPORTED");
		reference.getCategories().add(category);
		return this.statementReferenceRepository.saveAndFlush(reference);
	}

	private Promise promise(String statement, LocalDate deadline) {
		Promise promise = new Promise(this.transcript, statement, PromiseImportance.HIGH);
		promise.setDeadline(deadline);
		return this.promiseRepository.saveAndFlush(promise);
	}

	private Promise reloaded(Promise promise) {
		return this.promiseRepository.findById(promise.getId()).orElseThrow();
	}

	private PromiseReconciliation saved(StatementReference reference) {
		return this.reconciliationRepository.findByStatementReferenceId(reference.getId()).orElseThrow();
	}

	private static String decision(String outcome, UUID promiseId, UUID statementId, String newTerms) {
		return """
				{"outcome":"%s","promiseId":%s,"statementReferenceIds":["%s"],"newTerms":%s,"reason":"Checked."}
				""".formatted(outcome, promiseId == null ? "null" : "\"" + promiseId + "\"", statementId,
				newTerms == null ? "null" : "\"" + newTerms + "\"");
	}

	private static int rank(Retrieval retrieval, UUID promiseId) {
		return retrieval.candidates()
			.stream()
			.filter((candidate) -> candidate.promiseId().equals(promiseId))
			.map(Candidate::similarityRank)
			.findFirst()
			.orElse(0);
	}

}
