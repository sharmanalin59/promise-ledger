package com.promiseledger.promise;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.statement.StatementReference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "promise_relationships", uniqueConstraints = @UniqueConstraint(name = "uk_promise_relationships",
		columnNames = { "from_promise_id", "to_promise_id", "relationship_type" }))
public class PromiseRelationship {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "from_promise_id", nullable = false, updatable = false)
	private Promise fromPromise;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "to_promise_id", nullable = false, updatable = false)
	private Promise toPromise;

	@Column(name = "relationship_type", nullable = false, length = 32)
	private String relationshipType;

	@Column(name = "explanation", columnDefinition = "text")
	private String explanation;

	@Column(name = "attribution", nullable = false, length = 20)
	private String attribution;

	@Column(name = "review_status", nullable = false, length = 20)
	private String reviewStatus;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "reconciliation_run_id", length = 36)
	private UUID reconciliationRunId;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@ManyToMany
	@JoinTable(name = "promise_relationship_statements",
			joinColumns = @JoinColumn(name = "promise_relationship_id"),
			inverseJoinColumns = @JoinColumn(name = "statement_reference_id"))
	private Set<StatementReference> statements = new HashSet<>();

	protected PromiseRelationship() {
	}

	public PromiseRelationship(Promise fromPromise, Promise toPromise, String relationshipType, String explanation,
			String attribution, String reviewStatus, UUID reconciliationRunId) {
		this.fromPromise = fromPromise;
		this.toPromise = toPromise;
		this.relationshipType = relationshipType;
		this.explanation = explanation;
		this.attribution = attribution;
		this.reviewStatus = reviewStatus;
		this.reconciliationRunId = reconciliationRunId;
	}

	public UUID getId() {
		return id;
	}

	public Promise getFromPromise() {
		return fromPromise;
	}

	public Promise getToPromise() {
		return toPromise;
	}

	public String getRelationshipType() {
		return relationshipType;
	}

	public String getExplanation() {
		return explanation;
	}

	public String getAttribution() {
		return attribution;
	}

	public String getReviewStatus() {
		return reviewStatus;
	}

	public Set<StatementReference> getStatements() {
		return statements;
	}

}
