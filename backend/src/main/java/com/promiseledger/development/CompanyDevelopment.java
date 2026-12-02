package com.promiseledger.development;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.promiseledger.company.Company;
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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "company_developments")
public class CompanyDevelopment {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "company_id", nullable = false)
	private Company company;

	@Column(name = "development_type", nullable = false, length = 100)
	private String developmentType;

	@Column(name = "status", nullable = false, length = 20)
	private String status;

	@Column(name = "impact_direction", length = 20)
	private String impactDirection;

	@Column(name = "impact_areas", columnDefinition = "text")
	private String impactAreas;

	@Column(name = "event_date")
	private LocalDate eventDate;

	@Column(name = "first_reported_date")
	private LocalDate firstReportedDate;

	@Column(name = "first_reported_precision", length = 20)
	private String firstReportedPrecision;

	@Column(name = "latest_activity_date")
	private LocalDate latestActivityDate;

	@Column(name = "description", nullable = false, columnDefinition = "text")
	private String description;

	@Column(name = "attribution", length = 30)
	private String attribution;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected CompanyDevelopment() {
	}

	public CompanyDevelopment(Company company, String developmentType, String status, String description) {
		this.company = company;
		this.developmentType = developmentType;
		this.status = status;
		this.description = description;
	}

	public UUID getId() {
		return id;
	}

	public UUID getCompanyId() {
		return this.company.getId();
	}

	public String getDevelopmentType() {
		return developmentType;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getDescription() {
		return description;
	}

	public String getImpactDirection() {
		return impactDirection;
	}

	public String getImpactAreas() {
		return impactAreas;
	}

	public LocalDate getFirstReportedDate() {
		return firstReportedDate;
	}

	public String getAttribution() {
		return attribution;
	}

	public void setAttribution(String attribution) {
		this.attribution = attribution;
	}

	public void setImpactDirection(String impactDirection) {
		this.impactDirection = impactDirection;
	}

	public void setImpactAreas(String impactAreas) {
		this.impactAreas = impactAreas;
	}

	public void setEventDate(LocalDate eventDate) {
		this.eventDate = eventDate;
	}

	public void setFirstReportedDate(LocalDate firstReportedDate) {
		this.firstReportedDate = firstReportedDate;
	}

	public String getFirstReportedPrecision() {
		return firstReportedPrecision;
	}

	public void setFirstReportedPrecision(String firstReportedPrecision) {
		this.firstReportedPrecision = firstReportedPrecision;
	}

	public LocalDate getLatestActivityDate() {
		return latestActivityDate;
	}

	public void setLatestActivityDate(LocalDate latestActivityDate) {
		this.latestActivityDate = latestActivityDate;
	}

}
