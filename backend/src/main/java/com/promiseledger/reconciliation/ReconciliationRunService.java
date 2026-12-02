package com.promiseledger.reconciliation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.assessment.AssessmentCause;
import com.promiseledger.assessment.CompanyAssessmentService;
import com.promiseledger.assessment.PromiseAssessmentService;
import com.promiseledger.development.DevelopmentReconciliation;
import com.promiseledger.development.DevelopmentReconciliationRepository;
import com.promiseledger.development.DevelopmentReconciliationService;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.ExtractionStatus;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

@Service
public class ReconciliationRunService {

	private static final Logger logger = LoggerFactory.getLogger(ReconciliationRunService.class);

	private static final Set<String> UNLINKED = Set.of("UNRELATED", "REVIEW_REQUIRED");

	private final TranscriptRepository transcriptRepository;

	private final StatementReferenceRepository statementReferenceRepository;

	private final ReconciliationService reconciliationService;

	private final DevelopmentReconciliationService developmentReconciliationService;

	private final PromiseReconciliationRepository promiseReconciliationRepository;

	private final DevelopmentReconciliationRepository developmentReconciliationRepository;

	private final ReconciliationRunRepository runRepository;

	private final ReconciliationRunScanRepository scanRepository;

	private final PromiseAssessmentService promiseAssessmentService;

	private final CompanyAssessmentService companyAssessmentService;

	private final RelationshipSearchService relationshipSearchService;

	public ReconciliationRunService(TranscriptRepository transcriptRepository,
			StatementReferenceRepository statementReferenceRepository, ReconciliationService reconciliationService,
			DevelopmentReconciliationService developmentReconciliationService,
			PromiseReconciliationRepository promiseReconciliationRepository,
			DevelopmentReconciliationRepository developmentReconciliationRepository,
			ReconciliationRunRepository runRepository, ReconciliationRunScanRepository scanRepository,
			PromiseAssessmentService promiseAssessmentService, CompanyAssessmentService companyAssessmentService,
			RelationshipSearchService relationshipSearchService) {
		this.transcriptRepository = transcriptRepository;
		this.statementReferenceRepository = statementReferenceRepository;
		this.reconciliationService = reconciliationService;
		this.developmentReconciliationService = developmentReconciliationService;
		this.promiseReconciliationRepository = promiseReconciliationRepository;
		this.developmentReconciliationRepository = developmentReconciliationRepository;
		this.runRepository = runRepository;
		this.scanRepository = scanRepository;
		this.promiseAssessmentService = promiseAssessmentService;
		this.companyAssessmentService = companyAssessmentService;
		this.relationshipSearchService = relationshipSearchService;
	}

	public ReconciliationRun executeAfterExtraction(UUID transcriptId, UUID extractionRunId,
			List<StatementReference> statements) {
		return execute(transcriptId, extractionRunId, statements, "TRANSCRIPT_EXTRACTED");
	}

	public ReconciliationRun retry(UUID transcriptId) {
		Transcript transcript = this.transcriptRepository.findById(transcriptId).orElseThrow(this::missingTranscript);
		if (transcript.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
			throw new ErrorResponseException(HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
					"Extract the transcript before reconciling."), null);
		}
		List<StatementReference> statements = this.statementReferenceRepository.findBySourceDocument_Id(transcriptId);
		return execute(transcript.getId(), null, statements, "RETRY");
	}

	@Transactional(readOnly = true)
	public List<RunDetail> list(UUID transcriptId) {
		if (!this.transcriptRepository.existsById(transcriptId)) {
			throw missingTranscript();
		}
		return this.runRepository.findByTranscriptIdOrderByStartedAtDesc(transcriptId)
			.stream()
			.map(this::toDetail)
			.toList();
	}

	@Transactional(readOnly = true)
	public RunDetail read(UUID runId) {
		return toDetail(this.runRepository.findById(runId).orElseThrow(this::missingRun));
	}

	private RunDetail toDetail(ReconciliationRun run) {
		List<ScanView> scans = this.scanRepository
			.findByRunIdOrderByDirectionAscFiscalYearAscFiscalQuarterAsc(run.getId())
			.stream()
			.map((scan) -> new ScanView(scan.getDirection(), scan.getTranscriptId(), scan.getFiscalYear(),
					scan.getFiscalQuarter()))
			.toList();
		List<DecisionView> decisions = new java.util.ArrayList<>();
		for (PromiseReconciliation row : this.promiseReconciliationRepository.findByRunId(run.getId())) {
			StatementReference reference = row.getStatementReference();
			decisions.add(new DecisionView("PROMISE", reference.getId(), row.getOutcome(),
					row.getPromise() == null ? null : row.getPromise().getId(), row.getCandidateCount(), row.getReason(),
					reference.getFiscalYear(), reference.getFiscalQuarter()));
		}
		for (DevelopmentReconciliation row : this.developmentReconciliationRepository.findByRunId(run.getId())) {
			StatementReference reference = row.getStatementReference();
			decisions.add(new DecisionView("DEVELOPMENT", reference.getId(), row.getOutcome(),
					row.getDevelopment() == null ? null : row.getDevelopment().getId(), row.getCandidateCount(),
					row.getReason(), reference.getFiscalYear(), reference.getFiscalQuarter()));
		}
		return new RunDetail(run.getId(), run.getCompanyId(), run.getTranscriptId(), run.getExtractionRunId(),
				run.getFiscalYear(), run.getFiscalQuarter(), run.getTriggerReason(), run.getStatus(),
				run.getErrorDetail(), run.getStartedAt(), run.getFinishedAt(), run.getStatementsConsidered(),
				run.getCandidatesRetrieved(), run.getAcceptedCount(), run.getUnrelatedCount(), run.getUncertainCount(),
				run.getCreatedCount(), run.getSkippedCount(), run.getFailureCount(), scans, List.copyOf(decisions),
				run.getSearchSummary());
	}

	private ReconciliationRun execute(UUID transcriptId, UUID extractionRunId, List<StatementReference> statements,
			String trigger) {
		Transcript transcript = this.transcriptRepository.findById(transcriptId).orElseThrow(this::missingTranscript);
		UUID companyId = transcript.getCompany().getId();
		ReconciliationRun run = this.runRepository.saveAndFlush(new ReconciliationRun(UUID.randomUUID(), companyId,
				transcriptId, extractionRunId, transcript.getFiscalYear(), transcript.getFiscalQuarter(), trigger));
		long started = System.nanoTime();
		logger.info(
				"transcriptId={} companyId={} fiscalYear={} fiscalQuarter={} extractionRunId={} reconciliationRunId={} stage=reconciliation-run direction=both status=started",
				transcriptId, companyId, transcript.getFiscalYear(), transcript.getFiscalQuarter(), extractionRunId,
				run.getId());
		try {
			List<StatementReference> current = statements == null ? List.of() : statements;
			recordScan(run, "BACKWARD", transcript);
			int failures = this.reconciliationService.reconcile(StatementRouting.promiseStatements(current), run.getId());
			failures += this.developmentReconciliationService.reconcile(current, run.getId());
			List<StatementReference> later = this.statementReferenceRepository.findLaterPeriods(companyId,
					transcript.getFiscalYear(), transcript.getFiscalQuarter());
			int released = 0;
			Set<UUID> forwardTranscripts = new LinkedHashSet<>();
			for (StatementReference reference : later) {
				forwardTranscripts.add(reference.getSourceDocument().getId());
				if (this.reconciliationService.releaseUnlinked(reference.getId())) {
					released++;
				}
				if (this.developmentReconciliationService.releaseUnlinked(reference.getId())) {
					released++;
				}
			}
			for (UUID laterTranscriptId : forwardTranscripts) {
				Transcript laterTranscript = this.transcriptRepository.findById(laterTranscriptId).orElse(null);
				if (laterTranscript != null) {
					recordScan(run, "FORWARD", laterTranscript);
				}
			}
			logger.info(
					"transcriptId={} companyId={} reconciliationRunId={} stage=reconciliation-run direction=FORWARD status=scanned laterStatements={} releasedUnlinked={}",
					transcriptId, companyId, run.getId(), later.size(), released);
			failures += this.reconciliationService.reconcile(StatementRouting.promiseStatements(later), run.getId());
			failures += this.developmentReconciliationService.reconcile(later, run.getId());
			RelationshipSearchService.SearchResult search = this.relationshipSearchService.search(run.getId(), companyId);
			run.setSearchSummary(search.summary());
			failures += search.failures();
			Counts counts = counts(run.getId(), current.size() + later.size(), failures);
			assessAffected(transcript, run, counts.periods());
			String status = failures == 0 ? "COMPLETED" : "FAILED";
			run.finish(status, null, counts.considered(), counts.candidates(), counts.accepted(), counts.unrelated(),
					counts.uncertain(), counts.created(), counts.skipped(), failures);
			this.runRepository.saveAndFlush(run);
			logger.info(
					"transcriptId={} companyId={} fiscalYear={} fiscalQuarter={} extractionRunId={} reconciliationRunId={} stage=reconciliation-run status={} durationMs={} considered={} accepted={} unrelated={} uncertain={} created={} skipped={} failures={}",
					transcriptId, companyId, transcript.getFiscalYear(), transcript.getFiscalQuarter(), extractionRunId,
					run.getId(), status, (System.nanoTime() - started) / 1_000_000L, counts.considered(),
					counts.accepted(), counts.unrelated(), counts.uncertain(), counts.created(), counts.skipped(),
					failures);
			return run;
		}
		catch (RuntimeException ex) {
			run.finish("FAILED", trim(ex.getMessage()), 0, 0, 0, 0, 0, 0, 0, 1);
			this.runRepository.saveAndFlush(run);
			logger.error(
					"transcriptId={} companyId={} extractionRunId={} reconciliationRunId={} stage=reconciliation-run status=failed reason={}",
					transcriptId, companyId, extractionRunId, run.getId(), ex.getMessage(), ex);
			return run;
		}
	}

	private void assessAffected(Transcript transcript, ReconciliationRun run, Set<String> periods) {
		periods.add(transcript.getFiscalYear() + ":" + transcript.getFiscalQuarter());
		AssessmentCause cause = new AssessmentCause(transcript.getId(), run.getId(), transcript.getFiscalYear(),
				transcript.getFiscalQuarter());
		for (String period : periods) {
			String[] parts = period.split(":");
			int year = Integer.parseInt(parts[0]);
			int quarter = Integer.parseInt(parts[1]);
			logger.info(
					"transcriptId={} companyId={} reconciliationRunId={} stage=assessment-impact status=selected fiscalYear={} fiscalQuarter={} reason=evidence-in-period",
					transcript.getId(), transcript.getCompany().getId(), run.getId(), year, quarter);
			this.promiseAssessmentService.assessQuarter(transcript.getCompany().getId(), year, quarter, run.getId(),
					cause);
			this.companyAssessmentService.assessQuarter(transcript.getCompany().getId(), year, quarter, run.getId(),
					cause);
		}
	}

	private Counts counts(UUID runId, int considered, int failures) {
		List<ReconciliationCount> promises = this.promiseReconciliationRepository.summarizeByRunId(runId);
		List<ReconciliationCount> developments = this.developmentReconciliationRepository.summarizeByRunId(runId);
		int accepted = 0;
		int unrelated = 0;
		int uncertain = 0;
		int created = 0;
		int candidates = 0;
		Set<String> periods = new LinkedHashSet<>();
		for (ReconciliationCount row : promises) {
			candidates += row.getCandidateCount();
			String outcome = row.getOutcome();
			if ("UNRELATED".equals(outcome)) {
				unrelated++;
			}
			else if ("REVIEW_REQUIRED".equals(outcome)) {
				uncertain++;
			}
			else {
				accepted++;
				if ("NEW_PROMISE".equals(outcome)) {
					created++;
				}
				periods.add(row.getFiscalYear() + ":" + row.getFiscalQuarter());
			}
		}
		for (ReconciliationCount row : developments) {
			candidates += row.getCandidateCount();
			String outcome = row.getOutcome();
			if ("UNRELATED".equals(outcome)) {
				unrelated++;
			}
			else if ("REVIEW_REQUIRED".equals(outcome)) {
				uncertain++;
			}
			else {
				accepted++;
				if ("NEW_DEVELOPMENT".equals(outcome)) {
					created++;
				}
				periods.add(row.getFiscalYear() + ":" + row.getFiscalQuarter());
			}
		}
		int skipped = Math.max(0, considered - promises.size() - developments.size() - failures);
		return new Counts(considered, candidates, accepted, unrelated, uncertain, created, skipped, periods);
	}

	private void recordScan(ReconciliationRun run, String direction, Transcript transcript) {
		this.scanRepository.save(new ReconciliationRunScan(run.getId(), direction, transcript.getId(),
				transcript.getFiscalYear(), transcript.getFiscalQuarter()));
	}

	private ErrorResponseException missingTranscript() {
		return new ErrorResponseException(HttpStatus.NOT_FOUND,
				ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Transcript was not found."), null);
	}

	private ErrorResponseException missingRun() {
		return new ErrorResponseException(HttpStatus.NOT_FOUND,
				ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Reconciliation run was not found."), null);
	}

	private static String trim(String message) {
		if (message == null) {
			return null;
		}
		return message.length() <= 500 ? message : message.substring(0, 500);
	}

	public record ScanView(String direction, UUID transcriptId, int fiscalYear, int fiscalQuarter) {
	}

	public record DecisionView(String kind, UUID statementReferenceId, String outcome, UUID targetId, int candidateCount,
			String reason, int fiscalYear, int fiscalQuarter) {
	}

	public record RunDetail(UUID id, UUID companyId, UUID transcriptId, UUID extractionRunId, int fiscalYear,
			int fiscalQuarter, String triggerReason, String status, String errorDetail, java.time.Instant startedAt,
			java.time.Instant finishedAt, int statementsConsidered, int candidatesRetrieved, int acceptedCount,
			int unrelatedCount, int uncertainCount, int createdCount, int skippedCount, int failureCount,
			List<ScanView> scans, List<DecisionView> decisions, String searchSummary) {
	}

	private record Counts(int considered, int candidates, int accepted, int unrelated, int uncertain, int created,
			int skipped, Set<String> periods) {
	}

}
