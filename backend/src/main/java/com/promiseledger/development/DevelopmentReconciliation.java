package com.promiseledger.development;

import java.time.Instant;
import java.util.UUID;

import com.promiseledger.statement.StatementReference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "development_reconciliations")
public class DevelopmentReconciliation {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "statement_reference_id", nullable = false, updatable = false)
	private StatementReference statementReference;

	@Column(name = "outcome", nullable = false, length = 40)
	private String outcome;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "development_id")
	private CompanyDevelopment development;

	@Column(name = "attribution", length = 30)
	private String attribution;

	@Column(name = "candidate_count", nullable = false)
	private int candidateCount;

	@Column(name = "reason", columnDefinition = "text")
	private String reason;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "run_id", length = 36)
	private UUID runId;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected DevelopmentReconciliation() {
	}

	public DevelopmentReconciliation(StatementReference statementReference, String outcome,
			CompanyDevelopment development, String attribution, int candidateCount, String reason, UUID runId) {
		this.statementReference = statementReference;
		this.outcome = outcome;
		this.development = development;
		this.attribution = attribution;
		this.candidateCount = candidateCount;
		this.reason = reason;
		this.runId = runId;
	}

	public UUID getId() {
		return id;
	}

	public String getOutcome() {
		return outcome;
	}

	public CompanyDevelopment getDevelopment() {
		return development;
	}

	public String getAttribution() {
		return attribution;
	}

	public int getCandidateCount() {
		return candidateCount;
	}

	public StatementReference getStatementReference() {
		return this.statementReference;
	}

	public String getReason() {
		return this.reason;
	}

}
