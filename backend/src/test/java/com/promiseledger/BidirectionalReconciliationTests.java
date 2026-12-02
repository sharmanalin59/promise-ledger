package com.promiseledger;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.ProgressObservationRepository;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "llm.provider=claude", "embeddings.enabled=false" })
@AutoConfigureMockMvc
class BidirectionalReconciliationTests {

	private static final int YEAR = 2094;

	private static final String ID_AFTER = "\"%s\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"";

	private static final String Q2_PROGRESS = "500 engineers remain unfinished.";

	private static final String Q1_PROMISE = "We plan to hire 500 engineers by March 2027.";

	private static final String Q2_CENTER = "The board approved a new delivery center in Pune.";

	private static final String Q1_OFFICE = "We plan to open one office.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private ProgressObservationRepository observationRepository;

	@Autowired
	private CompanyAssessmentRepository companyAssessmentRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	@BeforeEach
	void stubProvider() {
		when(this.claudeClient.isConfigured()).thenReturn(true);
		when(this.claudeClient.providerName()).thenReturn("claude");
		when(this.claudeClient.modelName()).thenReturn("stub");
		when(this.claudeClient.complete(anyString(), anyString()))
			.thenAnswer((invocation) -> answer(invocation.getArgument(0), invocation.getArgument(1)));
	}

	@AfterEach
	void deleteRows() {
		this.jdbcTemplate.update("""
				DELETE FROM reconciliation_run_scans WHERE run_id IN
				(SELECT id FROM reconciliation_runs WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM reconciliation_runs WHERE fiscal_year = ?", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM company_assessment_inputs WHERE company_assessment_id IN
				(SELECT id FROM company_assessments WHERE EXTRACT(YEAR FROM period_start) = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM company_assessments WHERE EXTRACT(YEAR FROM period_start) = ?", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM development_reconciliations WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM company_development_update_statements WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_developments WHERE development_id IN
				(SELECT id FROM company_developments WHERE EXTRACT(YEAR FROM first_reported_date) = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM company_development_updates WHERE development_id IN
				(SELECT id FROM company_developments WHERE EXTRACT(YEAR FROM first_reported_date) = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM company_developments WHERE EXTRACT(YEAR FROM first_reported_date) = ?",
				YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_reconciliations WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_embeddings WHERE promise_id IN
				(SELECT id FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?))
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_assessment_statements WHERE promise_assessment_id IN
				(SELECT id FROM promise_assessments WHERE EXTRACT(YEAR FROM period_start) = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM promise_assessments WHERE EXTRACT(YEAR FROM period_start) = ?", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_event_statements WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_events WHERE promise_id IN
				(SELECT id FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?))
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_progress_statements WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_progress WHERE promise_id IN
				(SELECT id FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?))
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_development_supports WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_relationship_statements WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promise_relationships WHERE from_promise_id IN
				(SELECT id FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?))
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM statement_reference_categories WHERE statement_reference_id IN
				(SELECT id FROM statement_references WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM statement_references WHERE fiscal_year = ?", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM evidence WHERE promise_id IN
				(SELECT id FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?))
				""", YEAR);
		this.jdbcTemplate.update("""
				DELETE FROM promises WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?)
				""", YEAR);
		this.jdbcTemplate.update("DELETE FROM extraction_runs WHERE transcript_id IN (SELECT id FROM transcripts WHERE fiscal_year = ?)", YEAR);
		this.jdbcTemplate.update("DELETE FROM transcripts WHERE fiscal_year = ?", YEAR);
	}

	@Test
	void lateOlderTranscriptLinksLaterCommentaryAndRegeneratesOnlyThatQuarter() throws Exception {
		UUID later = submit(2, Q2_PROGRESS);
		extract(later);
		UUID earlier = submit(1, Q1_PROMISE);
		extract(earlier);

		UUID companyId = this.companyRepository.findByTicker("PERSISTENT").orElseThrow().getId();
		assertThat(this.promiseRepository.findByTranscriptCompanyId(companyId)).hasSize(1);
		assertThat(this.observationRepository.findAll())
			.filteredOn((observation) -> observation.getSummary().equals(Q2_PROGRESS))
			.hasSize(1);
		assertThat(this.companyAssessmentRepository.findByCompany_IdAndAssessmentType(companyId, "QUARTERLY"))
			.filteredOn((assessment) -> assessment.getPeriodStart().getYear() == YEAR
					&& assessment.getPeriodStart().getMonthValue() == 4)
			.extracting("version", "regenerationReason")
			.containsExactlyInAnyOrder(
					org.assertj.core.groups.Tuple.tuple(1, "Generated from FY2094 Q2 transcript."),
					org.assertj.core.groups.Tuple.tuple(2,
							"Regenerated because a newly uploaded FY2094 Q1 transcript revealed evidence relevant to this assessment."));

		this.mockMvc.perform(post("/api/transcripts/" + earlier + "/reconcile").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
		this.mockMvc.perform(post("/api/transcripts/" + earlier + "/reconcile").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
		assertThat(this.observationRepository.findAll())
			.filteredOn((observation) -> observation.getSummary().equals(Q2_PROGRESS))
			.hasSize(1);

		MvcResult runs = this.mockMvc
			.perform(get("/api/transcripts/" + earlier + "/reconciliation-runs").with(user("demo")))
			.andExpect(status().isOk())
			.andReturn();
		String body = runs.getResponse().getContentAsString();
		assertThat(body).contains("FORWARD");
		assertThat(body).contains("COMPLETED");
		assertThat(body).contains(later.toString());
	}

	@Test
	void unrelatedLaterDevelopmentDoesNotRegenerateThatQuarter() throws Exception {
		UUID later = submit(2, Q2_CENTER);
		extract(later);
		UUID earlier = submit(1, Q1_OFFICE);
		extract(earlier);

		UUID companyId = this.companyRepository.findByTicker("PERSISTENT").orElseThrow().getId();
		assertThat(this.companyAssessmentRepository.findByCompany_IdAndAssessmentType(companyId, "QUARTERLY"))
			.filteredOn((assessment) -> assessment.getPeriodStart().getYear() == YEAR
					&& assessment.getPeriodStart().getMonthValue() == 4)
			.hasSize(1)
			.extracting("version")
			.containsExactly(1);
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(earlier)).hasSize(1);
		this.mockMvc.perform(get("/api/companies/" + companyId + "/quarters/" + YEAR + "/2").with(user("demo")))
			.andExpect(status().isOk());
	}

	@Test
	void uncertainDecisionIsStoredAndRetryDoesNotDuplicateIt() throws Exception {
		UUID transcriptId = submit(3, "The hiring outlook is uncertain for now.");
		extract(transcriptId);
		MvcResult runs = this.mockMvc
			.perform(get("/api/transcripts/" + transcriptId + "/reconciliation-runs").with(user("demo")))
			.andExpect(status().isOk())
			.andReturn();
		assertThat(runs.getResponse().getContentAsString()).contains("REVIEW_REQUIRED");
		this.mockMvc.perform(post("/api/transcripts/" + transcriptId + "/reconcile").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(transcriptId)).isEmpty();
	}

	@Test
	void failedPassCanBeRetriedWithoutDuplicatingThePromise() throws Exception {
		AtomicBoolean failed = new AtomicBoolean(false);
		doAnswer((invocation) -> {
			String system = invocation.getArgument(0);
			if (system.startsWith("You reconcile one new statement with candidate promises")
					&& failed.compareAndSet(false, true)) {
				throw new ClaudeException("Claude API returned HTTP 529.");
			}
			return answer(system, invocation.getArgument(1));
		}).when(this.claudeClient).complete(anyString(), anyString());
		UUID transcriptId = submit(4, "We plan to add 500 engineers next year.");
		extract(transcriptId);
		MvcResult failedRun = this.mockMvc
			.perform(get("/api/transcripts/" + transcriptId + "/reconciliation-runs").with(user("demo")))
			.andExpect(status().isOk())
			.andReturn();
		assertThat(failedRun.getResponse().getContentAsString()).contains("FAILED");
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(transcriptId)).isEmpty();

		this.mockMvc.perform(post("/api/transcripts/" + transcriptId + "/reconcile").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(transcriptId)).hasSize(1);
		this.mockMvc.perform(post("/api/transcripts/" + transcriptId + "/reconcile").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
		assertThat(this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(transcriptId)).hasSize(1);
	}

	private void extract(UUID transcriptId) throws Exception {
		this.mockMvc.perform(post("/api/transcripts/" + transcriptId + "/extract").with(user("demo")).with(csrf()))
			.andExpect(status().isOk());
	}

	private UUID submit(int quarter, String text) throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/transcripts").with(user("demo")).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"companyTicker":"PERSISTENT","fiscalYear":%d,"fiscalQuarter":%d,"text":%s}
						""".formatted(YEAR, quarter, json(text))))
			.andExpect(status().isCreated())
			.andReturn();
		return UUID.fromString(com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
	}

	private static String answer(String system, String userMessage) {
		if (system.startsWith("You extract management promises")) {
			if (userMessage.contains(Q2_PROGRESS)) {
				return extraction(statement(Q2_PROGRESS, "PROMISE_PROGRESS"));
			}
			if (userMessage.contains(Q1_PROMISE)) {
				return extraction(statement(Q1_PROMISE, "PROMISE_NEW"));
			}
			if (userMessage.contains(Q2_CENTER)) {
				return extraction(statement(Q2_CENTER, "DEVELOPMENT"));
			}
			if (userMessage.contains(Q1_OFFICE)) {
				return extraction(statement(Q1_OFFICE, "PROMISE_NEW"));
			}
			if (userMessage.contains("uncertain")) {
				return extraction(statement("The hiring outlook is uncertain for now.", "PROMISE_PROGRESS"));
			}
			if (userMessage.contains("add 500")) {
				return extraction(statement("We plan to add 500 engineers next year.", "PROMISE_NEW"));
			}
		}
		if (system.startsWith("You reconcile one new statement with candidate promises")) {
			String statementId = id(userMessage, "statementReferenceId");
			String promiseId = id(userMessage, "promiseId");
			if (userMessage.contains("unfinished") && promiseId != null) {
				return promiseDecision("PROGRESS_UPDATE", promiseId, statementId);
			}
			if (userMessage.contains("unfinished") || userMessage.contains("uncertain")) {
				return promiseDecision(userMessage.contains("uncertain") ? "REVIEW_REQUIRED" : "UNRELATED", null,
						statementId);
			}
			return promiseDecision("NEW_PROMISE", null, statementId);
		}
		if (system.startsWith("You relate two promises")) {
			return "{\"relationships\":[]}";
		}
		if (system.startsWith("You reconcile one statement with company developments")) {
			String statementId = id(userMessage, "statementReferenceId");
			if (userMessage.contains("delivery center")) {
				return developmentDecision("NEW_DEVELOPMENT", statementId);
			}
			return developmentDecision("UNRELATED", statementId);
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
			String cited = statementId == null ? "[]" : "[\"" + statementId + "\"]";
			String summary = userMessage.contains("2094-04-01")
					? "Later commentary is now tied to the hiring plan."
					: "The opening quarter records an open company matter.";
			return """
					{"summary":"%s","businessDirection":null,"keyChanges":null,"inferredMeaning":null,"risks":null,"opportunities":null,"statementReferenceIds":%s}
					""".formatted(summary, cited);
		}
		throw new IllegalStateException("Unexpected model prompt: " + system.substring(0, Math.min(80, system.length())));
	}

	private static String extraction(String... statements) {
		return "{\"promises\":[],\"statements\":[" + String.join(",", statements) + "]}";
	}

	private static String statement(String quote, String category) {
		return """
				{"exactQuote":%s,"speaker":"CFO","speakerRole":"CFO","sourceLocation":"prepared remarks","categories":["%s"],"attribution":"REPORTED","interpretation":null,"confidence":null}
				""".formatted(json(quote), category);
	}

	private static String promiseDecision(String outcome, String promiseId, String statementId) {
		return """
				{"outcome":"%s","promiseId":%s,"statementReferenceIds":["%s"],"newTerms":null,"reason":"Checked."}
				""".formatted(outcome, promiseId == null ? "null" : "\"" + promiseId + "\"", statementId);
	}

	private static String developmentDecision(String outcome, String statementId) {
		String type = "NEW_DEVELOPMENT".equals(outcome) ? "\"OPERATIONAL\"" : "null";
		String status = "NEW_DEVELOPMENT".equals(outcome) ? "\"ONGOING\"" : "null";
		return """
				{"outcome":"%s","developmentId":null,"statementReferenceIds":["%s"],"developmentType":%s,"status":%s,"impactDirection":null,"impactAreas":[],"attribution":"REPORTED","promiseId":null,"relationshipType":null,"relationshipAttribution":null,"reason":"Checked."}
				""".formatted(outcome, statementId, type, status);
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
