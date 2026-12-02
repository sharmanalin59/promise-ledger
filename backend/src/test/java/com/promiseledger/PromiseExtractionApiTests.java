package com.promiseledger;

import java.util.List;
import java.util.UUID;

import com.promiseledger.company.CompanyRepository;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeException;
import com.promiseledger.extraction.ClaudeTimeoutException;
import com.promiseledger.extraction.PromiseExtractionService;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.PromiseStatus;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ExtractionStatus;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.slf4j.LoggerFactory;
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
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "llm.provider=claude")
@AutoConfigureMockMvc
class PromiseExtractionApiTests {

	private static final String TRANSCRIPT_TEXT = """
			Good morning, everyone. Revenue grew 12% this quarter.
			We expect revenue growth of 15% in FY27, driven by our automotive clients.
			We plan to hire 2,000 engineers
			by March 2027. We reaffirm our FY27 revenue growth outlook.
			We are revising the hiring plan to 1,500 engineers.
			Hiring is halfway complete.
			The board approved a new delivery center in Pune.
			The Pune center opened this month.
			Operating margin was 17% this quarter.
			We see demand improving next year.
			A slowdown in Europe could delay deals.
			The automotive pipeline is an opportunity.
			Clients are asking for more on-site work. Thank you.
			""";

	private static final String VALID_OUTPUT = """
			{"promises": [
			  {"statement": "Revenue will grow 15% in FY27.",
			   "sourceQuote": "We expect revenue growth of 15% in FY27, driven by our automotive clients.",
			   "category": "revenue", "importance": "HIGH", "timeframe": "FY27"},
			  {"statement": "The company will hire 2,000 engineers by March 2027.",
			   "sourceQuote": "we plan to hire 2,000 engineers by March 2027",
			   "category": "hiring", "importance": "MEDIUM", "timeframe": null}
			], "statements": []}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private ClaudeClient claudeClient;

	private UUID transcriptId;

	@BeforeEach
	void createTranscript() {
		given(this.claudeClient.isConfigured()).willReturn(true);
		Transcript transcript = new Transcript(this.companyRepository.findByTicker("KPITTECH").orElseThrow(), 2026, 2,
				TRANSCRIPT_TEXT);
		this.transcriptId = this.transcriptRepository.save(transcript).getId();
	}

	@AfterEach
	void deleteTestData() {
		this.jdbcTemplate.update("DELETE FROM extraction_runs");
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
		this.jdbcTemplate.update("DELETE FROM promise_event_statements");
		this.jdbcTemplate.update("DELETE FROM promise_progress_statements");
		this.jdbcTemplate.update("DELETE FROM promise_assessment_statements");
		this.jdbcTemplate.update("DELETE FROM company_development_update_statements");
		this.jdbcTemplate.update("DELETE FROM statement_reference_categories");
		this.jdbcTemplate.update("DELETE FROM statement_references");
		this.jdbcTemplate.update("DELETE FROM evidence");
		this.jdbcTemplate.update("DELETE FROM promises");
		this.jdbcTemplate.update("DELETE FROM transcripts");
	}

	@Test
	void savesValidatedPromisesAndReturnsThem() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn(VALID_OUTPUT);

		extract().andExpect(status().isOk())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.transcriptId").value(this.transcriptId.toString()))
			.andExpect(jsonPath("$.promiseCount").value(2))
			.andExpect(jsonPath("$.promises[0].id").isNotEmpty())
			.andExpect(jsonPath("$.promises[0].statement").value("Revenue will grow 15% in FY27."))
			.andExpect(jsonPath("$.promises[0].sourceQuote")
				.value("We expect revenue growth of 15% in FY27, driven by our automotive clients."))
			.andExpect(jsonPath("$.promises[0].category").value("revenue"))
			.andExpect(jsonPath("$.promises[0].importance").value("HIGH"))
			.andExpect(jsonPath("$.promises[0].timeframe").value("FY27"))
			.andExpect(jsonPath("$.promises[0].status").value("OPEN"))
			.andExpect(jsonPath("$.promises[1].importance").value("MEDIUM"))
			.andExpect(jsonPath("$.promises[1].timeframe").doesNotExist());

		verify(this.claudeClient).complete(contains("management promises"), contains(TRANSCRIPT_TEXT));
		List<Promise> saved = savedPromises();
		assertThat(saved).hasSize(2);
		assertThat(saved).extracting(Promise::getStatus).containsOnly(PromiseStatus.OPEN);
		assertThat(saved).extracting(Promise::getImportance)
			.containsExactlyInAnyOrder(PromiseImportance.HIGH, PromiseImportance.MEDIUM);
		assertThat(saved).extracting(Promise::getSourceQuote)
			.contains("we plan to hire 2,000 engineers by March 2027");
		assertThat(this.jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM extraction_runs WHERE transcript_id = ? AND status = 'SUCCESS'", Integer.class,
				this.transcriptId.toString())).isEqualTo(1);
	}

	@Test
	void acceptsJsonWrappedInMarkdownFence() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("```json\n" + VALID_OUTPUT + "\n```");

		extract().andExpect(status().isOk()).andExpect(jsonPath("$.promiseCount").value(2));
		assertThat(savedPromises()).hasSize(2);
	}

	@Test
	void emptyPromiseListIsASuccessfulExtractionWithNothingSaved() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("{\"promises\": [], \"statements\": []}");

		extract().andExpect(status().isOk())
			.andExpect(jsonPath("$.promiseCount").value(0))
			.andExpect(jsonPath("$.promises", hasSize(0)));
		assertThat(savedPromises()).isEmpty();
		assertThat(this.transcriptRepository.findById(this.transcriptId).orElseThrow().getExtractionStatus())
			.isEqualTo(ExtractionStatus.EXTRACTED);

		this.mockMvc.perform(get("/api/transcripts/{id}", this.transcriptId).with(user("demo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.extractionStatus").value("EXTRACTED"))
			.andExpect(jsonPath("$.promises", hasSize(0)));
	}

	@Test
	void rejectsEmptyOutput() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("   ");

		expectFailure(502, "Claude returned an empty response. No promises were saved.");
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("{\"promises\": [{\"statement\": ");

		expectFailure(502, "Claude returned malformed JSON. No promises were saved.");
		Transcript stored = this.transcriptRepository.findById(this.transcriptId).orElseThrow();
		assertThat(stored.getExtractionStatus()).isEqualTo(ExtractionStatus.FAILED);
		assertThat(stored.getExtractionError()).contains("malformed JSON");
		assertThat(savedPromises()).isEmpty();
	}

	@Test
	void rejectsOutputWithoutPromisesList() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("{\"items\": []}");

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors", hasSize(2)))
			.andExpect(jsonPath("$.errors[0]").value("promises: is required"))
			.andExpect(jsonPath("$.errors[1]").value("statements: is required"));
	}

	@Test
	void rejectsWholeOutputWhenAnyPromiseHasInvalidFields() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Revenue will grow 15% in FY27.",
				   "sourceQuote": "We expect revenue growth of 15% in FY27", "importance": "HIGH"},
				  {"statement": " ", "sourceQuote": "We plan to hire 2,000 engineers", "importance": "CRITICAL",
				   "category": "LONG_CATEGORY"}
				], "statements": []}
				""".replace("LONG_CATEGORY", "x".repeat(101)));

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors", hasSize(3)))
			.andExpect(jsonPath("$.errors[0]").value("promises[1].category: must be at most 100 characters"))
			.andExpect(jsonPath("$.errors[1]").value("promises[1].importance: must be HIGH, MEDIUM, or LOW"))
			.andExpect(jsonPath("$.errors[2]").value("promises[1].statement: is required"));
	}

	@Test
	void rejectsQuotesThatAreNotInTheTranscript() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Revenue will grow 15% in FY27.",
				   "sourceQuote": "We expect revenue growth of 15% in FY27", "importance": "HIGH"},
				  {"statement": "Margins will reach 20%.",
				   "sourceQuote": "We will reach a 20% operating margin next year.", "importance": "HIGH"}
				], "statements": []}
				""");

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0]").value("promises[1].sourceQuote: was not found in the transcript"));
	}

	@Test
	void acceptsAQuoteInterruptedByARepeatedPdfRunningHeader() throws Exception {
		String banner = "\nCoforge Limited\nOctober 23, 2026\n";
		String text = """
				At the end of H1, we are at FCF to PAT""" + banner + """
				Page 10 of 23
				conversion of 92%. We remain confident of delivering FCF to PAT guidance of 100% for FY2027.
				""" + banner + """
				Page 11 of 23
				The order book grew.
				""" + banner + """
				Page 12 of 23
				Margins held.
				""";
		this.jdbcTemplate.update("UPDATE transcripts SET text = ? WHERE id = ?", text, this.transcriptId.toString());
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Coforge remains confident of 100% FCF to PAT for FY2027.",
				   "sourceQuote": "At the end of H1, we are at FCF to PAT conversion of 92%. We remain confident of delivering FCF to PAT guidance of 100% for FY2027.",
				   "importance": "HIGH"}
				], "statements": [
				  {"exactQuote": "At the end of H1, we are at FCF to PAT conversion of 92%.",
				   "categories": ["FINANCIAL_FACT"], "attribution": "REPORTED"}
				]}
				""");

		extract().andExpect(status().isOk())
			.andExpect(jsonPath("$.promiseCount").value(1))
			.andExpect(jsonPath("$.statementCount").value(1));
		assertThat(savedPromises()).singleElement()
			.satisfies((promise) -> assertThat(promise.getSourceQuote()).contains("conversion of 92%"));
		assertThat(savedStatements()).singleElement()
			.satisfies((reference) -> assertThat(reference.getExactText()).contains("FCF to PAT conversion of 92%"));
	}

	@Test
	void stillRejectsAQuoteThatSkipsSpokenWordsAroundARunningHeader() throws Exception {
		String banner = "\nCoforge Limited\nOctober 23, 2026\n";
		String text = """
				At the end of H1, we are at FCF to PAT""" + banner + """
				Page 10 of 23
				conversion of 92%.
				""" + banner + "Page 11 of 23\nNext.\n" + banner + "Page 12 of 23\nDone.\n";
		this.jdbcTemplate.update("UPDATE transcripts SET text = ? WHERE id = ?", text, this.transcriptId.toString());
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Conversion was 92%.",
				   "sourceQuote": "At the end of H1, we are at conversion of 92%.",
				   "importance": "HIGH"}
				], "statements": []}
				""");

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors[0]").value("promises[0].sourceQuote: was not found in the transcript"));
		assertThat(savedPromises()).isEmpty();
	}

	@Test
	void reportsTimeoutAsGatewayTimeout() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willThrow(
				new ClaudeTimeoutException("Claude API did not respond within 120 seconds.", null));

		expectFailure(504, "Claude API did not respond within 120 seconds. No promises were saved.");
	}

	@Test
	void reportsProviderErrorAsBadGateway() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString()))
			.willThrow(new ClaudeException("Claude API returned HTTP 529."));

		expectFailure(502, "Claude API returned HTTP 529. No promises were saved.");
	}

	@Test
	void reportsMissingApiKeyWithoutCallingClaude() throws Exception {
		given(this.claudeClient.isConfigured()).willReturn(false);

		expectFailure(503, "Promise extraction is unavailable: the Claude API key is not configured.");
		verify(this.claudeClient, never()).complete(anyString(), anyString());
	}

	@Test
	void reportsPersistenceFailureAndSavesNothing() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willAnswer((invocation) -> {
			this.jdbcTemplate.update("DELETE FROM transcripts WHERE id = ?", this.transcriptId.toString());
			return VALID_OUTPUT;
		});

		extract().andExpect(status().isInternalServerError())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value("Extracted promises could not be saved. No promises were saved."));
		assertThat(this.promiseRepository.count()).isZero();
	}

	@Test
	void rejectsUnknownTranscript() throws Exception {
		this.mockMvc.perform(post("/api/transcripts/{id}/extract", UUID.randomUUID()).with(user("demo")).with(csrf()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail", containsString("was not found")));
		verify(this.claudeClient, never()).complete(anyString(), anyString());
	}

	@Test
	void rejectsSecondExtractionForSameTranscript() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn(VALID_OUTPUT);
		extract().andExpect(status().isOk());

		extract().andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail")
				.value("Promises have already been extracted for transcript " + this.transcriptId + "."));
		verify(this.claudeClient, times(1)).complete(anyString(), anyString());
		assertThat(savedPromises()).hasSize(2);
	}

	@Test
	void logsCompletionByRunIdWithoutTranscriptOrResponseText() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn(VALID_OUTPUT);

		List<ILoggingEvent> events = captureExtractionLogs(() -> extract().andExpect(status().isOk()));
		String joined = events.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (left, right) -> left + "\n" + right);

		assertThat(joined).contains("transcriptId=" + this.transcriptId);
		assertThat(joined).contains("runId=");
		assertThat(joined).contains("stage=started");
		assertThat(joined).contains("stage=completed status=completed");
		assertThat(joined).contains("provider=claude");
		assertThat(joined).contains("savedCount=2");
		assertThat(joined).doesNotContain("We expect revenue growth of 15% in FY27");
		assertThat(joined).doesNotContain("Revenue will grow 15% in FY27.");
	}

	@Test
	void logsRejectedModelOutputAsAWarning() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("{\"promises\": [{\"statement\": ");

		List<ILoggingEvent> events = captureExtractionLogs(
				() -> expectFailure(502, "Claude returned malformed JSON. No promises were saved."));

		assertThat(events).anyMatch((event) -> event.getLevel() == Level.WARN
				&& event.getFormattedMessage().contains("stage=validation")
				&& event.getFormattedMessage().contains("status=rejected"));
		assertThat(events).noneMatch((event) -> event.getLevel() == Level.ERROR);
		assertThat(events).extracting(ILoggingEvent::getFormattedMessage)
			.noneMatch((message) -> message.contains("{\"promises\""));
	}

	@Test
	void savesStatementReferencesAcrossCategoriesAndKeepsPromises() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Revenue will grow 15% in FY27.",
				   "sourceQuote": "We expect revenue growth of 15% in FY27, driven by our automotive clients.",
				   "category": "revenue", "importance": "HIGH", "timeframe": "FY27"}
				], "statements": [
				  {"exactQuote": "We expect revenue growth of 15% in FY27, driven by our automotive clients.",
				   "speaker": "Chief Executive", "speakerRole": "CEO", "categories": ["PROMISE_NEW"],
				   "attribution": "REPORTED", "confidence": 0.9},
				  {"exactQuote": "We reaffirm our FY27 revenue growth outlook.", "categories": ["PROMISE_REAFFIRMED"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "We are revising the hiring plan to 1,500 engineers.", "categories": ["PROMISE_REVISED"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "Hiring is halfway complete.", "categories": ["PROMISE_PROGRESS"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "The board approved a new delivery center in Pune.", "categories": ["DEVELOPMENT"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "The Pune center opened this month.", "categories": ["DEVELOPMENT_UPDATE"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "Operating margin was 17% this quarter.", "speaker": null, "speakerRole": null,
				   "sourceLocation": null, "categories": ["FINANCIAL_FACT"], "attribution": "REPORTED"},
				  {"exactQuote": "We see demand improving next year.", "categories": ["OUTLOOK"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "A slowdown in Europe could delay deals.", "categories": ["RISK"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "The automotive pipeline is an opportunity.", "categories": ["OPPORTUNITY"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "Clients are asking for more on-site work.", "categories": ["OBSERVATION"],
				   "attribution": "INFERRED", "interpretation": "Demand for on-site work is increasing."}
				]}
				""");

		extract().andExpect(status().isOk())
			.andExpect(jsonPath("$.promiseCount").value(1))
			.andExpect(jsonPath("$.statementCount").value(11));

		List<StatementReference> saved = savedStatements();
		assertThat(saved).hasSize(11);
		assertThat(saved).allSatisfy((reference) -> {
			assertThat(reference.getSourceDocument().getId()).isEqualTo(this.transcriptId);
			assertThat(reference.getExactText()).isNotBlank();
			assertThat(reference.getFiscalYear()).isEqualTo(2026);
			assertThat(reference.getFiscalQuarter()).isEqualTo(2);
			assertThat(reference.getExtractionRunId()).isNotNull();
			assertThat(TRANSCRIPT_TEXT).contains(reference.getExactText());
		});
		assertThat(saved).filteredOn((reference) -> reference.getCategories().contains("FINANCIAL_FACT"))
			.singleElement()
			.satisfies((reference) -> {
				assertThat(reference.getSpeaker()).isNull();
				assertThat(reference.getSpeakerRole()).isNull();
				assertThat(reference.getSourceLocation()).isNull();
			});
		StatementReference inferred = saved.stream()
			.filter((reference) -> "INFERRED".equals(reference.getAttribution()))
			.findFirst()
			.orElseThrow();
		assertThat(inferred.getExactText()).isEqualTo("Clients are asking for more on-site work.");
		assertThat(inferred.getInterpretation()).isEqualTo("Demand for on-site work is increasing.");
		assertThat(inferred.getInterpretation()).isNotEqualTo(inferred.getExactText());
		assertThat(savedPromises()).hasSize(1);
	}

	@Test
	void mergesRepeatedQuotesAndDoesNotDuplicateThemOnRetry() throws Exception {
		String first = """
				{"promises": [], "statements": [
				  {"exactQuote": "Revenue grew 12% this quarter.", "categories": ["FINANCIAL_FACT"],
				   "attribution": "REPORTED"},
				  {"exactQuote": "Revenue grew 12% this quarter.", "categories": ["OBSERVATION"],
				   "attribution": "REPORTED", "sourceLocation": null}
				]}
				""";
		given(this.claudeClient.complete(anyString(), anyString())).willReturn(first);
		extract().andExpect(status().isOk()).andExpect(jsonPath("$.statementCount").value(1));
		StatementReference once = savedStatements().get(0);
		assertThat(once.getCategories()).containsExactlyInAnyOrder("FINANCIAL_FACT", "OBSERVATION");
		assertThat(once.getSpeaker()).isNull();
		assertThat(once.getSourceLocation()).isNull();

		this.jdbcTemplate.update("UPDATE transcripts SET extraction_status = 'NOT_EXTRACTED' WHERE id = ?",
				this.transcriptId.toString());
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [], "statements": [
				  {"exactQuote": "Revenue grew 12% this quarter.", "categories": ["FINANCIAL_FACT", "RISK"],
				   "attribution": "REPORTED"}
				]}
				""");

		extract().andExpect(status().isOk()).andExpect(jsonPath("$.statementCount").value(1));
		List<StatementReference> saved = savedStatements();
		assertThat(saved).hasSize(1);
		assertThat(saved.get(0).getId()).isEqualTo(once.getId());
		assertThat(saved.get(0).getCategories()).containsExactlyInAnyOrder("FINANCIAL_FACT", "OBSERVATION", "RISK");
	}

	@Test
	void rejectsAnUnsupportedStatementCategory() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [
				  {"statement": "Revenue will grow 15% in FY27.",
				   "sourceQuote": "We expect revenue growth of 15% in FY27", "importance": "HIGH"}
				], "statements": [
				  {"exactQuote": "Revenue grew 12% this quarter.", "categories": ["GOSSIP"], "attribution": "REPORTED"}
				]}
				""");

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors[0]").value(
					"statements[0].categories[0].<list element>: must be a supported statement category (was 'GOSSIP')"));
		assertThat(this.transcriptRepository.findById(this.transcriptId).orElseThrow().getExtractionStatus())
			.isEqualTo(ExtractionStatus.FAILED);
	}

	@Test
	void rejectsAnInferenceThatHasNoSeparateInterpretation() throws Exception {
		given(this.claudeClient.complete(anyString(), anyString())).willReturn("""
				{"promises": [], "statements": [
				  {"exactQuote": "Revenue grew 12% this quarter.", "categories": ["FINANCIAL_FACT"],
				   "attribution": "INFERRED"}
				]}
				""");

		expectFailure(502, "Claude returned promises that failed validation. No promises were saved.")
			.andExpect(jsonPath("$.errors[0]")
				.value("statements[0].interpretation: is required when attribution is INFERRED"));
		assertThat(this.transcriptRepository.findById(this.transcriptId).orElseThrow().getExtractionStatus())
			.isEqualTo(ExtractionStatus.FAILED);
	}

	private List<ILoggingEvent> captureExtractionLogs(LogCheck check) throws Exception {
		ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) LoggerFactory
			.getLogger(PromiseExtractionService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			check.run();
			return List.copyOf(appender.list);
		}
		finally {
			logger.detachAppender(appender);
		}
	}

	@FunctionalInterface
	private interface LogCheck {

		void run() throws Exception;

	}

	private ResultActions extract() throws Exception {
		return this.mockMvc
			.perform(post("/api/transcripts/{id}/extract", this.transcriptId).with(user("demo")).with(csrf()));
	}

	private ResultActions expectFailure(int status, String detail) throws Exception {
		ResultActions result = extract().andExpect(status().is(status))
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(detail));
		assertThat(savedPromises()).isEmpty();
		assertThat(savedStatements()).isEmpty();
		assertThat(this.transcriptRepository.existsById(this.transcriptId)).isTrue();
		return result;
	}

	private List<Promise> savedPromises() {
		return this.promiseRepository.findAll()
			.stream()
			.filter((promise) -> promise.getTranscript().getId().equals(this.transcriptId))
			.toList();
	}

	private List<StatementReference> savedStatements() {
		return this.jdbcTemplate.query("""
				SELECT id FROM statement_references WHERE source_document_id = ?
				""", (rs, row) -> UUID.fromString(rs.getString("id").trim()), this.transcriptId.toString())
			.stream()
			.map((id) -> this.statementReferenceRepository.findById(id).orElseThrow())
			.toList();
	}

}
