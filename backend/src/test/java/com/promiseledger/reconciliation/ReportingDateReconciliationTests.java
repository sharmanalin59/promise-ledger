package com.promiseledger.reconciliation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.development.DevelopmentReconciliationRepository;
import com.promiseledger.development.DevelopmentReconciliationService;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRelationshipRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "llm.provider=claude")
@Transactional
class ReportingDateReconciliationTests {

	private static final int YEAR = 2093;

	private static final Pattern FIELD = Pattern.compile("\"%s\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

	@Autowired
	private ReconciliationService reconciliationService;

	@Autowired
	private DevelopmentReconciliationService developmentReconciliationService;

	@Autowired
	private RelationshipSearchService relationshipSearchService;

	@Autowired
	private ReconciliationRunRepository reconciliationRunRepository;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private PromiseEventRepository promiseEventRepository;

	@Autowired
	private ProgressObservationRepository progressObservationRepository;

	@Autowired
	private DevelopmentReconciliationRepository developmentReconciliationRepository;

	@Autowired
	private DevelopmentUpdateRepository developmentUpdateRepository;

	@Autowired
	private PromiseRelationshipRepository relationshipRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private ClaudeClient claudeClient;

	private Transcript transcript;

	private final AtomicReference<String> lastRequest = new AtomicReference<>();

	@BeforeEach
	void stubModel() {
		when(this.claudeClient.isConfigured()).thenReturn(true);
		when(this.claudeClient.modelName()).thenReturn("stub");
		when(this.claudeClient.providerName()).thenReturn("claude");
		when(this.claudeClient.complete(anyString(), anyString())).thenAnswer((invocation) -> {
			this.lastRequest.set(invocation.getArgument(1));
			return answer(invocation.getArgument(0), invocation.getArgument(1));
		});
		this.transcript = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("NEWGEN").orElseThrow(), YEAR, 1, "Earnings call"));
	}

	@Test
	void promiseCreationUsesTheStatementDate() {
		StatementReference reference = statement("We will open a design studio in 2028.", "PROMISE_NEW");

		this.reconciliationService.reconcile(java.util.List.of(reference), UUID.randomUUID());

		Promise created = this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId()).get(0);
		assertThat(created.getOriginDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
		assertThat(created.getOriginDatePrecision()).isEqualTo("QUARTER");
		assertThat(this.promiseEventRepository.findByPromiseId(created.getId())).singleElement()
			.satisfies((event) -> {
				assertThat(event.getEffectiveDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
				assertThat(event.getDatePrecision()).isEqualTo("QUARTER");
				assertThat(event.getOccurredAt()).isEqualTo(Instant.parse(YEAR + "-01-01T00:00:00Z"));
			});
		assertThat(reloaded(reference).getEffectiveDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
		assertThat(reloaded(reference).getDatePrecision()).isEqualTo("QUARTER");
	}

	@Test
	void progressIsStoredWhenNoEligiblePromiseExists() {
		Promise future = promise("Open the studio plan next year.", LocalDate.of(YEAR, 10, 1));
		Promise current = promise("Open the studio plan this quarter.", LocalDate.of(YEAR, 1, 1));
		StatementReference reference = statement("The studio plan is unfinished.", "PROMISE_PROGRESS");

		this.reconciliationService.reconcile(java.util.List.of(reference), UUID.randomUUID());

		assertThat(this.lastRequest.get()).contains(current.getId().toString()).doesNotContain(future.getId().toString());
		assertThat(this.progressObservationRepository.findByStatementId(reference.getId())).singleElement()
			.satisfies((progress) -> {
				assertThat(progress.getPromise()).isNull();
				assertThat(progress.getEffectiveDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
				assertThat(progress.getDatePrecision()).isEqualTo("QUARTER");
				assertThat(progress.getObservedAt()).isEqualTo(Instant.parse(YEAR + "-01-01T00:00:00Z"));
			});
	}

	@Test
	void aDevelopmentKeepsItsOwnDatedUpdateAndDoesNotCreateProgress() {
		Promise future = promise("Open the studio plan next year.", LocalDate.of(YEAR, 10, 1));
		StatementReference reference = statement("The studio plan opened a delivery center.", "DEVELOPMENT");

		this.developmentReconciliationService.reconcile(java.util.List.of(reference), UUID.randomUUID());

		assertThat(this.lastRequest.get()).doesNotContain(future.getId().toString());
		var reconciliation = this.developmentReconciliationRepository.findByStatementReferenceId(reference.getId())
			.orElseThrow();
		assertThat(reconciliation.getDevelopment().getFirstReportedDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
		assertThat(reconciliation.getDevelopment().getFirstReportedPrecision()).isEqualTo("QUARTER");
		assertThat(this.developmentUpdateRepository.findByDevelopmentIdOrderByReportedAtAsc(
				reconciliation.getDevelopment().getId())).singleElement()
			.satisfies((update) -> {
				assertThat(update.getEffectiveDate()).isEqualTo(LocalDate.of(YEAR, 1, 1));
				assertThat(update.getDatePrecision()).isEqualTo("QUARTER");
				assertThat(update.getReportedAt()).isEqualTo(Instant.parse(YEAR + "-01-01T00:00:00Z"));
			});
		assertThat(this.progressObservationRepository.findByStatementId(reference.getId())).isEmpty();
	}

	@Test
	void promiseRelationshipsAreEvidenceBackedAndNotDuplicated() {
		UUID runId = UUID.randomUUID();
		this.reconciliationRunRepository.saveAndFlush(new ReconciliationRun(runId, this.transcript.getCompany().getId(),
				this.transcript.getId(), null, YEAR, 1, "TRANSCRIPT_EXTRACTED"));
		StatementReference first = statement("We will open a design studio in 2028.", "PROMISE_NEW");
		StatementReference second = statement("We will hire 500 engineers by March 2027.", "PROMISE_NEW");
		this.reconciliationService.reconcile(java.util.List.of(first, second), runId);

		RelationshipSearchService.SearchResult firstSearch = this.relationshipSearchService.search(runId,
				this.transcript.getCompany().getId());
		RelationshipSearchService.SearchResult secondSearch = this.relationshipSearchService.search(runId,
				this.transcript.getCompany().getId());

		assertThat(firstSearch.failures()).isZero();
		assertThat(secondSearch.failures()).isZero();
		assertThat(this.relationshipRepository.count()).isEqualTo(2);
		assertThat(this.jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM pg_constraint WHERE conname = 'uk_promise_relationships'", Integer.class))
			.isEqualTo(1);
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(this.transcript.getId())).hasSize(2);
	}

	private StatementReference statement(String quote, String category) {
		StatementReference reference = new StatementReference(this.transcript, quote, YEAR, 1);
		reference.setAttribution("REPORTED");
		reference.getCategories().add(category);
		return this.statementReferenceRepository.saveAndFlush(reference);
	}

	private StatementReference reloaded(StatementReference reference) {
		return this.statementReferenceRepository.findById(reference.getId()).orElseThrow();
	}

	private Promise promise(String text, LocalDate origin) {
		Promise promise = new Promise(this.transcript, text, PromiseImportance.HIGH);
		promise.setOriginDate(origin);
		promise.setOriginDatePrecision("QUARTER");
		return this.promiseRepository.saveAndFlush(promise);
	}

	private static String answer(String system, String user) {
		if (system.startsWith("You relate two promises")) {
			String sourceId = field(user, "sourcePromiseId");
			String statementId = field(user, "statementReferenceId");
			String otherId = field(user, "promiseId");
			if (sourceId == null || otherId == null || statementId == null) {
				return "{\"relationships\":[]}";
			}
			return """
					{"relationships":[{"relationshipType":"DEPENDS_ON","fromPromiseId":"%s","toPromiseId":"%s","explanation":"The stored statement supports the dependency.","attribution":"REPORTED","reviewStatus":"ACCEPTED","statementReferenceIds":["%s"]}]}
					""".formatted(sourceId, otherId, statementId);
		}
		String statementId = field(user, "statementReferenceId");
		if (system.startsWith("You reconcile one statement with company developments")) {
			return """
					{"outcome":"NEW_DEVELOPMENT","developmentId":null,"statementReferenceIds":["%s"],"developmentType":"OPERATIONAL","status":"ONGOING","impactDirection":null,"impactAreas":[],"attribution":"REPORTED","promiseId":null,"relationshipType":null,"relationshipAttribution":null,"reason":"Checked."}
					""".formatted(statementId);
		}
		if (user.contains("unfinished")) {
			return """
					{"outcome":"UNRELATED","promiseId":null,"statementReferenceIds":["%s"],"newTerms":null,"reason":"No promise is eligible."}
					""".formatted(statementId);
		}
		return """
				{"outcome":"NEW_PROMISE","promiseId":null,"statementReferenceIds":["%s"],"newTerms":null,"reason":"Checked."}
				""".formatted(statementId);
	}

	private static String field(String json, String name) {
		Matcher matcher = Pattern.compile(FIELD.pattern().formatted(name)).matcher(json);
		return matcher.find() ? matcher.group(1) : null;
	}

}
