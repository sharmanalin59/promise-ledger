package com.promiseledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.promiseledger.assessment.CompanyAssessment;
import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.assessment.PromisePeriodAssessment;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.company.Company;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.development.CompanyDevelopment;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.development.DevelopmentUpdate;
import com.promiseledger.development.DevelopmentUpdateRepository;
import com.promiseledger.development.PromiseDevelopment;
import com.promiseledger.development.PromiseDevelopmentRepository;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseEvent;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.promise.PromiseEventRepository;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.ProgressObservation;
import com.promiseledger.promise.ProgressObservationRepository;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.statement.StatementReferenceRepository;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class DomainSchemaTests {

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private StatementReferenceRepository statementReferenceRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Autowired
	private PromiseEventRepository promiseEventRepository;

	@Autowired
	private ProgressObservationRepository progressObservationRepository;

	@Autowired
	private PromisePeriodAssessmentRepository promisePeriodAssessmentRepository;

	@Autowired
	private CompanyDevelopmentRepository companyDevelopmentRepository;

	@Autowired
	private DevelopmentUpdateRepository developmentUpdateRepository;

	@Autowired
	private PromiseDevelopmentRepository promiseDevelopmentRepository;

	@Autowired
	private CompanyAssessmentRepository companyAssessmentRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void persistsEvidencePromisesAndDevelopmentsAsSeparateRecords() {
		Company company = this.companyRepository.findByTicker("KPITTECH").orElseThrow();
		Transcript transcript = this.transcriptRepository.save(new Transcript(company, 2099, 3, "We will hire."));
		Promise promise = this.promiseRepository.save(new Promise(transcript, "Hire 500 engineers.", PromiseImportance.HIGH));
		StatementReference quote = this.statementReferenceRepository
			.save(new StatementReference(transcript, "We will hire.", 2099, 3));
		quote.setSpeaker("Chief Executive");
		quote.setSpeakerRole("CEO");
		StatementReference later = this.statementReferenceRepository
			.save(new StatementReference(transcript, "Hiring remains on track.", 2099, 3));
		Instant now = Instant.parse("2026-11-18T00:00:00Z");

		PromiseEvent created = new PromiseEvent(promise, "CREATED", null, "Hire 500 engineers.", "First record.", now);
		created.getStatements().add(quote);
		this.promiseEventRepository.save(created);

		ProgressObservation observation = new ProgressObservation(promise, now, "200 engineers hired.",
				new BigDecimal("40.00"));
		observation.getStatements().add(quote);
		this.progressObservationRepository.save(observation);

		PromisePeriodAssessment assessment = new PromisePeriodAssessment(promise, LocalDate.of(2099, 1, 1),
				LocalDate.of(2099, 3, 31), "PARTIAL", "Hiring started.", 1, now);
		assessment.setConfidence(new BigDecimal("0.6000"));
		assessment.getStatements().add(quote);
		this.promisePeriodAssessmentRepository.save(assessment);
		this.promisePeriodAssessmentRepository.save(new PromisePeriodAssessment(promise, LocalDate.of(2099, 1, 1),
				LocalDate.of(2099, 3, 31), "PARTIAL", "Still underway.", 2, now));

		CompanyDevelopment development = new CompanyDevelopment(company, "HIRING_PROGRAM", "ONGOING",
				"A multi-year hiring program.");
		development.setImpactDirection("POSITIVE");
		development.setImpactAreas("workforce");
		this.companyDevelopmentRepository.save(development);
		DevelopmentUpdate first = new DevelopmentUpdate(development, now, "Program announced.");
		DevelopmentUpdate second = new DevelopmentUpdate(development, now.plusSeconds(60), "Campus hiring opened.");
		second.getStatements().add(quote);
		second.getStatements().add(later);
		this.developmentUpdateRepository.save(first);
		this.developmentUpdateRepository.save(second);
		this.promiseDevelopmentRepository.save(new PromiseDevelopment(promise, development, "ENABLES",
				"The program supplies the people.", new BigDecimal("0.7000")));

		CompanyAssessment quarterly = new CompanyAssessment(company, "QUARTERLY", LocalDate.of(2099, 1, 1),
				LocalDate.of(2099, 3, 31), now, 1, "Hiring is the main change.", "DRAFT");
		quarterly.setBusinessDirection("Expanding delivery capacity.");
		quarterly.setKeyChanges("Hiring program started.");
		quarterly.setInferredMeaning("Management is staffing for growth.");
		quarterly.setRisks("Wage inflation.");
		quarterly.setOpportunities("Faster delivery.");
		this.companyAssessmentRepository.save(quarterly);
		this.companyAssessmentRepository.save(new CompanyAssessment(company, "ANNUAL", LocalDate.of(2099, 1, 1),
				LocalDate.of(2099, 3, 31), now, 1, "Annual view uses the same table.", "DRAFT"));
		this.entityManager.flush();
		this.entityManager.clear();

		PromiseEvent reloaded = this.promiseEventRepository.findByPromiseId(promise.getId()).get(0);
		assertThat(reloaded.getEventType()).isEqualTo("CREATED");
		assertThat(reloaded.getPreviousTerms()).isNull();
		assertThat(reloaded.getStatements()).extracting(StatementReference::getExactText).containsExactly("We will hire.");
		assertThat(this.progressObservationRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting(ProgressObservation::getSummary)
			.isEqualTo("200 engineers hired.");
		assertThat(this.promisePeriodAssessmentRepository.findByPromiseIdOrderByVersionAsc(promise.getId()))
			.extracting(PromisePeriodAssessment::getVersion)
			.containsExactly(1, 2);
		assertThat(this.developmentUpdateRepository.findByDevelopmentIdOrderByReportedAtAsc(development.getId()))
			.extracting(DevelopmentUpdate::getSummary)
			.containsExactly("Program announced.", "Campus hiring opened.");
		assertThat(this.developmentUpdateRepository.findByDevelopmentIdOrderByReportedAtAsc(development.getId()).get(1)
			.getStatements()).hasSize(2);
		assertThat(this.promiseDevelopmentRepository.findByPromiseId(promise.getId())).singleElement()
			.extracting(PromiseDevelopment::getRelationshipType)
			.isEqualTo("ENABLES");
		assertThat(this.companyAssessmentRepository.findAll()).extracting(CompanyAssessment::getAssessmentType)
			.contains("QUARTERLY", "ANNUAL");
		assertThat(this.promiseRepository.findById(promise.getId()).orElseThrow().getStatement())
			.isEqualTo("Hire 500 engineers.");
	}

	@Test
	void keepsAssessmentHistoryInsteadOfReplacingAVersion() {
		Company company = this.companyRepository.findByTicker("COFORGE").orElseThrow();
		Instant now = Instant.parse("2026-11-18T00:00:00Z");
		LocalDate start = LocalDate.of(2099, 4, 1);
		LocalDate end = LocalDate.of(2099, 6, 30);
		this.companyAssessmentRepository.save(new CompanyAssessment(company, "QUARTERLY", start, end, now, 1,
				"First version.", "DRAFT"));

		assertThatThrownBy(() -> this.companyAssessmentRepository.saveAndFlush(
				new CompanyAssessment(company, "QUARTERLY", start, end, now, 1, "Replacement.", "FINAL")))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasStackTraceContaining("uk_company_assessments_version");
	}

	@Test
	void rejectsAnUnknownPromiseDevelopmentRelationship() {
		Company company = this.companyRepository.findByTicker("NEWGEN").orElseThrow();
		Transcript transcript = this.transcriptRepository.save(new Transcript(company, 2099, 2, "Transcript"));
		Promise promise = this.promiseRepository.save(new Promise(transcript, "Ship the product.", PromiseImportance.LOW));
		CompanyDevelopment development = this.companyDevelopmentRepository
			.save(new CompanyDevelopment(company, "PRODUCT", "OPEN", "A product change."));

		assertThatThrownBy(() -> this.promiseDevelopmentRepository.saveAndFlush(
				new PromiseDevelopment(promise, development, "MERGES", null, null)))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasStackTraceContaining("chk_promise_developments_type");
	}

	@Test
	void refusesToDeleteAStatementThatIsStillCited() {
		Company company = this.companyRepository.findByTicker("PERSISTENT").orElseThrow();
		Transcript transcript = this.transcriptRepository.save(new Transcript(company, 2099, 1, "Quoted line."));
		Promise promise = this.promiseRepository.save(new Promise(transcript, "Keep the quote.", PromiseImportance.MEDIUM));
		StatementReference quote = this.statementReferenceRepository
			.save(new StatementReference(transcript, "Quoted line.", 2099, 1));
		PromiseEvent created = new PromiseEvent(promise, "CREATED", null, "Keep the quote.", null,
				Instant.parse("2026-11-18T00:00:00Z"));
		created.getStatements().add(quote);
		this.promiseEventRepository.save(created);
		this.entityManager.flush();

		assertThatThrownBy(() -> this.jdbcTemplate.update("DELETE FROM statement_references WHERE id = ?",
				quote.getId().toString()))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasStackTraceContaining("fk_promise_event_statements_reference");
	}

}
