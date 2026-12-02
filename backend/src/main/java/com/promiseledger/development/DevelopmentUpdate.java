package com.promiseledger.development;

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
@Table(name = "company_development_updates")
public class DevelopmentUpdate {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "development_id", nullable = false, updatable = false)
	private CompanyDevelopment development;

	@Column(name = "reported_at", nullable = false)
	private Instant reportedAt;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@Column(name = "date_precision", length = 20)
	private String datePrecision;

	@Column(name = "summary", nullable = false, columnDefinition = "text")
	private String summary;

	@Column(name = "attribution", length = 30)
	private String attribution;

	@ManyToMany
	@JoinTable(name = "company_development_update_statements",
			joinColumns = @JoinColumn(name = "development_update_id"),
			inverseJoinColumns = @JoinColumn(name = "statement_reference_id"))
	private Set<StatementReference> statements = new HashSet<>();

	protected DevelopmentUpdate() {
	}

	public DevelopmentUpdate(CompanyDevelopment development, Instant reportedAt, String summary) {
		this.development = development;
		this.reportedAt = reportedAt;
		this.summary = summary;
	}

	public UUID getId() {
		return id;
	}

	public CompanyDevelopment getDevelopment() {
		return development;
	}

	public Instant getReportedAt() {
		return reportedAt;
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

	public String getSummary() {
		return summary;
	}

	public String getAttribution() {
		return attribution;
	}

	public void setAttribution(String attribution) {
		this.attribution = attribution;
	}

	public Set<StatementReference> getStatements() {
		return statements;
	}

}
