package com.promiseledger.promise;

import java.time.Instant;
import java.time.LocalDate;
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
@Table(name = "promise_events")
public class PromiseEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "promise_id", nullable = false, updatable = false)
	private Promise promise;

	@Column(name = "event_type", nullable = false, length = 32)
	private String eventType;

	@Column(name = "previous_terms", columnDefinition = "text")
	private String previousTerms;

	@Column(name = "new_terms", columnDefinition = "text")
	private String newTerms;

	@Column(name = "reason", columnDefinition = "text")
	private String reason;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@Column(name = "date_precision", length = 20)
	private String datePrecision;

	@ManyToMany
	@JoinTable(name = "promise_event_statements",
			joinColumns = @JoinColumn(name = "promise_event_id"),
			inverseJoinColumns = @JoinColumn(name = "statement_reference_id"))
	private Set<StatementReference> statements = new HashSet<>();

	protected PromiseEvent() {
	}

	public PromiseEvent(Promise promise, String eventType, String previousTerms, String newTerms, String reason,
			Instant occurredAt) {
		this.promise = promise;
		this.eventType = eventType;
		this.previousTerms = previousTerms;
		this.newTerms = newTerms;
		this.reason = reason;
		this.occurredAt = occurredAt;
	}

	public UUID getId() {
		return id;
	}

	public Promise getPromise() {
		return promise;
	}

	public String getEventType() {
		return eventType;
	}

	public String getPreviousTerms() {
		return previousTerms;
	}

	public String getNewTerms() {
		return newTerms;
	}

	public String getReason() {
		return reason;
	}

	public void setReportedDate(LocalDate effectiveDate, String datePrecision) {
		this.effectiveDate = effectiveDate;
		this.datePrecision = datePrecision;
	}

	public LocalDate getEffectiveDate() {
		return effectiveDate;
	}

	public String getDatePrecision() {
		return datePrecision;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public Set<StatementReference> getStatements() {
		return statements;
	}

}
