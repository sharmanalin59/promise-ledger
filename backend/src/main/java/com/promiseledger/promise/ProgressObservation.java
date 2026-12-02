package com.promiseledger.promise;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "promise_progress")
public class ProgressObservation {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "promise_id")
	private Promise promise;

	@Column(name = "observed_at", nullable = false)
	private Instant observedAt;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@Column(name = "date_precision", length = 20)
	private String datePrecision;

	@Column(name = "summary", nullable = false, columnDefinition = "text")
	private String summary;

	@Column(name = "progress_percent", precision = 5, scale = 2)
	private BigDecimal progressPercent;

	@ManyToMany
	@JoinTable(name = "promise_progress_statements",
			joinColumns = @JoinColumn(name = "progress_observation_id"),
			inverseJoinColumns = @JoinColumn(name = "statement_reference_id"))
	private Set<StatementReference> statements = new HashSet<>();

	protected ProgressObservation() {
	}

	public ProgressObservation(Promise promise, Instant observedAt, String summary, BigDecimal progressPercent) {
		this.promise = promise;
		this.observedAt = observedAt;
		this.summary = summary;
		this.progressPercent = progressPercent;
	}

	public UUID getId() {
		return id;
	}

	public Instant getObservedAt() {
		return observedAt;
	}

	public String getSummary() {
		return summary;
	}

	public BigDecimal getProgressPercent() {
		return progressPercent;
	}

	public Set<StatementReference> getStatements() {
		return statements;
	}

	public Promise getPromise() {
		return this.promise;
	}

	public void attachPromise(Promise promise) {
		if (this.promise == null) {
			this.promise = promise;
		}
	}

	public void setProgressPercent(BigDecimal progressPercent) {
		this.progressPercent = progressPercent;
	}

	public LocalDate getEffectiveDate() {
		return effectiveDate;
	}

	public String getDatePrecision() {
		return datePrecision;
	}

	public void setReportedDate(LocalDate effectiveDate, String datePrecision) {
		this.effectiveDate = effectiveDate;
		this.datePrecision = datePrecision;
	}

}
