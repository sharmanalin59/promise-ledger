package com.promiseledger.reconciliation;

import com.promiseledger.TestcontainersConfiguration;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ExtractionStatus;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * The run finishes after each statement transaction has committed. Counting those
 * rows must not touch a lazy statement once that session is gone.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "llm.provider=claude")
class ReconciliationRunSessionTests {

	@Autowired
	private ReconciliationRunService reconciliationRunService;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@MockitoBean
	private ClaudeClient claudeClient;

	@Test
	void countsACommittedDecisionAfterItsSessionCloses() {
		Transcript transcript = new Transcript(this.companyRepository.findByTicker("LTIM").orElseThrow(), 2199, 4,
				"Earnings call");
		transcript.setExtractionStatus(ExtractionStatus.EXTRACTED);
		transcript = this.transcriptRepository.saveAndFlush(transcript);
		StatementReference reference = new StatementReference(transcript, "We will open a design studio in 2199.", 2199,
				4);
		reference.setAttribution("REPORTED");
		reference.getCategories().add("PROMISE_NEW");
		reference = this.statementReferenceRepository.saveAndFlush(reference);
		when(this.claudeClient.complete(anyString(), anyString())).thenReturn("""
				{"outcome":"NEW_PROMISE","promiseId":null,"statementReferenceIds":["%s"],"reason":"Checked."}
				""".formatted(reference.getId()));

		ReconciliationRun run = this.reconciliationRunService.retry(transcript.getId());

		assertThat(run.getErrorDetail()).isNull();
		assertThat(run.getStatementsConsidered()).isEqualTo(1);
		assertThat(run.getAcceptedCount()).isEqualTo(1);
		assertThat(run.getCreatedCount()).isEqualTo(1);
		assertThat(run.getStatus()).isEqualTo("COMPLETED");
	}

}
