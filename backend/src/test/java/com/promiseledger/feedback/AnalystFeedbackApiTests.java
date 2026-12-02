package com.promiseledger.feedback;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.assessment.CompanyAssessment;
import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.assessment.PromiseAssessmentService;
import com.promiseledger.assessment.PromisePeriodAssessment;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.company.Company;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.extraction.ClaudeClient;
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
import com.promiseledger.user.User;
import com.promiseledger.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "llm.provider=claude")
@AutoConfigureMockMvc
@Transactional
class AnalystFeedbackApiTests {

	private static final String PRIVATE_NOTE = "Private override note about hiring.";

	private static final String PRIVATE_FEEDBACK = "Private analyst context about hiring.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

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
	private CompanyDevelopmentRepository developmentRepository;

	@Autowired
	private PromisePeriodAssessmentRepository promiseAssessmentRepository;

	@Autowired
	private CompanyAssessmentRepository companyAssessmentRepository;

	@Autowired
	private PromiseAssessmentService promiseAssessmentService;

	@MockitoBean
	private ClaudeClient claudeClient;

	private Company company;

	private Transcript transcript;

	@BeforeEach
	void createRecords() {
		if (this.userRepository.findByUsernameIgnoreCase("demo").isEmpty()) {
			this.userRepository.saveAndFlush(new User("demo", this.passwordEncoder.encode("demo")));
		}
		this.userRepository.saveAndFlush(new User("ada", this.passwordEncoder.encode("ada-pass")));
		this.company = this.companyRepository.findByTicker("LTIM").orElseThrow();
		this.transcript = this.transcriptRepository.save(new Transcript(this.company, 2103, 1, "Earnings call"));
	}

	@Test
	void analystEditsOnlyTheirOwnFeedback() throws Exception {
		Promise promise = promise("Hire 500 engineers by March 2027.");

		MvcResult created = this.mockMvc
			.perform(post("/api/feedback").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(feedback("PROMISE", promise.getId(), "DISAGREEMENT", "The wording is too broad.")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("ANALYST"))
			.andExpect(jsonPath("$.feedbackType").value("DISAGREEMENT"))
			.andReturn();
		String feedbackId = com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id");

		this.mockMvc
			.perform(get("/api/feedback").with(user("demo")).param("entityType", "PROMISE").param("entityId",
					promise.getId().toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].body").value("The wording is too broad."))
			.andExpect(jsonPath("$[0].source").value("ANALYST"));
		this.mockMvc
			.perform(get("/api/feedback").with(user("ada")).param("entityType", "PROMISE").param("entityId",
					promise.getId().toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").isEmpty());
		this.mockMvc
			.perform(put("/api/feedback/{id}", feedbackId).with(user("ada"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"feedbackType":"CORRECTION","body":"Ada should not see this."}
						"""))
			.andExpect(status().isNotFound());
		this.mockMvc
			.perform(put("/api/feedback/{id}", feedbackId).with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"feedbackType":"CORRECTION","body":"The timeframe is FY27, not calendar 2027."}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.feedbackType").value("CORRECTION"))
			.andExpect(jsonPath("$.body").value("The timeframe is FY27, not calendar 2027."))
			.andExpect(jsonPath("$.source").value("ANALYST"));

		assertThat(this.promiseRepository.findById(promise.getId()).orElseThrow().getStatement())
			.isEqualTo("Hire 500 engineers by March 2027.");
	}

	@Test
	void twoAnalystsKeepSeparateFeedback() throws Exception {
		Promise promise = promise("Open a delivery center in Pune.");
		this.mockMvc.perform(post("/api/feedback").with(user("demo"))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(feedback("PROMISE", promise.getId(), "APPROVAL", "Demo accepts the promise.")))
			.andExpect(status().isOk());
		this.mockMvc.perform(post("/api/feedback").with(user("ada"))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(feedback("PROMISE", promise.getId(), "ADDITIONAL_CONTEXT", "Ada adds private context.")))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/feedback").with(user("demo")).param("entityType", "PROMISE").param("entityId",
					promise.getId().toString()))
			.andExpect(jsonPath("$").isArray())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].body").value("Demo accepts the promise."));
		this.mockMvc
			.perform(get("/api/feedback").with(user("ada")).param("entityType", "PROMISE").param("entityId",
					promise.getId().toString()))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].body").value("Ada adds private context."));
	}

	@Test
	void feedbackCanBeAttachedToEachSupportedEntity() throws Exception {
		Promise promise = promise("Hire 500 engineers by March 2027.");
		CompanyDevelopment development = this.developmentRepository.save(new CompanyDevelopment(this.company,
				"CAPACITY", "ONGOING", "A delivery center was approved in Pune."));
		PromisePeriodAssessment promiseAssessment = assessment(promise, "Hiring is proceeding.");
		CompanyAssessment companyAssessment = this.companyAssessmentRepository.save(new CompanyAssessment(this.company,
				"QUARTERLY", LocalDate.of(2103, 1, 1), LocalDate.of(2103, 3, 31), Instant.parse("2103-04-01T00:00:00Z"),
				1, "Delivery capacity is expanding.", "DRAFT"));

		postFeedback("PROMISE", promise.getId(), "DISAGREEMENT", "On the promise.");
		postFeedback("COMPANY_DEVELOPMENT", development.getId(), "ADDITIONAL_CONTEXT", "On the development.");
		postFeedback("PROMISE_ASSESSMENT", promiseAssessment.getId(), "CORRECTION", "On the promise assessment.");
		postFeedback("COMPANY_ASSESSMENT", companyAssessment.getId(), "APPROVAL", "On the company assessment.");

		assertThat(bodies("PROMISE", promise.getId())).containsExactly("On the promise.");
		assertThat(bodies("COMPANY_DEVELOPMENT", development.getId())).containsExactly("On the development.");
		assertThat(bodies("PROMISE_ASSESSMENT", promiseAssessment.getId()))
			.containsExactly("On the promise assessment.");
		assertThat(bodies("COMPANY_ASSESSMENT", companyAssessment.getId()))
			.containsExactly("On the company assessment.");
		assertThat(development.getDescription()).isEqualTo("A delivery center was approved in Pune.");
	}

	@Test
	void overrideKeepsTheAiAssessmentAndTheHistory() throws Exception {
		Promise promise = promise("Hire 500 engineers by March 2027.");
		PromisePeriodAssessment assessment = assessment(promise, "Hiring is proceeding.");

		this.mockMvc
			.perform(post("/api/assessment-overrides").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(promiseOverride(assessment.getId(), "BEHIND", null, PRIVATE_NOTE)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("ANALYST"))
			.andExpect(jsonPath("$.author").value("demo"))
			.andExpect(jsonPath("$.progress").value("BEHIND"));
		this.mockMvc
			.perform(post("/api/assessment-overrides").with(user("ada"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(promiseOverride(assessment.getId(), null, "UNDETERMINED", "Ada records a different reading.")))
			.andExpect(status().isOk());

		this.mockMvc
			.perform(get("/api/assessment-overrides").with(user("ada"))
				.param("targetType", "PROMISE_ASSESSMENT")
				.param("targetId", assessment.getId().toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].author").value("demo"))
			.andExpect(jsonPath("$[0].note").value(PRIVATE_NOTE))
			.andExpect(jsonPath("$[1].author").value("ada"))
			.andExpect(jsonPath("$[1].outcome").value("UNDETERMINED"))
			.andExpect(jsonPath("$[0].source").value("ANALYST"));

		PromisePeriodAssessment stored = this.promiseAssessmentRepository.findById(assessment.getId()).orElseThrow();
		assertThat(stored.getExplanation()).isEqualTo("Hiring is proceeding.");
		assertThat(stored.getStatus()).isEqualTo("ON_TRACK");
		assertThat(stored.getOutcome()).isEqualTo("UNDETERMINED");
	}

	@Test
	void companyOverrideStaysOffTheAiSummary() throws Exception {
		CompanyAssessment assessment = this.companyAssessmentRepository.save(new CompanyAssessment(this.company,
				"QUARTERLY", LocalDate.of(2103, 1, 1), LocalDate.of(2103, 3, 31), Instant.parse("2103-04-01T00:00:00Z"),
				1, "Delivery capacity is expanding.", "DRAFT"));

		this.mockMvc
			.perform(post("/api/assessment-overrides").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"targetType":"COMPANY_ASSESSMENT","targetId":"%s","summary":"The analyst reads capacity as flat."}
						""".formatted(assessment.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.summary").value("The analyst reads capacity as flat."))
			.andExpect(jsonPath("$.source").value("ANALYST"));

		assertThat(this.companyAssessmentRepository.findById(assessment.getId()).orElseThrow().getSummary())
			.isEqualTo("Delivery capacity is expanding.");
	}

	@Test
	void newAiVersionDoesNotCarryTheOverride() throws Exception {
		StatementReference evidence = statement("Only 200 engineers have been hired.");
		Promise promise = promise("Hire 500 engineers by March 2027.");
		this.promiseEventRepository.save(new PromiseEvent(promise, "CREATED", null, promise.getStatement(), null,
				Instant.parse("2103-01-01T00:00:00Z")));
		ProgressObservation observation = new ProgressObservation(promise, Instant.parse("2103-02-01T00:00:00Z"),
				evidence.getExactText(), new BigDecimal("40.00"));
		observation.getStatements().add(evidence);
		this.progressObservationRepository.save(observation);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn(
				judgement("ON_TRACK", evidence.getId(), "Hiring is proceeding."),
				judgement("BEHIND", evidence.getId(), "Hiring has slowed."));
		ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

		this.promiseAssessmentService.assessQuarter(this.company.getId(), 2103, 1, UUID.randomUUID());
		PromisePeriodAssessment first = this.promiseAssessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId())
			.get(0);
		postFeedback("PROMISE_ASSESSMENT", first.getId(), "DISAGREEMENT", PRIVATE_FEEDBACK);
		this.mockMvc
			.perform(post("/api/assessment-overrides").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(promiseOverride(first.getId(), "BEHIND", "MISSED", PRIVATE_NOTE)))
			.andExpect(status().isOk());
		ProgressObservation later = new ProgressObservation(promise, Instant.parse("2103-03-01T00:00:00Z"),
				"Hiring has fallen further behind.", null);
		later.getStatements().add(evidence);
		this.progressObservationRepository.save(later);
		this.promiseAssessmentService.assessQuarter(this.company.getId(), 2103, 1, UUID.randomUUID());

		verify(this.claudeClient, times(2)).complete(anyString(), payload.capture());
		assertThat(payload.getAllValues().get(1)).doesNotContain(PRIVATE_NOTE).doesNotContain(PRIVATE_FEEDBACK);
		assertThat(this.promiseAssessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId()))
			.extracting(PromisePeriodAssessment::getVersion, PromisePeriodAssessment::getExplanation)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(1, "Hiring is proceeding."),
					org.assertj.core.groups.Tuple.tuple(2, "Hiring has slowed."));
		PromisePeriodAssessment second = this.promiseAssessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId())
			.get(1);
		this.mockMvc
			.perform(get("/api/assessment-overrides").with(user("demo"))
				.param("targetType", "PROMISE_ASSESSMENT")
				.param("targetId", first.getId().toString()))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].note").value(PRIVATE_NOTE));
		this.mockMvc
			.perform(get("/api/assessment-overrides").with(user("demo"))
				.param("targetType", "PROMISE_ASSESSMENT")
				.param("targetId", second.getId().toString()))
			.andExpect(jsonPath("$").isEmpty());
		assertThat(second.getStatus()).isEqualTo("BEHIND");
		assertThat(second.getExplanation()).isEqualTo("Hiring has slowed.");
	}

	@Test
	void missingRecordAndAnonymousRequestsAreRejected() throws Exception {
		this.mockMvc
			.perform(post("/api/feedback").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(feedback("PROMISE", UUID.randomUUID(), "DISAGREEMENT", "Missing promise.")))
			.andExpect(status().isNotFound());
		this.mockMvc.perform(get("/api/feedback").param("entityType", "PROMISE").param("entityId", UUID.randomUUID().toString()))
			.andExpect(status().isUnauthorized());
		this.mockMvc.perform(get("/api/assessment-overrides").param("targetType", "PROMISE_ASSESSMENT").param("targetId",
				UUID.randomUUID().toString()))
			.andExpect(status().isUnauthorized());
	}

	private void postFeedback(String entityType, UUID entityId, String feedbackType, String body) throws Exception {
		this.mockMvc
			.perform(post("/api/feedback").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(feedback(entityType, entityId, feedbackType, body)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("ANALYST"));
	}

	private java.util.List<String> bodies(String entityType, UUID entityId) throws Exception {
		MvcResult result = this.mockMvc
			.perform(get("/api/feedback").with(user("demo")).param("entityType", entityType).param("entityId",
					entityId.toString()))
			.andExpect(status().isOk())
			.andReturn();
		return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$[*].body");
	}

	private Promise promise(String statement) {
		return this.promiseRepository.save(new Promise(this.transcript, statement, PromiseImportance.HIGH));
	}

	private PromisePeriodAssessment assessment(Promise promise, String explanation) {
		return this.promiseAssessmentRepository.save(new PromisePeriodAssessment(promise, LocalDate.of(2103, 1, 1),
				LocalDate.of(2103, 3, 31), "ON_TRACK", explanation, 1, Instant.parse("2103-04-01T00:00:00Z")));
	}

	private StatementReference statement(String quote) {
		StatementReference reference = new StatementReference(this.transcript, quote, 2103, 1);
		reference.setAttribution("REPORTED");
		reference.getCategories().add("PROMISE_PROGRESS");
		return this.statementReferenceRepository.save(reference);
	}

	private static String feedback(String entityType, UUID entityId, String feedbackType, String body) {
		return """
				{"entityType":"%s","entityId":"%s","feedbackType":"%s","body":"%s"}
				""".formatted(entityType, entityId, feedbackType, body);
	}

	private static String promiseOverride(UUID assessmentId, String progress, String outcome, String note) {
		return """
				{"targetType":"PROMISE_ASSESSMENT","targetId":"%s","progress":%s,"outcome":%s,"note":"%s"}
				""".formatted(assessmentId, json(progress), json(outcome), note);
	}

	private static String judgement(String progress, UUID statementId, String explanation) {
		return """
				{"progress":"%s","outcome":"UNDETERMINED","statementReferenceIds":["%s"],"explanation":"%s","interpretation":null,"attribution":"EVIDENCE","confidence":null,"uncertainty":"The quarter does not show a final result."}
				""".formatted(progress, statementId, explanation);
	}

	private static String json(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

}
