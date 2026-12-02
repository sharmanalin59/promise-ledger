package com.promiseledger.development;

import java.time.Instant;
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
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "llm.provider=claude")
@Transactional
class DevelopmentReconciliationTests {

	@Autowired
	private DevelopmentReconciliationService reconciliationService;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@Autowired
	private CompanyDevelopmentRepository developmentRepository;

	@Autowired
	private DevelopmentUpdateRepository updateRepository;

	@Autowired
	private DevelopmentReconciliationRepository reconciliationRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private PromiseDevelopmentRepository promiseDevelopmentRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	private Transcript transcript;

	@BeforeEach
	void createTranscript() {
		this.transcript = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("KPITTECH").orElseThrow(), 2098, 1, "Earnings call"));
	}

	@Test
	void createsADevelopmentWithoutAPromise() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "OPERATIONAL", "ONGOING", "NEGATIVE", "[\"REVENUE\",\"12 crore\"]", "REPORTED", null,
				null, null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		CompanyDevelopment created = find("The Pune plant was shut after the fire.");
		assertThat(created.getStatus()).isEqualTo("ONGOING");
		assertThat(created.getDevelopmentType()).isEqualTo("OPERATIONAL");
		assertThat(created.getAttribution()).isEqualTo("REPORTED");
		assertThat(created.getImpactDirection()).isEqualTo("NEGATIVE");
		assertThat(created.getImpactAreas()).isEqualTo("REVENUE");
		assertThat(created.getFirstReportedDate()).isEqualTo(LocalDate.of(2098, 1, 1));
		assertThat(this.promiseDevelopmentRepository.findByDevelopment_Id(created.getId())).isEmpty();
		List<DevelopmentUpdate> updates = this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(created.getId());
		assertThat(updates).singleElement().satisfies((update) -> {
			assertThat(update.getSummary()).isEqualTo(reference.getExactText());
			assertThat(update.getReportedAt()).isEqualTo(Instant.parse("2098-01-01T00:00:00Z"));
			assertThat(update.getAttribution()).isEqualTo("REPORTED");
			assertThat(update.getStatements()).extracting(StatementReference::getExactText)
				.containsExactly(reference.getExactText());
		});
		assertThat(saved(reference).getOutcome()).isEqualTo("NEW_DEVELOPMENT");
	}

	@Test
	void addsALaterUpdateWithoutResolving() {
		StatementReference first = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		Transcript later = this.transcriptRepository.save(new Transcript(this.transcript.getCompany(), 2098, 2,
				"Later call"));
		StatementReference second = statement(later, "The Pune plant remains shut after the fire.", 2098, 2,
				"DEVELOPMENT_UPDATE");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				first.getId(), "OPERATIONAL", "ONGOING", null, "[]", "REPORTED", null, null, null));
		this.reconciliationService.reconcile(List.of(first), UUID.randomUUID());
		CompanyDevelopment created = find("The Pune plant was shut after the fire.");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("UPDATE", created.getId(),
				second.getId(), null, "RESOLVED", "NEGATIVE", "[\"REVENUE\"]", "REPORTED", null, null, null));

		this.reconciliationService.reconcile(List.of(second), UUID.randomUUID());

		CompanyDevelopment current = this.developmentRepository.findById(created.getId()).orElseThrow();
		assertThat(current.getStatus()).isEqualTo("ONGOING");
		assertThat(current.getDescription()).isEqualTo(first.getExactText());
		assertThat(current.getImpactDirection()).isEqualTo("NEGATIVE");
		List<DevelopmentUpdate> updates = this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(created.getId());
		assertThat(updates).extracting(DevelopmentUpdate::getSummary)
			.containsExactly(first.getExactText(), second.getExactText());
		assertThat(updates).extracting(DevelopmentUpdate::getReportedAt)
			.containsExactly(Instant.parse("2098-01-01T00:00:00Z"), Instant.parse("2098-04-01T00:00:00Z"));
	}

	@Test
	void resolvesAndKeepsEarlierHistory() {
		StatementReference first = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		Transcript later = this.transcriptRepository.save(new Transcript(this.transcript.getCompany(), 2098, 2,
				"Later call"));
		StatementReference second = statement(later, "The Pune plant has reopened after the fire.", 2098, 2,
				"DEVELOPMENT_UPDATE");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				first.getId(), "OPERATIONAL", "ONGOING", null, "[]", "REPORTED", null, null, null));
		this.reconciliationService.reconcile(List.of(first), UUID.randomUUID());
		CompanyDevelopment created = find(first.getExactText());
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("RESOLUTION", created.getId(),
				second.getId(), null, null, null, "[]", "REPORTED", null, null, null));

		this.reconciliationService.reconcile(List.of(second), UUID.randomUUID());

		assertThat(this.developmentRepository.findById(created.getId()).orElseThrow().getStatus()).isEqualTo("RESOLVED");
		assertThat(this.developmentRepository.findById(created.getId()).orElseThrow().getDescription())
			.isEqualTo(first.getExactText());
		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(created.getId()))
			.extracting(DevelopmentUpdate::getSummary)
			.containsExactly(first.getExactText(), second.getExactText());
	}

	@Test
	void doesNotChooseWhenTheMatchIsUncertain() {
		CompanyDevelopment pune = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "OPERATIONAL", "ONGOING", "The Pune plant was shut after the fire."));
		CompanyDevelopment chennai = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "OPERATIONAL", "ONGOING", "The Chennai plant was shut after the flood."));
		StatementReference reference = statement(this.transcript, "The plant was shut.", 2098, 1, "DEVELOPMENT_UPDATE");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("UNCERTAIN", null, reference.getId(), null, null, null, "[]", null, null, null, null));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains(pune.getId().toString()).contains(chennai.getId().toString());
		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(pune.getId())).isEmpty();
		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(chennai.getId())).isEmpty();
		assertThat(this.developmentRepository.findById(pune.getId()).orElseThrow().getStatus()).isEqualTo("ONGOING");
		assertThat(this.developmentRepository.findById(chennai.getId()).orElseThrow().getStatus()).isEqualTo("ONGOING");
		assertThat(saved(reference).getOutcome()).isEqualTo("REVIEW_REQUIRED");
		assertThat(saved(reference).getDevelopment()).isNull();
	}

	@Test
	void reconcilesADuplicateStatementOnce() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "OPERATIONAL", "ONGOING", null, "[]", "REPORTED", null, null, null));

		UUID runId = UUID.randomUUID();
		this.reconciliationService.reconcile(List.of(reference, reference), runId);
		this.reconciliationService.reconcile(List.of(reference), runId);

		verify(this.claudeClient, times(1)).complete(anyString(), anyString());
		assertThat(this.developmentRepository.findByCompany_Id(this.transcript.getCompany().getId())).hasSize(1);
		assertThat(this.updateRepository.findAll()).hasSize(1);
		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isPresent();
	}

	@Test
	void linksASuppliedPromiseWithoutCopyingTheQuote() {
		Promise promise = this.promiseRepository.saveAndFlush(new Promise(this.transcript,
				"Expand the Pune plant next year", PromiseImportance.HIGH));
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "OPERATIONAL", "ONGOING", null, "[]", "REPORTED", promise.getId(), "AFFECTS",
				"INFERRED"));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		CompanyDevelopment created = find(reference.getExactText());
		assertThat(created.getAttribution()).isEqualTo("REPORTED");
		assertThat(this.promiseDevelopmentRepository.findByDevelopment_Id(created.getId())).singleElement()
			.satisfies((link) -> {
				assertThat(link.getPromise().getId()).isEqualTo(promise.getId());
				assertThat(link.getRelationshipType()).isEqualTo("AFFECTS");
				assertThat(link.getAttribution()).isEqualTo("INFERRED");
				assertThat(link.getExplanation()).isNull();
			});
	}

	@Test
	void ignoresAPromiseThatWasNotSupplied() {
		Transcript other = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("COFORGE").orElseThrow(), 2098, 1, "Other call"));
		Promise foreign = this.promiseRepository.saveAndFlush(
				new Promise(other, "The Pune plant was shut after the fire.", PromiseImportance.HIGH));
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "LEGAL_REGULATORY", "OPEN", null, "[]", "EVIDENCE", foreign.getId(), "BLOCKS",
				"REPORTED"));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		CompanyDevelopment created = find(reference.getExactText());
		assertThat(created.getStatus()).isEqualTo("OPEN");
		assertThat(created.getAttribution()).isEqualTo("EVIDENCE");
		assertThat(created.getImpactDirection()).isNull();
		assertThat(this.promiseDevelopmentRepository.findByDevelopment_Id(created.getId())).isEmpty();
		assertThat(foreign.getId()).isNotNull();
	}

	@Test
	void leavesImpactEmptyWhenItIsInferred() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "OPERATIONAL", "ONGOING", "NEGATIVE", "[\"REVENUE\"]", "INFERRED", null, null, null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		CompanyDevelopment created = find(reference.getExactText());
		assertThat(created.getAttribution()).isEqualTo("INFERRED");
		assertThat(created.getDescription()).isEqualTo(reference.getExactText());
		assertThat(created.getImpactDirection()).isNull();
		assertThat(created.getImpactAreas()).isNull();
	}

	@Test
	void keepsTheStatementWhenTheClassifierFails() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenThrow(new ClaudeException("Claude API returned HTTP 529."));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.statementReferenceRepository.findById(reference.getId())).isPresent();
		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isEmpty();
		assertThat(this.developmentRepository.findByCompany_Id(this.transcript.getCompany().getId())).isEmpty();
	}

	@Test
	void rejectsAnUnknownDevelopmentId() {
		CompanyDevelopment existing = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "OPERATIONAL", "ONGOING", "The Pune plant was shut after the fire."));
		StatementReference reference = statement(this.transcript, "The Pune plant remains shut after the fire.", 2098, 1,
				"DEVELOPMENT_UPDATE");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("UPDATE", UUID.randomUUID(),
				reference.getId(), null, null, null, "[]", "REPORTED", null, null, null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.reconciliationRepository.findByStatementReferenceId(reference.getId())).isEmpty();
		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(existing.getId())).isEmpty();
		assertThat(this.developmentRepository.findById(existing.getId()).orElseThrow().getStatus()).isEqualTo("ONGOING");
	}

	@Test
	void silenceDoesNotResolveADevelopment() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		StatementReference aside = statement(this.transcript, "Revenue was 12 crore.", 2098, 1, "FINANCIAL_FACT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "FINANCIAL", "ONGOING", null, "[]", "REPORTED", null, null, null));

		UUID runId = UUID.randomUUID();
		this.reconciliationService.reconcile(List.of(reference), runId);
		this.reconciliationService.reconcile(List.of(), runId);
		this.reconciliationService.reconcile(List.of(aside), runId);

		CompanyDevelopment created = find(reference.getExactText());
		assertThat(created.getStatus()).isEqualTo("ONGOING");
		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(created.getId())).hasSize(1);
		assertThat(this.reconciliationRepository.findByStatementReferenceId(aside.getId())).isEmpty();
		verify(this.claudeClient, times(1)).complete(anyString(), anyString());
	}

	@Test
	void leavesAnUnrelatedQuoteAlone() {
		CompanyDevelopment existing = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "OPERATIONAL", "ONGOING", "The Pune plant was shut after the fire."));
		StatementReference reference = statement(this.transcript, "The cafeteria opens at eight.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("UNRELATED", null, reference.getId(), null, null, null, "[]", null, null, null, null));

		this.reconciliationService.reconcile(List.of(reference), UUID.randomUUID());

		assertThat(this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(existing.getId())).isEmpty();
		assertThat(this.developmentRepository.findById(existing.getId()).orElseThrow().getStatus()).isEqualTo("ONGOING");
		assertThat(saved(reference).getOutcome()).isEqualTo("UNRELATED");
		assertThat(saved(reference).getDevelopment()).isNull();
	}

	@Test
	void logsOutcomeWithoutTheQuote() {
		StatementReference reference = statement(this.transcript, "The Pune plant was shut after the fire.", 2098, 1,
				"DEVELOPMENT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("NEW_DEVELOPMENT", null,
				reference.getId(), "EXTERNAL", "ONGOING", null, "[]", "REPORTED", null, null, null));
		Logger logger = (Logger) LoggerFactory.getLogger(DevelopmentReconciliationService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			UUID runId = UUID.randomUUID();
			this.reconciliationService.reconcile(List.of(reference), runId);
			String joined = appender.list.stream()
				.map(ILoggingEvent::getFormattedMessage)
				.reduce("", (left, right) -> left + "\n" + right);
			assertThat(joined).contains("statementReferenceId=" + reference.getId());
			assertThat(joined).contains("runId=" + runId);
			assertThat(joined).contains("candidateCount=");
			assertThat(joined).contains("outcome=NEW_DEVELOPMENT");
			assertThat(joined).doesNotContain(reference.getExactText());
		}
		finally {
			logger.detachAppender(appender);
		}
	}

	private StatementReference statement(Transcript source, String quote, int year, int quarter, String category) {
		StatementReference reference = new StatementReference(source, quote, year, quarter);
		reference.setAttribution("REPORTED");
		reference.getCategories().add(category);
		return this.statementReferenceRepository.saveAndFlush(reference);
	}

	private CompanyDevelopment find(String description) {
		return this.developmentRepository.findByCompany_Id(this.transcript.getCompany().getId())
			.stream()
			.filter((development) -> development.getDescription().equals(description))
			.findFirst()
			.orElseThrow();
	}

	private DevelopmentReconciliation saved(StatementReference reference) {
		return this.reconciliationRepository.findByStatementReferenceId(reference.getId()).orElseThrow();
	}

	private static String decision(String outcome, UUID developmentId, UUID statementId, String type, String status,
			String impactDirection, String impactAreas, String attribution, UUID promiseId, String relationship,
			String relationshipAttribution) {
		return """
				{"outcome":"%s","developmentId":%s,"statementReferenceIds":["%s"],"developmentType":%s,"status":%s,"impactDirection":%s,"impactAreas":%s,"attribution":%s,"promiseId":%s,"relationshipType":%s,"relationshipAttribution":%s,"reason":"Checked."}
				""".formatted(outcome, json(developmentId), statementId, json(type), json(status), json(impactDirection),
				impactAreas, json(attribution), json(promiseId), json(relationship), json(relationshipAttribution));
	}

	private static String json(Object value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

}
