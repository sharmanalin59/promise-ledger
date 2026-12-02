package com.promiseledger.development;

import java.math.BigDecimal;
import java.util.UUID;

import com.promiseledger.promise.Promise;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "promise_developments", uniqueConstraints = @UniqueConstraint(name = "uk_promise_developments",
		columnNames = { "promise_id", "development_id", "relationship_type" }))
public class PromiseDevelopment {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "promise_id", nullable = false, updatable = false)
	private Promise promise;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "development_id", nullable = false, updatable = false)
	private CompanyDevelopment development;

	@Column(name = "relationship_type", nullable = false, length = 20)
	private String relationshipType;

	@Column(name = "explanation", columnDefinition = "text")
	private String explanation;

	@Column(name = "confidence", precision = 5, scale = 4)
	private BigDecimal confidence;

	@Column(name = "attribution", length = 30)
	private String attribution;

	protected PromiseDevelopment() {
	}

	public PromiseDevelopment(Promise promise, CompanyDevelopment development, String relationshipType,
			String explanation, BigDecimal confidence) {
		this.promise = promise;
		this.development = development;
		this.relationshipType = relationshipType;
		this.explanation = explanation;
		this.confidence = confidence;
	}

	public UUID getId() {
		return id;
	}

	public Promise getPromise() {
		return promise;
	}

	public String getRelationshipType() {
		return relationshipType;
	}

	public String getAttribution() {
		return attribution;
	}

	public void setAttribution(String attribution) {
		this.attribution = attribution;
	}

	public String getExplanation() {
		return explanation;
	}

}
