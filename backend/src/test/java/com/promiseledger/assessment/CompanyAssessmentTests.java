package com.promiseledger.assessment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.company.Company;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.extraction.ClaudeClient;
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
import org.slf4j.LoggerFactory;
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
class CompanyAssessmentTests {

	@Autowired
	private CompanyAssessmentService assessmentService;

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
	private PromiseRepository promiseRepository;

	@Autowired
	private PromiseEventRepository promiseEventRepository;

	@Autowired
	private PromisePeriodAssessmentRepository promiseAssessmentRepository;

	@Autowired
	private CompanyAssessmentRepository assessmentRepository;

	@Autowired
	private CompanyAssessmentInputRepository inputRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	private Transcript transcript;

	private UUID companyId;

	@BeforeEach
	void createTranscript() {
		this.transcript = this.transcriptRepository.save(new Transcript(
				this.companyRepository.findByTicker("PERSISTENT").orElseThrow(), 2102, 1, "Earnings call"));
		this.companyId = this.transcript.getCompany().getId();
	}

	@Test
	void sparseEvidenceDoesNotInventADirection() {
		UUID runId = UUID.randomUUID();
		this.assessmentService.assessQuarter(this.companyId, 2102, 1, runId);
		this.assessmentService.assessQuarter(this.companyId, 2102, 1, runId);

		verify(this.claudeClient, times(0)).complete(anyString(), anyString());
		CompanyAssessment assessment = one(LocalDate.of(2102, 1, 1));
		assertThat(assessment.getAssessmentType()).isEqualTo("QUARTERLY");
		assertThat(assessment.getReviewStatus()).isEqualTo("DRAFT");
		assertThat(assessment.getVersion()).isEqualTo(1);
		assertThat(assessment.getGeneratedAt()).isNotNull();
		assertThat(assessment.getSummary()).isEqualTo("There is not enough evidence to assess this company for the quarter.");
		assertThat(assessment.getBusinessDirection()).isNull();
		assertThat(assessment.getKeyChanges()).isNull();
		assertThat(assessment.getInferredMeaning()).isNull();
		assertThat(assessment.getRisks()).isNull();
		assertThat(assessment.getOpportunities()).isNull();
		assertThat(inputs(assessment)).isEmpty();
		assertThat(saved(LocalDate.of(2102, 1, 1))).hasSize(1);
	}

	@Test
	void keepsBothSidesOfConflictingEvidence() {
		StatementReference improved = statement(this.transcript, "Operating margin improved this quarter.", 2102, 1,
				"FINANCIAL_FACT");
		StatementReference declined = statement(this.transcript, "Operating margin declined this quarter.", 2102, 1,
				"FINANCIAL_FACT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("The margin evidence conflicts.",
				null, null, "No single margin direction is reported.", null, null, improved.getId(), declined.getId()));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains(improved.getExactText()).contains(declined.getExactText());
		CompanyAssessment assessment = one(LocalDate.of(2102, 1, 1));
		assertThat(assessment.getSummary()).isEqualTo("The margin evidence conflicts.");
		assertThat(assessment.getInferredMeaning()).isEqualTo("No single margin direction is reported.");
		assertThat(assessment.getSummary()).isNotEqualTo(improved.getExactText());
		assertThat(assessment.getInferredMeaning()).isNotEqualTo(declined.getExactText());
		assertThat(inputs(assessment)).extracting(CompanyAssessmentInput::getInputId)
			.contains(improved.getId(), declined.getId());
	}

	@Test
	void usesAMaterialDevelopmentAndItsUpdate() {
		CompanyDevelopment development = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "OPERATIONAL", "ONGOING", "The Pune plant was shut after the fire."));
		DevelopmentUpdate update = this.updateRepository.saveAndFlush(new DevelopmentUpdate(development,
				Instant.parse("2102-02-01T00:00:00Z"), "The Pune plant remains shut."));
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("A plant shutdown is on the record.", null, null, null, null, null));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains(development.getDescription()).contains(update.getSummary());
		CompanyAssessment assessment = one(LocalDate.of(2102, 1, 1));
		assertThat(assessment.getSummary()).isEqualTo("A plant shutdown is on the record.");
		assertThat(assessment.getSummary()).doesNotContain("12");
		assertThat(inputs(assessment)).extracting(CompanyAssessmentInput::getInputType, CompanyAssessmentInput::getInputId)
			.contains(org.assertj.core.groups.Tuple.tuple("DEVELOPMENT", development.getId()),
					org.assertj.core.groups.Tuple.tuple("DEVELOPMENT_UPDATE", update.getId()));
	}

	@Test
	void usesAPromiseExecutionChange() {
		Promise promise = this.promiseRepository.saveAndFlush(
				new Promise(this.transcript, "Hire 500 engineers by March 2027", PromiseImportance.HIGH));
		PromiseEvent revised = this.promiseEventRepository.saveAndFlush(new PromiseEvent(promise, "REVISED",
				"Hire 500 engineers by March 2027", "Hire 400 engineers by March 2027", null,
				Instant.parse("2102-02-01T00:00:00Z")));
		PromisePeriodAssessment promiseAssessment = this.promiseAssessmentRepository.saveAndFlush(
				new PromisePeriodAssessment(promise, LocalDate.of(2102, 1, 1), LocalDate.of(2102, 3, 31), "BEHIND",
						"Hiring has slowed.", 1, Instant.parse("2102-03-31T00:00:00Z")));
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("Promise execution has changed.", null, null, null, null, null));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains("Hire 400 engineers by March 2027");
		assertThat(payload.getValue()).contains("BEHIND");
		assertThat(payload.getValue()).contains("Hiring has slowed.");
		assertThat(inputs(one(LocalDate.of(2102, 1, 1)))).extracting(CompanyAssessmentInput::getInputId)
			.contains(promise.getId(), revised.getId(), promiseAssessment.getId());
	}

	@Test
	void unchangedDirectionComparesWithThePreviousQuarter() {
		Company company = this.transcript.getCompany();
		CompanyAssessment earlier = new CompanyAssessment(company, "QUARTERLY", LocalDate.of(2102, 1, 1),
				LocalDate.of(2102, 3, 31), Instant.parse("2102-04-01T00:00:00Z"), 1, "Hiring was the main change.",
				"DRAFT");
		earlier.setBusinessDirection("Delivery capacity is expanding.");
		this.assessmentRepository.saveAndFlush(earlier);
		Transcript later = this.transcriptRepository.save(new Transcript(company, 2102, 2, "Later call"));
		StatementReference evidence = statement(later, "Demand from existing clients continued.", 2102, 2, "OUTLOOK");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision(
				"The quarter does not change the earlier direction.", "Delivery capacity is expanding.",
				"Business direction is unchanged.", null, null, null, evidence.getId()));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.assessmentService.assessQuarter(this.companyId, 2102, 2, UUID.randomUUID());

		verify(this.claudeClient).complete(anyString(), payload.capture());
		assertThat(payload.getValue()).contains("Hiring was the main change.");
		assertThat(payload.getValue()).contains("Delivery capacity is expanding.");
		assertThat(payload.getValue()).contains(evidence.getExactText());
		assertThat(this.assessmentRepository.findById(earlier.getId()).orElseThrow().getSummary())
			.isEqualTo("Hiring was the main change.");
		CompanyAssessment current = one(LocalDate.of(2102, 4, 1));
		assertThat(current.getBusinessDirection()).isEqualTo("Delivery capacity is expanding.");
		assertThat(current.getKeyChanges()).isEqualTo("Business direction is unchanged.");
		assertThat(current.getSummary()).isNotEqualTo(earlier.getSummary());
		assertThat(current.getAssessmentType()).isEqualTo("QUARTERLY");
	}

	@Test
	void sameInputsStayOneVersionAndANewInputAddsAnother() {
		StatementReference evidence = statement(this.transcript, "Demand from existing clients continued.", 2102, 1,
				"OUTLOOK");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				decision("Demand continued without a new direction.", null, null, null, null, null, evidence.getId()),
				decision("A delivery center is now on the record.", null, null, null, null, null, evidence.getId()));

		UUID runId = UUID.randomUUID();
		this.assessmentService.assessQuarter(this.companyId, 2102, 1, runId);
		this.assessmentService.assessQuarter(this.companyId, 2102, 1, runId);
		CompanyDevelopment development = this.developmentRepository.saveAndFlush(new CompanyDevelopment(
				this.transcript.getCompany(), "STRATEGIC", "ONGOING", "A delivery center opened in Pune."));
		this.assessmentService.assessQuarter(this.companyId, 2102, 1, runId);

		verify(this.claudeClient, times(2)).complete(anyString(), anyString());
		assertThat(saved(LocalDate.of(2102, 1, 1))).extracting(CompanyAssessment::getVersion,
				CompanyAssessment::getSummary)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(1, "Demand continued without a new direction."),
					org.assertj.core.groups.Tuple.tuple(2, "A delivery center is now on the record."));
		CompanyAssessment second = saved(LocalDate.of(2102, 1, 1)).get(1);
		assertThat(inputs(second)).extracting(CompanyAssessmentInput::getInputId).contains(development.getId());
	}

	@Test
	void rejectsAFabricatedFinancialImpact() {
		StatementReference evidence = statement(this.transcript, "Operating margin was described as stable.", 2102, 1,
				"FINANCIAL_FACT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(decision("Operating margin fell 12%.",
				null, null, null, null, null, evidence.getId()));

		this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());

		assertThat(saved(LocalDate.of(2102, 1, 1))).isEmpty();
	}

	@Test
	void rejectsExtractionShapedJsonWithoutSavingAnAssessment() {
		statement(this.transcript, "Operating margin improved this quarter.", 2102, 1, "FINANCIAL_FACT");
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn("{\"promises\":[],\"statements\":[]}");
		Logger logger = (Logger) LoggerFactory.getLogger(CompanyAssessmentService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());
			String joined = appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (left, right) -> left + "\n" + right);
			assertThat(saved(LocalDate.of(2102, 1, 1))).isEmpty();
			assertThat(joined).contains("summary: must not be blank");
			assertThat(joined).doesNotContain("Operating margin improved this quarter.");
		}
		finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	void rejectsAnInvestmentRecommendation() {
		StatementReference evidence = statement(this.transcript, "Demand from existing clients continued.", 2102, 1,
				"OUTLOOK");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenReturn(decision("Buy the shares.", null, null, null, null, null, evidence.getId()));

		this.assessmentService.assessQuarter(this.companyId, 2102, 1, UUID.randomUUID());

		assertThat(saved(LocalDate.of(2102, 1, 1))).isEmpty();
	}

	private StatementReference statement(Transcript source, String quote, int year, int quarter, String category) {
		StatementReference reference = new StatementReference(source, quote, year, quarter);
		reference.setAttribution("REPORTED");
		reference.getCategories().add(category);
		return this.statementReferenceRepository.saveAndFlush(reference);
	}

	private List<CompanyAssessment> saved(LocalDate periodStart) {
		return this.assessmentRepository.findByCompany_IdAndAssessmentType(this.companyId, "QUARTERLY")
			.stream()
			.filter((assessment) -> periodStart.equals(assessment.getPeriodStart()))
			.sorted((left, right) -> Integer.compare(left.getVersion(), right.getVersion()))
			.toList();
	}

	private CompanyAssessment one(LocalDate periodStart) {
		assertThat(saved(periodStart)).hasSize(1);
		return saved(periodStart).get(0);
	}

	private List<CompanyAssessmentInput> inputs(CompanyAssessment assessment) {
		return this.inputRepository.findByAssessment_Id(assessment.getId());
	}

	private static String decision(String summary, String direction, String keyChanges, String inferred, String risks,
			String opportunities, UUID... statementIds) {
		String ids = statementIds.length == 0 ? "[]"
				: Arrays.stream(statementIds).map((id) -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));
		return """
				{"summary":"%s","businessDirection":%s,"keyChanges":%s,"inferredMeaning":%s,"risks":%s,"opportunities":%s,"statementReferenceIds":%s}
				""".formatted(summary, json(direction), json(keyChanges), json(inferred), json(risks), json(opportunities),
				ids);
	}

	private static String json(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

}
