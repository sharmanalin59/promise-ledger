package com.promiseledger.assessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.promise.ProgressObservation;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEvent;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
class PromiseAssessmentTests {

	@Autowired
	private PromiseAssessmentService assessmentService;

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
	private PromisePeriodAssessmentRepository assessmentRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	private Transcript transcript;

	private UUID companyId;

	@BeforeEach
	void createTranscript() {
		this.transcript = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("KPITTECH").orElseThrow(), 2100, 1, "Earnings call"));
		this.companyId = this.transcript.getCompany().getId();
	}

	@Test
	void storesEachJudgementWhenAStatementIsCited() {
		assertJudgement("ON_TRACK", "UNDETERMINED");
		assertJudgement("AT_RISK", "UNDETERMINED");
		assertJudgement("BEHIND", "UNDETERMINED");
		assertJudgement("ON_TRACK", "ACHIEVED");
		assertJudgement("AT_RISK", "PARTIALLY_ACHIEVED");
		assertJudgement("BEHIND", "MISSED");
	}

	@Test
	void sendsHistoryAndKeepsTheQuoteSeparateFromTheInterpretation() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = this.promiseRepository.saveAndFlush(
				new Promise(this.transcript, "Hire 500 engineers by March 2027", PromiseImportance.HIGH));
		PromiseEvent created = new PromiseEvent(promise, "CREATED", null, "Hire 500 engineers by March 2027", null,
				Instant.parse("2026-01-01T00:00:00Z"));
		PromiseEvent revised = new PromiseEvent(promise, "REVISED", "Hire 500 engineers by March 2027",
				"Hire 400 engineers by March 2027", null, Instant.parse("2026-04-01T00:00:00Z"));
		this.promiseEventRepository.saveAndFlush(created);
		this.promiseEventRepository.saveAndFlush(revised);
		ProgressObservation observation = new ProgressObservation(promise, Instant.parse("2026-06-01T00:00:00Z"),
				"Only 200 engineers have been hired.", new BigDecimal("40.00"));
		observation.getStatements().add(evidence);
		this.progressObservationRepository.saveAndFlush(observation);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement("ON_TRACK", "UNDETERMINED",
				evidence.getId(), "Hiring is proceeding against the revised plan.", evidence.getExactText(), "REPORTED",
				"0.80"));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains("Hire 500 engineers by March 2027");
		assertThat(payload.getValue()).contains("Hire 400 engineers by March 2027");
		assertThat(payload.getValue()).contains("Only 200 engineers have been hired.");
		PromisePeriodAssessment assessment = one(promise);
		assertThat(assessment.getStatus()).isEqualTo("ON_TRACK");
		assertThat(assessment.getLifecycleStatus()).isEqualTo("ACTIVE");
		assertThat(assessment.getExplanation()).isEqualTo("Hiring is proceeding against the revised plan.");
		assertThat(assessment.getInterpretation()).isNull();
		assertThat(assessment.getAttribution()).isEqualTo("REPORTED");
		assertThat(assessment.getConfidence()).isEqualByComparingTo("0.8000");
		assertThat(assessment.getPeriodStart()).isEqualTo(LocalDate.of(2100, 1, 1));
		assertThat(assessment.getPeriodEnd()).isEqualTo(LocalDate.of(2100, 3, 31));
		assertThat(assessment.getGeneratedAt()).isNotNull();
		assertThat(assessment.getVersion()).isEqualTo(1);
		assertThat(assessment.getStatements()).extracting(StatementReference::getExactText)
			.containsExactly(evidence.getExactText());
	}

	@Test
	void doesNotStoreMissedWithoutACitedStatement() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				judgement("BEHIND", "MISSED", null, "The target was missed.", null, "INFERRED", null));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		assertThat(saved(promise)).isEmpty();
	}

	@Test
	void doesNotCopyAQuoteIntoTheExplanation() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement("BEHIND", "MISSED",
				evidence.getId(), evidence.getExactText(), "The hiring promise is behind.", "EVIDENCE", null));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		assertThat(saved(promise)).isEmpty();
	}

	@Test
	void rejectsAnUnknownStatementId() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement("BEHIND", "MISSED",
				UUID.randomUUID(), "The target was missed.", null, "EVIDENCE", null));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		assertThat(saved(promise)).isEmpty();
		assertThat(this.statementReferenceRepository.findById(evidence.getId())).isPresent();
	}

	@Test
	void insufficientEvidenceDoesNotBecomeAMiss() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement("INSUFFICIENT_EVIDENCE",
				"MISSED", evidence.getId(), "The record does not support a judgement.", "No conclusion follows yet.",
				null, null));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		PromisePeriodAssessment assessment = one(promise);
		assertThat(assessment.getStatus()).isEqualTo("INSUFFICIENT_EVIDENCE");
		assertThat(assessment.getOutcome()).isEqualTo("UNDETERMINED");
		assertThat(assessment.getInterpretation()).isEqualTo("No conclusion follows yet.");
	}

	@Test
	void silenceStaysInsufficientAndIsNotAMiss() {
		Promise promise = this.promiseRepository.saveAndFlush(
				new Promise(this.transcript, "Hire 500 engineers by March 2027", PromiseImportance.HIGH));
		this.promiseEventRepository.saveAndFlush(new PromiseEvent(promise, "CREATED", null, promise.getStatement(), null,
				Instant.parse("2026-01-01T00:00:00Z")));

		UUID runId = UUID.randomUUID();
		this.assessmentService.assessQuarter(this.companyId, 2100, 1, runId);
		this.assessmentService.assessQuarter(this.companyId, 2100, 1, runId);

		verify(this.claudeClient, times(0)).complete(anyString(), anyString());
		PromisePeriodAssessment assessment = one(promise);
		assertThat(assessment.getStatus()).isEqualTo("INSUFFICIENT_EVIDENCE");
		assertThat(assessment.getOutcome()).isEqualTo("UNDETERMINED");
		assertThat(assessment.getLifecycleStatus()).isEqualTo("ACTIVE");
		assertThat(assessment.getExplanation()).doesNotContain(promise.getStatement());
		assertThat(saved(promise)).hasSize(1);
	}

	@Test
	void withdrawalRemainsWithdrawalWithoutBecomingAMiss() {
		Promise promise = this.promiseRepository.saveAndFlush(
				new Promise(this.transcript, "Hire 500 engineers by March 2027", PromiseImportance.HIGH));
		promise.setLifecycleStatus("WITHDRAWN");
		this.promiseEventRepository.saveAndFlush(new PromiseEvent(promise, "WITHDRAWN", promise.getStatement(),
				"The hiring plan was withdrawn.", null, Instant.parse("2026-05-01T00:00:00Z")));
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement("INSUFFICIENT_EVIDENCE",
				"MISSED", null, "Withdrawal is recorded, but progress is not judged.", null, null, null));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains("The hiring plan was withdrawn.");
		PromisePeriodAssessment assessment = one(promise);
		assertThat(assessment.getLifecycleStatus()).isEqualTo("WITHDRAWN");
		assertThat(assessment.getOutcome()).isEqualTo("UNDETERMINED");
		assertThat(assessment.getStatus()).isEqualTo("INSUFFICIENT_EVIDENCE");
	}

	@Test
	void keepsASeparateAssessmentForEachQuarter() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				judgement("ON_TRACK", "UNDETERMINED", evidence.getId(), "The first quarter is on track.", null,
						"EVIDENCE", null),
				judgement("AT_RISK", "UNDETERMINED", evidence.getId(), "The second quarter is at risk.", null, "EVIDENCE",
						null));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());
		this.assessmentService.assessQuarter(this.companyId, 2100, 2, UUID.randomUUID());

		assertThat(saved(promise)).extracting(PromisePeriodAssessment::getPeriodStart, PromisePeriodAssessment::getStatus,
				PromisePeriodAssessment::getVersion)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(LocalDate.of(2100, 1, 1), "ON_TRACK", 1),
					org.assertj.core.groups.Tuple.tuple(LocalDate.of(2100, 4, 1), "AT_RISK", 1));
	}

	@Test
	void repeatsTheSameRunAndAddsAVersionWhenHistoryChanges() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				judgement("ON_TRACK", "UNDETERMINED", evidence.getId(), "Hiring is proceeding.", null, "EVIDENCE", null),
				judgement("BEHIND", "UNDETERMINED", evidence.getId(), "Hiring has slowed.", null, "EVIDENCE", null));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		UUID runId = UUID.randomUUID();
		this.assessmentService.assessQuarter(this.companyId, 2100, 1, runId);
		this.assessmentService.assessQuarter(this.companyId, 2100, 1, runId);
		ProgressObservation later = new ProgressObservation(promise, Instant.parse("2026-09-01T00:00:00Z"),
				"Hiring has fallen further behind.", null);
		later.getStatements().add(evidence);
		this.progressObservationRepository.saveAndFlush(later);
		this.assessmentService.assessQuarter(this.companyId, 2100, 1, runId);

		verify(this.claudeClient, times(2)).complete(anyString(), payload.capture());
		assertThat(payload.getAllValues().get(1)).contains("Hiring is proceeding.");
		assertThat(payload.getAllValues().get(1)).contains("Hiring has fallen further behind.");
		assertThat(saved(promise)).extracting(PromisePeriodAssessment::getVersion, PromisePeriodAssessment::getStatus,
				PromisePeriodAssessment::getExplanation)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(1, "ON_TRACK", "Hiring is proceeding."),
					org.assertj.core.groups.Tuple.tuple(2, "BEHIND", "Hiring has slowed."));
	}

	@Test
	void keepsThePromiseWhenTheClassifierFails() {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenThrow(new ClaudeException("Claude API returned HTTP 529."));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		assertThat(saved(promise)).isEmpty();
		assertThat(this.promiseRepository.findById(promise.getId())).isPresent();
	}

	private void assertJudgement(String progress, String outcome) {
		StatementReference evidence = statement("Only 200 engineers have been hired for " + progress + " " + outcome + ".");
		Promise promise = promiseWithObservation(evidence);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(judgement(progress, outcome, evidence.getId(),
				"The " + progress + " " + outcome + " reading is supported.",
				"Interpretation for " + progress + " " + outcome + ".", "EVIDENCE", "0.70"));

		this.assessmentService.assessQuarter(this.companyId, 2100, 1, UUID.randomUUID());

		PromisePeriodAssessment assessment = one(promise);
		assertThat(assessment.getStatus()).isEqualTo(progress);
		assertThat(assessment.getOutcome()).isEqualTo(outcome);
		assertThat(assessment.getLifecycleStatus()).isEqualTo("ACTIVE");
		assertThat(assessment.getStatements()).extracting(StatementReference::getExactText)
			.containsExactly(evidence.getExactText());
		assertThat(assessment.getExplanation()).isNotEqualTo(evidence.getExactText());
		assertThat(assessment.getInterpretation()).isNotEqualTo(evidence.getExactText());
	}

	private Promise promiseWithObservation(StatementReference evidence) {
		Promise promise = this.promiseRepository.saveAndFlush(
				new Promise(this.transcript, "Hire 500 engineers by March 2027", PromiseImportance.HIGH));
		this.promiseEventRepository.saveAndFlush(new PromiseEvent(promise, "CREATED", null, promise.getStatement(), null,
				Instant.parse("2026-01-01T00:00:00Z")));
		ProgressObservation observation = new ProgressObservation(promise, Instant.parse("2026-06-01T00:00:00Z"),
				evidence.getExactText(), new BigDecimal("40.00"));
		observation.getStatements().add(evidence);
		this.progressObservationRepository.saveAndFlush(observation);
		return promise;
	}

	private StatementReference statement(String quote) {
		StatementReference reference = new StatementReference(this.transcript, quote, 2100, 1);
		reference.setAttribution("REPORTED");
		reference.getCategories().add("PROMISE_PROGRESS");
		return this.statementReferenceRepository.saveAndFlush(reference);
	}

	private List<PromisePeriodAssessment> saved(Promise promise) {
		return this.assessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId());
	}

	private PromisePeriodAssessment one(Promise promise) {
		assertThat(saved(promise)).hasSize(1);
		return saved(promise).get(0);
	}

	private static String judgement(String progress, String outcome, UUID statementId, String explanation,
			String interpretation, String attribution, String confidence) {
		String ids = statementId == null ? "[]" : "[\"" + statementId + "\"]";
		return """
				{"progress":"%s","outcome":"%s","statementReferenceIds":%s,"explanation":"%s","interpretation":%s,"attribution":%s,"confidence":%s,"uncertainty":"The quarter does not show a final result."}
				""".formatted(progress, outcome, ids, explanation, json(interpretation), json(attribution),
				confidence == null ? "null" : confidence);
	}

	private static String json(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

}
