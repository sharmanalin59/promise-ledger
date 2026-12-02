package com.promiseledger.reconciliation;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "company_id", length = 36, nullable = false, updatable = false)
	private UUID companyId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "transcript_id", length = 36, nullable = false, updatable = false)
	private UUID transcriptId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "extraction_run_id", length = 36)
	private UUID extractionRunId;

	@Column(name = "fiscal_year", nullable = false)
	private int fiscalYear;

	@Column(name = "fiscal_quarter", nullable = false)
	private int fiscalQuarter;

	@Column(name = "trigger_reason", nullable = false, length = 40)
	private String triggerReason;

	@Column(name = "status", nullable = false, length = 20)
	private String status;

	@Column(name = "error_detail", columnDefinition = "text")
	private String errorDetail;

	@Column(name = "search_summary", columnDefinition = "text")
	private String searchSummary;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Column(name = "statements_considered", nullable = false)
	private int statementsConsidered;

	@Column(name = "candidates_retrieved", nullable = false)
	private int candidatesRetrieved;

	@Column(name = "accepted_count", nullable = false)
	private int acceptedCount;

	@Column(name = "unrelated_count", nullable = false)
	private int unrelatedCount;

	@Column(name = "uncertain_count", nullable = false)
	private int uncertainCount;

	@Column(name = "created_count", nullable = false)
	private int createdCount;

	@Column(name = "skipped_count", nullable = false)
	private int skippedCount;

	@Column(name = "failure_count", nullable = false)
	private int failureCount;

	protected ReconciliationRun() {
	}

	public ReconciliationRun(UUID id, UUID companyId, UUID transcriptId, UUID extractionRunId, int fiscalYear,
			int fiscalQuarter, String triggerReason) {
		this.id = id;
		this.companyId = companyId;
		this.transcriptId = transcriptId;
		this.extractionRunId = extractionRunId;
		this.fiscalYear = fiscalYear;
		this.fiscalQuarter = fiscalQuarter;
		this.triggerReason = triggerReason;
		this.status = "RUNNING";
		this.startedAt = Instant.now();
	}

	public UUID getId() {
		return this.id;
	}

	public UUID getCompanyId() {
		return this.companyId;
	}

	public UUID getTranscriptId() {
		return this.transcriptId;
	}

	public UUID getExtractionRunId() {
		return this.extractionRunId;
	}

	public int getFiscalYear() {
		return this.fiscalYear;
	}

	public int getFiscalQuarter() {
		return this.fiscalQuarter;
	}

	public String getTriggerReason() {
		return this.triggerReason;
	}

	public String getStatus() {
		return this.status;
	}

	public String getErrorDetail() {
		return this.errorDetail;
	}

	public String getSearchSummary() {
		return this.searchSummary;
	}

	public void setSearchSummary(String searchSummary) {
		this.searchSummary = searchSummary;
	}

	public Instant getStartedAt() {
		return this.startedAt;
	}

	public Instant getFinishedAt() {
		return this.finishedAt;
	}

	public int getStatementsConsidered() {
		return this.statementsConsidered;
	}

	public int getCandidatesRetrieved() {
		return this.candidatesRetrieved;
	}

	public int getAcceptedCount() {
		return this.acceptedCount;
	}

	public int getUnrelatedCount() {
		return this.unrelatedCount;
	}

	public int getUncertainCount() {
		return this.uncertainCount;
	}

	public int getCreatedCount() {
		return this.createdCount;
	}

	public int getSkippedCount() {
		return this.skippedCount;
	}

	public int getFailureCount() {
		return this.failureCount;
	}

	public void finish(String status, String errorDetail, int statementsConsidered, int candidatesRetrieved,
			int acceptedCount, int unrelatedCount, int uncertainCount, int createdCount, int skippedCount,
			int failureCount) {
		this.status = status;
		this.errorDetail = errorDetail;
		this.finishedAt = Instant.now();
		this.statementsConsidered = statementsConsidered;
		this.candidatesRetrieved = candidatesRetrieved;
		this.acceptedCount = acceptedCount;
		this.unrelatedCount = unrelatedCount;
		this.uncertainCount = uncertainCount;
		this.createdCount = createdCount;
		this.skippedCount = skippedCount;
		this.failureCount = failureCount;
	}

}
