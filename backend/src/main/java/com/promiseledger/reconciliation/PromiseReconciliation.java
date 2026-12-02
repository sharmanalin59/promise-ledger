package com.promiseledger.reconciliation;

import java.time.Instant;
import java.util.UUID;

import com.promiseledger.promise.Promise;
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
@Table(name = "promise_reconciliations")
public class PromiseReconciliation {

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
	@JoinColumn(name = "promise_id")
	private Promise promise;

	@Column(name = "retrieval_mode", nullable = false, length = 20)
	private String retrievalMode;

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

	protected PromiseReconciliation() {
	}

	public PromiseReconciliation(StatementReference statementReference, String outcome, Promise promise,
			String retrievalMode, int candidateCount, String reason, UUID runId) {
		this.statementReference = statementReference;
		this.outcome = outcome;
		this.promise = promise;
		this.retrievalMode = retrievalMode;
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

	public Promise getPromise() {
		return promise;
	}

	public String getRetrievalMode() {
		return retrievalMode;
	}

	public int getCandidateCount() {
		return candidateCount;
	}

	public String getReason() {
		return reason;
	}

	public StatementReference getStatementReference() {
		return this.statementReference;
	}

}
