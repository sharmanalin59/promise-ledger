package com.promiseledger.development;

import java.time.Instant;
import java.time.LocalDate;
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
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "promise_development_supports", uniqueConstraints = @UniqueConstraint(
		name = "uk_promise_development_supports", columnNames = { "promise_development_id",
				"company_development_update_id" }))
public class PromiseDevelopmentSupport {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "promise_development_id", nullable = false, updatable = false)
	private PromiseDevelopment promiseDevelopment;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "company_development_update_id", nullable = false, updatable = false)
	private DevelopmentUpdate developmentUpdate;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "statement_reference_id", nullable = false, updatable = false)
	private StatementReference statementReference;

	@Column(name = "explanation", columnDefinition = "text")
	private String explanation;

	@Column(name = "attribution", length = 30)
	private String attribution;

	@Column(name = "impact_direction", length = 20)
	private String impactDirection;

	@Column(name = "impact_areas", columnDefinition = "text")
	private String impactAreas;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected PromiseDevelopmentSupport() {
	}

	public PromiseDevelopmentSupport(PromiseDevelopment promiseDevelopment, DevelopmentUpdate developmentUpdate,
			StatementReference statementReference, String explanation, String attribution, String impactDirection,
			String impactAreas, LocalDate effectiveDate) {
		this.promiseDevelopment = promiseDevelopment;
		this.developmentUpdate = developmentUpdate;
		this.statementReference = statementReference;
		this.explanation = explanation;
		this.attribution = attribution;
		this.impactDirection = impactDirection;
		this.impactAreas = impactAreas;
		this.effectiveDate = effectiveDate;
	}

}
