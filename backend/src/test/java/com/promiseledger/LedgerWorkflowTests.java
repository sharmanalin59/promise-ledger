package com.promiseledger;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.assessment.PromisePeriodAssessment;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ExtractionStatus;
import com.promiseledger.transcript.TranscriptRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "llm.provider=claude", "embeddings.enabled=false" })
@AutoConfigureMockMvc
class LedgerWorkflowTests {

	private static final int YEAR = 2096;

	private static final String Q1 = """
			The board approved a new delivery center in Pune.
			We plan to hire 500 engineers by March 2027.
			""";

	private static final String Q2 = """
			We reaffirm the plan to hire 500 engineers by March 2027.
			We are revising the hiring plan to 400 engineers by March 2027.
			500 engineers are halfway complete.
			The Pune center opened this month.
			""";

	private static final String ID_AFTER = "\"%s\":\"([0-9a-fA-F-]{36})\"";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
	private DevelopmentUpdateRepository developmentUpdateRepository;

	@Autowired
	private PromisePeriodAssessmentRepository promiseAssessmentRepository;

	@Autowired
	private CompanyAssessmentRepository companyAssessmentRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	@BeforeEach
	void stubProvider() {
		when(this.claudeClient.isConfigured()).thenReturn(true);
		when(this.claudeClient.providerName()).thenReturn("claude");
		when(this.claudeClient.modelName()).thenReturn("stub");
	}

	@AfterEach
	void deleteRows() {
		this.jdbcTemplate.update("DELETE FROM promise_development_supports");
		this.jdbcTemplate.update("DELETE FROM promise_relationship_statements");
		this.jdbcTemplate.update("DELETE FROM promise_relationships");
		this.jdbcTemplate.update("DELETE FROM company_assessment_inputs");
		this.jdbcTemplate.update("DELETE FROM company_assessments");
		this.jdbcTemplate.update("DELETE FROM development_reconciliations");
		this.jdbcTemplate.update("DELETE FROM company_development_update_statements");
		this.jdbcTemplate.update("DELETE FROM promise_developments");
		this.jdbcTemplate.update("DELETE FROM company_development_updates");
		this.jdbcTemplate.update("DELETE FROM company_developments");
		this.jdbcTemplate.update("DELETE FROM promise_reconciliations");
		this.jdbcTemplate.update("DELETE FROM promise_embeddings");
		this.jdbcTemplate.update("DELETE FROM promise_assessment_statements");
		this.jdbcTemplate.update("DELETE FROM promise_assessments");
		this.jdbcTemplate.update("DELETE FROM promise_event_statements");
		this.jdbcTemplate.update("DELETE FROM promise_events");
		this.jdbcTemplate.update("DELETE FROM promise_progress_statements");
		this.jdbcTemplate.update("DELETE FROM promise_progress");
		this.jdbcTemplate.update("DELETE FROM statement_reference_categories");
		this.jdbcTemplate.update("DELETE FROM statement_references");
		this.jdbcTemplate.update("DELETE FROM evidence");
		this.jdbcTemplate.update("DELETE FROM promises");
		this.jdbcTemplate.update("DELETE FROM extraction_runs WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = " + YEAR + ")");
		this.jdbcTemplate.update("DELETE FROM transcripts WHERE fiscal_year = " + YEAR);
	}

	@Test
	void twoQuartersKeepProvenanceAndDoNotDuplicateOnRetry() throws Exception {
		assertThat(this.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector'",
				Integer.class)).isEqualTo(1);
		when(this.claudeClient.complete(anyString(), anyString())).thenAnswer((invocation) -> answer(
				invocation.getArgument(0), invocation.getArgument(1)));

		UUID first = submit("COFORGE", 1, Q1);
		extract(first);
		UUID second = submit("COFORGE", 2, Q2);
		extract(second);

		Promise promise = this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(first).get(0);
		assertThat(this.promiseEventRepository.findByPromiseId(promise.getId()))
			.extracting("eventType")
			.contains("CREATED", "REAFFIRMED", "REVISED");
		assertThat(this.progressObservationRepository.findByPromiseId(promise.getId())).hasSize(1);
		assertThat(this.statementReferenceRepository.findAll())
			.filteredOn((reference) -> reference.getFiscalYear() == YEAR)
			.allSatisfy((reference) -> {
				assertThat(reference.getExactText()).isNotBlank();
				assertThat(reference.getSourceDocument().getId()).isIn(first, second);
				assertThat(reference.getFiscalQuarter()).isIn(1, 2);
			});

		CompanyDevelopment development = this.developmentRepository.findAll()
			.stream()
			.filter((item) -> item.getDescription().contains("Pune"))
			.findFirst()
			.orElseThrow();
		assertThat(development.getStatus()).isNotEqualTo("RESOLVED");
		assertThat(this.developmentUpdateRepository.findByDevelopmentIdOrderByReportedAtAsc(development.getId()))
			.hasSize(2);

		assertThat(this.promiseAssessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId()))
			.extracting(PromisePeriodAssessment::getPeriodStart, PromisePeriodAssessment::getStatus,
					PromisePeriodAssessment::getOutcome)
			.containsExactlyInAnyOrder(
					org.assertj.core.groups.Tuple.tuple(java.time.LocalDate.of(YEAR, 1, 1), "INSUFFICIENT_EVIDENCE",
							"UNDETERMINED"),
					org.assertj.core.groups.Tuple.tuple(java.time.LocalDate.of(YEAR, 4, 1), "BEHIND", "UNDETERMINED"));
		assertThat(this.companyAssessmentRepository.findAll())
			.filteredOn((assessment) -> assessment.getPeriodStart().getYear() == YEAR)
			.hasSize(2)
			.allSatisfy((assessment) -> {
				assertThat(assessment.getAssessmentType()).isEqualTo("QUARTERLY");
				assertThat(assessment.getSummary()).doesNotContain("Pune").doesNotContain("halfway");
			});

		int promises = this.promiseRepository.findAll().size();
		int developments = this.developmentRepository.findAll().size();
		int assessments = this.promiseAssessmentRepository.findAll().size();
		this.mockMvc.perform(post("/api/transcripts/{id}/extract", first).with(user("demo")).with(csrf()))
			.andExpect(status().isConflict());
		this.mockMvc.perform(post("/api/transcripts").with(user("demo")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(transcript("COFORGE", 1, Q1)))
			.andExpect(status().isConflict());
		assertThat(this.promiseRepository.findAll()).hasSize(promises);
		assertThat(this.developmentRepository.findAll()).hasSize(developments);
		assertThat(this.promiseAssessmentRepository.findAll()).hasSize(assessments);
		assertThat(this.transcriptRepository.findAll())
			.filteredOn((transcript) -> transcript.getFiscalYear() == YEAR)
			.hasSize(2);
	}

	@Test
	void failedExtractionCanBeRetriedWithoutASecondPromise() throws Exception {
		AtomicBoolean failed = new AtomicBoolean();
		when(this.claudeClient.complete(anyString(), anyString())).thenAnswer((invocation) -> {
			String system = invocation.getArgument(0);
			String userMessage = invocation.getArgument(1);
			if (system.startsWith("You extract") && failed.compareAndSet(false, true)) {
				throw new ClaudeException("Claude API returned HTTP 529.");
			}
			return answer(system, userMessage);
		});

		UUID transcriptId = submit("LTIM", 3, "We plan to open one office in Pune.");
		this.mockMvc.perform(post("/api/transcripts/{id}/extract", transcriptId).with(user("demo")).with(csrf()))
			.andExpect(status().isBadGateway());
		assertThat(this.transcriptRepository.findById(transcriptId).orElseThrow().getExtractionStatus())
			.isEqualTo(ExtractionStatus.FAILED);
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(transcriptId)).isEmpty();

		extract(transcriptId);

		assertThat(this.transcriptRepository.findById(transcriptId).orElseThrow().getExtractionStatus())
			.isEqualTo(ExtractionStatus.EXTRACTED);
		assertThat(this.promiseRepository.findAll())
			.filteredOn((promise) -> promise.getStatement().contains("office"))
			.hasSize(1);
		extractConflict(transcriptId);
		assertThat(this.promiseRepository.findAll())
			.filteredOn((promise) -> promise.getStatement().contains("office"))
			.hasSize(1);
	}

	private void extract(UUID transcriptId) throws Exception {
		this.mockMvc.perform(post("/api/transcripts/{id}/extract", transcriptId).with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
	}

	private void extractConflict(UUID transcriptId) throws Exception {
		this.mockMvc.perform(post("/api/transcripts/{id}/extract", transcriptId).with(user("demo")).with(csrf()))
			.andExpect(status().isConflict());
	}

	private UUID submit(String ticker, int quarter, String text) throws Exception {
		MvcResult result = this.mockMvc.perform(post("/api/transcripts").with(user("demo")).with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(transcript(ticker, quarter, text)))
			.andExpect(status().isCreated())
			.andReturn();
		String id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		return UUID.fromString(id);
	}

	private static String transcript(String ticker, int quarter, String text) {
		return """
				{"companyTicker":"%s","fiscalYear":%d,"fiscalQuarter":%d,"text":%s}
				""".formatted(ticker, YEAR, quarter, json(text.replace("\n", " ")));
	}

	private static String answer(String system, String userMessage) {
		if (system.startsWith("You extract management promises")) {
			if (userMessage.contains("reaffirm")) {
				return extraction(statement("We reaffirm the plan to hire 500 engineers by March 2027.", "PROMISE_REAFFIRMED"),
						statement("We are revising the hiring plan to 400 engineers by March 2027.", "PROMISE_REVISED"),
						statement("500 engineers are halfway complete.", "PROMISE_PROGRESS"),
						statement("The Pune center opened this month.", "DEVELOPMENT_UPDATE"));
			}
			if (userMessage.contains("one office")) {
				return extraction(statement("We plan to open one office in Pune.", "PROMISE_NEW"));
			}
			return extraction(statement("We plan to hire 500 engineers by March 2027.", "PROMISE_NEW"),
					statement("The board approved a new delivery center in Pune.", "DEVELOPMENT"));
		}
		if (system.startsWith("You reconcile one new statement with candidate promises")) {
			String statementId = id(userMessage, "statementReferenceId");
			String promiseId = id(userMessage, "promiseId");
			if (userMessage.contains("halfway")) {
				return promiseDecision("PROGRESS_UPDATE", promiseId, statementId, null);
			}
			if (userMessage.contains("revising")) {
				return promiseDecision("REVISED_PROMISE", promiseId, statementId, "Hire 400 engineers by March 2027.");
			}
			if (userMessage.contains("reaffirm")) {
				return promiseDecision("SAME_PROMISE_OR_REAFFIRMATION", promiseId, statementId, null);
			}
			return promiseDecision("NEW_PROMISE", null, statementId, null);
		}
		if (system.startsWith("You relate two promises")) {
			return "{\"relationships\":[]}";
		}
		if (system.startsWith("You reconcile one statement with company developments")) {
			String statementId = id(userMessage, "statementReferenceId");
			if (userMessage.contains("opened this month")) {
				return developmentDecision("UPDATE", id(userMessage, "developmentId"), statementId, null, null);
			}
			return developmentDecision("NEW_DEVELOPMENT", null, statementId, "OPERATIONAL", "ONGOING");
		}
		if (system.startsWith("You assess one promise")) {
			String evidenceId = evidenceId(userMessage);
			if (evidenceId == null) {
				return """
						{"progress":"INSUFFICIENT_EVIDENCE","outcome":"UNDETERMINED","statementReferenceIds":[],"explanation":"No progress evidence is recorded for this quarter.","interpretation":null,"attribution":null,"confidence":null,"uncertainty":"A missing update is not treated as a miss."}
						""";
			}
			return """
					{"progress":"BEHIND","outcome":"UNDETERMINED","statementReferenceIds":["%s"],"explanation":"Hiring progress is recorded for the quarter.","interpretation":null,"attribution":"EVIDENCE","confidence":null,"uncertainty":"The quarter does not close the plan."}
					""".formatted(evidenceId);
		}
		if (system.startsWith("You write one quarterly company assessment")) {
			String statementId = id(userMessage, "statementReferenceId");
			String summary = userMessage.contains("previousQuarterlyAssessment")
					? "Hiring progress was reported and the center remains open."
					: "A delivery center remains an open company development.";
			String cited = statementId == null ? "[]" : "[\"" + statementId + "\"]";
			return """
					{"summary":"%s","businessDirection":null,"keyChanges":null,"inferredMeaning":null,"risks":null,"opportunities":null,"statementReferenceIds":%s}
					""".formatted(summary, cited);
		}
		throw new IllegalStateException("Unexpected model prompt.");
	}

	private static String extraction(String... statements) {
		return "{\"promises\":[],\"statements\":[" + String.join(",", statements) + "]}";
	}

	private static String statement(String quote, String category) {
		return """
				{"exactQuote":%s,"speaker":null,"speakerRole":null,"sourceLocation":null,"categories":["%s"],"attribution":"REPORTED","interpretation":null,"confidence":null}
				""".formatted(json(quote), category);
	}

	private static String promiseDecision(String outcome, String promiseId, String statementId, String newTerms) {
		return """
				{"outcome":"%s","promiseId":%s,"statementReferenceIds":["%s"],"newTerms":%s,"reason":"Checked."}
				""".formatted(outcome, promiseId == null ? "null" : "\"" + promiseId + "\"", statementId,
				newTerms == null ? "null" : json(newTerms));
	}

	private static String developmentDecision(String outcome, String developmentId, String statementId, String type,
			String status) {
		return """
				{"outcome":"%s","developmentId":%s,"statementReferenceIds":["%s"],"developmentType":%s,"status":%s,"impactDirection":null,"impactAreas":[],"attribution":"REPORTED","promiseId":null,"relationshipType":null,"relationshipAttribution":null,"reason":"Checked."}
				""".formatted(outcome, developmentId == null ? "null" : "\"" + developmentId + "\"", statementId,
				type == null ? "null" : "\"" + type + "\"", status == null ? "null" : "\"" + status + "\"");
	}

	private static String evidenceId(String json) {
		Matcher matcher = Pattern.compile("\"evidenceStatementIds\":\\[\"([0-9a-fA-F-]{36})\"").matcher(json);
		return matcher.find() ? matcher.group(1) : null;
	}

	private static String id(String json, String field) {
		Matcher matcher = Pattern.compile(ID_AFTER.formatted(field)).matcher(json);
		return matcher.find() ? matcher.group(1) : null;
	}

	private static String json(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

}
