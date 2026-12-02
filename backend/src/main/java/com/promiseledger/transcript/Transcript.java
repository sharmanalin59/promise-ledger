package com.promiseledger.transcript;

import java.time.Instant;
import java.util.UUID;

import com.promiseledger.company.Company;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "transcripts")
public class Transcript {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "company_id", nullable = false)
	private Company company;

	@Column(name = "fiscal_year", nullable = false)
	private int fiscalYear;

	@Column(name = "fiscal_quarter", nullable = false)
	private int fiscalQuarter;

	@Column(name = "text", nullable = false, columnDefinition = "text")
	private String text;

	@Column(name = "content_hash", nullable = false, length = 64)
	private String contentHash;

	@Column(name = "ingestion_status", nullable = false, length = 20)
	private String ingestionStatus = "STORED";

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "extraction_status", nullable = false, length = 20)
	private ExtractionStatus extractionStatus = ExtractionStatus.NOT_EXTRACTED;

	@Column(name = "extraction_error", columnDefinition = "text")
	private String extractionError;

	protected Transcript() {
	}

	public Transcript(Company company, int fiscalYear, int fiscalQuarter, String text) {
		this.company = company;
		this.fiscalYear = fiscalYear;
		this.fiscalQuarter = fiscalQuarter;
		this.text = text;
		this.contentHash = ContentHash.sha256(text);
	}

	@PrePersist
	void prepareSource() {
		if (this.contentHash == null && this.text != null) {
			this.contentHash = ContentHash.sha256(this.text);
		}
		if (this.ingestionStatus == null) {
			this.ingestionStatus = "STORED";
		}
	}

	public UUID getId() {
		return id;
	}

	public Company getCompany() {
		return company;
	}

	public int getFiscalYear() {
		return fiscalYear;
	}

	public int getFiscalQuarter() {
		return fiscalQuarter;
	}

	public String getText() {
		return text;
	}

	public String getContentHash() {
		return contentHash;
	}

	public String getIngestionStatus() {
		return ingestionStatus;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public ExtractionStatus getExtractionStatus() {
		return extractionStatus;
	}

	public void setExtractionStatus(ExtractionStatus extractionStatus) {
		this.extractionStatus = extractionStatus;
	}

	public String getExtractionError() {
		return extractionError;
	}

	public void setExtractionError(String extractionError) {
		this.extractionError = extractionError;
	}

}
