package com.promiseledger.company;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.assessment.CompanyAssessment;
import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.assessment.PromisePeriodAssessment;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.development.PromiseDevelopment;
import com.promiseledger.development.PromiseDevelopmentRepository;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CompanyHistoryApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private com.promiseledger.company.CompanyRepository companyRepository;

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
	private CompanyDevelopmentRepository developmentRepository;

	@Autowired
	private DevelopmentUpdateRepository updateRepository;

	@Autowired
	private PromiseDevelopmentRepository promiseDevelopmentRepository;

	@Autowired
	private PromisePeriodAssessmentRepository promiseAssessmentRepository;

	@Autowired
	private CompanyAssessmentRepository companyAssessmentRepository;

	private com.promiseledger.company.Company company;

	private Transcript transcript;

	@BeforeEach
	void createCompany() {
		this.company = this.companyRepository.findByTicker("NEWGEN").orElseThrow();
		this.transcript = this.transcriptRepository.save(new Transcript(this.company, 2104, 1, "Earnings call"));
	}

	@Test
	void showsADevelopmentWithoutAPromiseAndKeepsALinkedOneSeparate() throws Exception {
		CompanyDevelopment alone = this.developmentRepository.save(new CompanyDevelopment(this.company, "CAPACITY",
				"ONGOING", "A delivery center was approved in Pune."));
		alone.setFirstReportedDate(LocalDate.of(2104, 1, 1));
		StatementReference quote = statement("The Pune center opened this month.");
		CompanyDevelopment linked = this.developmentRepository.save(
				new CompanyDevelopment(this.company, "CAPACITY", "ONGOING", "The Pune center opened this month."));
		linked.setFirstReportedDate(LocalDate.of(2104, 2, 1));
		DevelopmentUpdate update = new DevelopmentUpdate(linked, Instant.parse("2104-02-01T00:00:00Z"),
				"The Pune center opened this month.");
		update.getStatements().add(quote);
		update.setAttribution("REPORTED");
		this.updateRepository.save(update);
		Promise promise = this.promiseRepository
			.save(new Promise(this.transcript, "Open a delivery center.", PromiseImportance.MEDIUM));
		this.promiseDevelopmentRepository
			.save(new PromiseDevelopment(promise, linked, "AFFECTS", "The center supports delivery.", null));

		this.mockMvc.perform(get("/api/companies/{id}/developments", this.company.getId()).with(user("demo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].id").value(alone.getId().toString()))
			.andExpect(jsonPath("$[0].promises", hasSize(0)))
			.andExpect(jsonPath("$[1].updates[0].quotes[0].exactQuote").value("The Pune center opened this month."))
			.andExpect(jsonPath("$[1].updates[0].quotes[0].fiscalQuarter").value(1))
			.andExpect(jsonPath("$[1].promises[0].id").value(promise.getId().toString()));
	}

	@Test
	void quarterlyCompanyAssessmentStaysSeparateFromPromises() throws Exception {
		this.companyAssessmentRepository.save(new CompanyAssessment(this.company, "QUARTERLY", LocalDate.of(2104, 1, 1),
				LocalDate.of(2104, 3, 31), Instant.parse("2104-04-01T00:00:00Z"), 1,
				"There is not enough evidence to assess this company for the quarter.", "DRAFT"));
		this.companyAssessmentRepository.save(new CompanyAssessment(this.company, "ANNUAL", LocalDate.of(2104, 1, 1),
				LocalDate.of(2104, 12, 31), Instant.parse("2104-04-01T00:00:00Z"), 1, "Annual view stays out of this list.",
				"DRAFT"));

		this.mockMvc.perform(get("/api/companies/{id}/assessments", this.company.getId()).with(user("demo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].assessmentType").value("QUARTERLY"))
			.andExpect(jsonPath("$[0].insufficientEvidence").value(true))
			.andExpect(jsonPath("$[0].summary")
				.value("There is not enough evidence to assess this company for the quarter."));
	}

	@Test
	void promiseHistoryKeepsLifecycleProgressAndAssessmentApart() throws Exception {
		StatementReference quote = statement("Only 200 engineers have been hired.");
		Promise promise = this.promiseRepository
			.save(new Promise(this.transcript, "Hire 400 engineers by March 2027.", PromiseImportance.HIGH));
		PromiseEvent revised = new PromiseEvent(promise, "REVISED", "Hire 500 engineers by March 2027.",
				"Hire 400 engineers by March 2027.", null, Instant.parse("2104-02-01T00:00:00Z"));
		revised.getStatements().add(quote);
		this.promiseEventRepository.save(revised);
		ProgressObservation observation = new ProgressObservation(promise, Instant.parse("2104-03-01T00:00:00Z"),
				"Only 200 engineers have been hired.", new BigDecimal("40.00"));
		observation.getStatements().add(quote);
		this.progressObservationRepository.save(observation);
		PromisePeriodAssessment assessment = new PromisePeriodAssessment(promise, LocalDate.of(2104, 1, 1),
				LocalDate.of(2104, 3, 31), "BEHIND", "Hiring has slowed.", 1, Instant.parse("2104-04-01T00:00:00Z"));
		assessment.setOutcome("UNDETERMINED");
		assessment.setLifecycleStatus("ACTIVE");
		assessment.setInterpretation("The pace may stay slow.");
		assessment.getStatements().add(quote);
		this.promiseAssessmentRepository.save(assessment);

		this.mockMvc.perform(get("/api/promises/{id}", promise.getId()).with(user("demo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.statement").value("Hire 400 engineers by March 2027."))
			.andExpect(jsonPath("$.lifecycleStatus").value("OPEN"))
			.andExpect(jsonPath("$.events[0].eventType").value("REVISED"))
			.andExpect(jsonPath("$.events[0].previousTerms").value("Hire 500 engineers by March 2027."))
			.andExpect(jsonPath("$.events[0].quotes[0].exactQuote").value("Only 200 engineers have been hired."))
			.andExpect(jsonPath("$.events[0].quotes[0].transcriptId").value(this.transcript.getId().toString()))
			.andExpect(jsonPath("$.observations[0].summary").value("Only 200 engineers have been hired."))
			.andExpect(jsonPath("$.assessments[0].progress").value("BEHIND"))
			.andExpect(jsonPath("$.assessments[0].outcome").value("UNDETERMINED"))
			.andExpect(jsonPath("$.assessments[0].lifecycleStatus").value("ACTIVE"))
			.andExpect(jsonPath("$.assessments[0].interpretation").value("The pace may stay slow."))
			.andExpect(jsonPath("$.assessments[0].insufficientEvidence").value(false));
	}

	private StatementReference statement(String quote) {
		StatementReference reference = new StatementReference(this.transcript, quote, 2104, 1);
		reference.setAttribution("REPORTED");
		reference.getCategories().add("PROMISE_PROGRESS");
		return this.statementReferenceRepository.save(reference);
	}

}
