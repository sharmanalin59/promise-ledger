package com.promiseledger.company;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEvent;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.ProgressObservation;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

@Service
public class CompanyWorkspaceService {

	private static final Set<String> QUARTER_EVENTS = Set.of("CREATED", "REAFFIRMED", "REVISED");

	private final CompanyRepository companyRepository;

	private final PromiseRepository promiseRepository;

	private final PromiseEventRepository eventRepository;

	private final ProgressObservationRepository observationRepository;

	private final TranscriptRepository transcriptRepository;

	private final CompanyHistoryService historyService;

	public CompanyWorkspaceService(CompanyRepository companyRepository, PromiseRepository promiseRepository,
			PromiseEventRepository eventRepository, ProgressObservationRepository observationRepository,
			TranscriptRepository transcriptRepository, CompanyHistoryService historyService) {
		this.companyRepository = companyRepository;
		this.promiseRepository = promiseRepository;
		this.eventRepository = eventRepository;
		this.observationRepository = observationRepository;
		this.transcriptRepository = transcriptRepository;
		this.historyService = historyService;
	}

	@Transactional(readOnly = true)
	public List<PromiseRow> promises(UUID companyId) {
		requireCompany(companyId);
		return this.promiseRepository.findByTranscriptCompanyId(companyId)
			.stream()
			.sorted(Comparator.comparing(Promise::getStatement))
			.map(CompanyWorkspaceService::promiseRow)
			.toList();
	}

	@Transactional(readOnly = true)
	public QuarterView quarter(UUID companyId, int fiscalYear, int fiscalQuarter) {
		requireCompany(companyId);
		if (fiscalQuarter < 1 || fiscalQuarter > 4) {
			throw new ErrorResponseException(HttpStatus.BAD_REQUEST,
					ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Fiscal quarter must be 1 to 4."), null);
		}
		LocalDate start = LocalDate.of(fiscalYear, (fiscalQuarter - 1) * 3 + 1, 1);
		LocalDate end = start.plusMonths(3).minusDays(1);
		Transcript transcript = this.transcriptRepository.findByCompanyIdOrderByFiscalYearDescFiscalQuarterDesc(companyId)
			.stream()
			.filter((item) -> item.getFiscalYear() == fiscalYear && item.getFiscalQuarter() == fiscalQuarter)
			.findFirst()
			.orElse(null);
		List<EventRow> events = this.eventRepository.findByCompanyId(companyId)
			.stream()
			.filter((event) -> QUARTER_EVENTS.contains(event.getEventType()))
			.filter((event) -> inPeriod(event.getStatements(), fiscalYear, fiscalQuarter))
			.map((event) -> new EventRow(event.getId(), event.getEventType(), event.getPromise().getId(),
					event.getPromise().getStatement(), event.getNewTerms(), event.getOccurredAt().toString()))
			.toList();
		List<ObservationRow> observations = this.observationRepository.findByCompanyId(companyId)
			.stream()
			.filter((observation) -> inPeriod(observation.getStatements(), fiscalYear, fiscalQuarter))
			.map((observation) -> new ObservationRow(observation.getId(), observation.getPromise().getId(),
					observation.getPromise().getStatement(), observation.getSummary(),
					observation.getObservedAt().toString()))
			.toList();
		List<CompanyHistoryService.DevelopmentView> developments = this.historyService.developments(companyId)
			.stream()
			.filter((development) -> reportedInQuarter(development, start, end))
			.toList();
		List<CompanyHistoryService.AssessmentView> assessments = this.historyService.quarterlyAssessments(companyId)
			.stream()
			.filter((assessment) -> start.toString().equals(assessment.periodStart()))
			.toList();
		return new QuarterView(companyId, fiscalYear, fiscalQuarter, transcript == null ? null : transcript.getId(),
				transcript == null ? null : transcript.getExtractionStatus().name(),
				transcript == null ? null : transcript.getExtractionError(), events, observations, developments,
				assessments);
	}

	private static boolean reportedInQuarter(CompanyHistoryService.DevelopmentView development, LocalDate start,
			LocalDate end) {
		if (development.firstReportedDate() != null && !development.firstReportedDate().isBefore(start)
				&& !development.firstReportedDate().isAfter(end)) {
			return true;
		}
		return development.updates().stream().anyMatch((update) -> {
			LocalDate reported = java.time.Instant.parse(update.reportedAt()).atZone(ZoneOffset.UTC).toLocalDate();
			return !reported.isBefore(start) && !reported.isAfter(end);
		});
	}

	private static boolean inPeriod(Set<StatementReference> statements, int fiscalYear, int fiscalQuarter) {
		return statements.stream()
			.anyMatch((statement) -> statement.getFiscalYear() == fiscalYear
					&& statement.getFiscalQuarter() == fiscalQuarter);
	}

	private static PromiseRow promiseRow(Promise promise) {
		return new PromiseRow(promise.getId(), promise.getStatement(), promise.getCategory(),
				promise.getLifecycleStatus(), promise.getStatus().name(), promise.getTranscript().getId(),
				promise.getTranscript().getFiscalYear(), promise.getTranscript().getFiscalQuarter());
	}

	private void requireCompany(UUID companyId) {
		if (!this.companyRepository.existsById(companyId)) {
			throw new ErrorResponseException(HttpStatus.NOT_FOUND,
					ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Company " + companyId + " was not found."),
					null);
		}
	}

	public record PromiseRow(UUID id, String statement, String category, String lifecycleStatus, String status,
			UUID transcriptId, int fiscalYear, int fiscalQuarter) {
	}

	public record EventRow(UUID id, String eventType, UUID promiseId, String promiseStatement, String newTerms,
			String occurredAt) {
	}

	public record ObservationRow(UUID id, UUID promiseId, String promiseStatement, String summary, String observedAt) {
	}

	public record QuarterView(UUID companyId, int fiscalYear, int fiscalQuarter, UUID transcriptId,
			String extractionStatus, String extractionError, List<EventRow> promiseEvents,
			List<ObservationRow> observations, List<CompanyHistoryService.DevelopmentView> developments,
			List<CompanyHistoryService.AssessmentView> assessments) {
	}

}
