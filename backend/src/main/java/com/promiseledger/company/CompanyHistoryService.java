package com.promiseledger.company;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.promiseledger.assessment.CompanyAssessment;
import com.promiseledger.assessment.CompanyAssessmentInputRepository;
import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.development.PromiseDevelopment;
import com.promiseledger.development.PromiseDevelopmentRepository;
import com.promiseledger.statement.StatementReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

@Service
public class CompanyHistoryService {

	private static final String QUARTERLY = "QUARTERLY";

	private static final String SPARSE_SUMMARY = "There is not enough evidence to assess this company for the quarter.";

	private final CompanyRepository companyRepository;

	private final CompanyDevelopmentRepository developmentRepository;

	private final DevelopmentUpdateRepository updateRepository;

	private final PromiseDevelopmentRepository promiseDevelopmentRepository;

	private final CompanyAssessmentRepository assessmentRepository;

	private final CompanyAssessmentInputRepository inputRepository;

	public CompanyHistoryService(CompanyRepository companyRepository, CompanyDevelopmentRepository developmentRepository,
			DevelopmentUpdateRepository updateRepository, PromiseDevelopmentRepository promiseDevelopmentRepository,
			CompanyAssessmentRepository assessmentRepository, CompanyAssessmentInputRepository inputRepository) {
		this.companyRepository = companyRepository;
		this.developmentRepository = developmentRepository;
		this.updateRepository = updateRepository;
		this.promiseDevelopmentRepository = promiseDevelopmentRepository;
		this.assessmentRepository = assessmentRepository;
		this.inputRepository = inputRepository;
	}

	@Transactional(readOnly = true)
	public List<DevelopmentView> developments(UUID companyId) {
		requireCompany(companyId);
		return this.developmentRepository.findByCompany_Id(companyId)
			.stream()
			.sorted(Comparator.comparing(CompanyDevelopment::getFirstReportedDate,
					Comparator.nullsLast(Comparator.naturalOrder())))
			.map(this::toDevelopment)
			.toList();
	}

	@Transactional(readOnly = true)
	public List<AssessmentView> quarterlyAssessments(UUID companyId) {
		requireCompany(companyId);
		return this.assessmentRepository.findByCompany_IdAndAssessmentType(companyId, QUARTERLY)
			.stream()
			.sorted(Comparator.comparing(CompanyAssessment::getPeriodStart).reversed()
				.thenComparing(Comparator.comparingInt(CompanyAssessment::getVersion).reversed()))
			.map((assessment) -> toAssessment(assessment, this.inputRepository.findByAssessment_Id(assessment.getId())
				.stream()
				.map((input) -> new InputView(input.getInputType(), input.getInputId()))
				.toList()))
			.toList();
	}

	private DevelopmentView toDevelopment(CompanyDevelopment development) {
		List<UpdateView> updates = this.updateRepository.findByDevelopmentIdOrderByReportedAtAsc(development.getId())
			.stream()
			.map((update) -> new UpdateView(update.getId(), update.getReportedAt().toString(), update.getSummary(),
					update.getAttribution(), quotes(update.getStatements())))
			.toList();
		List<PromiseLink> promises = this.promiseDevelopmentRepository.findByDevelopment_Id(development.getId())
			.stream()
			.map((link) -> new PromiseLink(link.getPromise().getId(), link.getPromise().getStatement(),
					link.getRelationshipType()))
			.toList();
		return new DevelopmentView(development.getId(), development.getDevelopmentType(), development.getStatus(),
				development.getDescription(), development.getAttribution(), development.getFirstReportedDate(), updates,
				promises);
	}

	private void requireCompany(UUID companyId) {
		if (!this.companyRepository.existsById(companyId)) {
			throw new ErrorResponseException(HttpStatus.NOT_FOUND,
					ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Company " + companyId + " was not found."),
					null);
		}
	}

	private static AssessmentView toAssessment(CompanyAssessment assessment, List<InputView> inputs) {
		boolean sparse = SPARSE_SUMMARY.equals(assessment.getSummary());
		return new AssessmentView(assessment.getId(), assessment.getAssessmentType(),
				assessment.getPeriodStart().toString(), assessment.getPeriodEnd().toString(), assessment.getVersion(),
				assessment.getSummary(), assessment.getBusinessDirection(), assessment.getKeyChanges(),
				assessment.getInferredMeaning(), assessment.getRisks(), assessment.getOpportunities(), sparse,
				assessment.getGeneratedAt().toString(), assessment.getRegenerationReason(),
				assessment.getTriggerTranscriptId(), assessment.getSupersededVersion(), inputs);
	}

	private static List<QuoteView> quotes(java.util.Set<StatementReference> statements) {
		return statements.stream()
			.sorted(Comparator.comparing(StatementReference::getExactText))
			.map((statement) -> new QuoteView(statement.getId(), statement.getExactText(),
					statement.getSourceDocument().getId(), statement.getFiscalYear(), statement.getFiscalQuarter(),
					statement.getSpeaker(), statement.getSpeakerRole(), statement.getSourceLocation()))
			.toList();
	}

	public record QuoteView(UUID statementReferenceId, String exactQuote, UUID transcriptId, int fiscalYear,
			int fiscalQuarter, String speaker, String speakerRole, String sourceLocation) {
	}

	public record UpdateView(UUID id, String reportedAt, String summary, String attribution, List<QuoteView> quotes) {
	}

	public record PromiseLink(UUID id, String statement, String relationshipType) {
	}

	public record DevelopmentView(UUID id, String developmentType, String status, String description,
			String attribution, LocalDate firstReportedDate, List<UpdateView> updates, List<PromiseLink> promises) {
	}

	public record AssessmentView(UUID id, String assessmentType, String periodStart, String periodEnd, int version,
			String summary, String businessDirection, String keyChanges, String inferredMeaning, String risks,
			String opportunities, boolean insufficientEvidence, String generatedAt, String regenerationReason,
			UUID triggerTranscriptId, Integer supersededVersion, List<InputView> inputs) {
	}

	public record InputView(String inputType, UUID inputId) {
	}

}
