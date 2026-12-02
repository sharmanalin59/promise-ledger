package com.promiseledger.reconciliation;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "reconciliation_run_scans")
public class ReconciliationRunScan {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "run_id", length = 36, nullable = false, updatable = false)
	private UUID runId;

	@Column(name = "direction", nullable = false, length = 10)
	private String direction;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "transcript_id", length = 36, nullable = false)
	private UUID transcriptId;

	@Column(name = "fiscal_year", nullable = false)
	private int fiscalYear;

	@Column(name = "fiscal_quarter", nullable = false)
	private int fiscalQuarter;

	protected ReconciliationRunScan() {
	}

	public ReconciliationRunScan(UUID runId, String direction, UUID transcriptId, int fiscalYear, int fiscalQuarter) {
		this.id = UUID.randomUUID();
		this.runId = runId;
		this.direction = direction;
		this.transcriptId = transcriptId;
		this.fiscalYear = fiscalYear;
		this.fiscalQuarter = fiscalQuarter;
	}

	public UUID getId() {
		return this.id;
	}

	public UUID getRunId() {
		return this.runId;
	}

	public String getDirection() {
		return this.direction;
	}

	public UUID getTranscriptId() {
		return this.transcriptId;
	}

	public int getFiscalYear() {
		return this.fiscalYear;
	}

	public int getFiscalQuarter() {
		return this.fiscalQuarter;
	}

}
