package com.promiseledger.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.transcript.ContentHash;
import com.promiseledger.transcript.Transcript;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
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
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "statement_references")
public class StatementReference {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "source_document_id", nullable = false, updatable = false)
	private Transcript sourceDocument;

	@Column(name = "exact_text", nullable = false, updatable = false, columnDefinition = "text")
	private String exactText;

	@Column(name = "quote_hash", nullable = false, updatable = false, length = 64)
	private String quoteHash;

	@Column(name = "speaker")
	private String speaker;

	@Column(name = "speaker_role")
	private String speakerRole;

	@Column(name = "fiscal_year", nullable = false)
	private int fiscalYear;

	@Column(name = "fiscal_quarter", nullable = false)
	private int fiscalQuarter;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@Column(name = "date_precision", length = 20)
	private String datePrecision;

	@Column(name = "source_location")
	private String sourceLocation;

	@Column(name = "attribution", length = 20)
	private String attribution;

	@Column(name = "interpretation", columnDefinition = "text")
	private String interpretation;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "extraction_run_id", length = 36)
	private UUID extractionRunId;

	@Column(name = "extraction_metadata", columnDefinition = "text")
	private String extractionMetadata;

	@Column(name = "confidence", precision = 5, scale = 4)
	private BigDecimal confidence;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "statement_reference_categories",
			joinColumns = @JoinColumn(name = "statement_reference_id"))
	@Column(name = "category", nullable = false, length = 40)
	private Set<String> categories = new HashSet<>();

	protected StatementReference() {
	}

	public StatementReference(Transcript sourceDocument, String exactText, int fiscalYear, int fiscalQuarter) {
		this.sourceDocument = sourceDocument;
		this.exactText = exactText;
		this.quoteHash = ContentHash.sha256(exactText.strip());
		this.fiscalYear = fiscalYear;
		this.fiscalQuarter = fiscalQuarter;
	}

	@PrePersist
	void prepareIdentity() {
		if (this.quoteHash == null && this.exactText != null) {
			this.quoteHash = ContentHash.sha256(this.exactText.strip());
		}
		if (this.effectiveDate == null) {
			ReportingDate.Value reported = ReportingDate.quarter(this.fiscalYear, this.fiscalQuarter);
			this.effectiveDate = reported.date();
			this.datePrecision = reported.precision();
		}
		else if (this.datePrecision == null) {
			this.datePrecision = ReportingDate.QUARTER;
		}
	}

	public UUID getId() {
		return id;
	}

	public Transcript getSourceDocument() {
		return sourceDocument;
	}

	public String getExactText() {
		return exactText;
	}

	public String getQuoteHash() {
		return quoteHash;
	}

	public int getFiscalYear() {
		return fiscalYear;
	}

	public int getFiscalQuarter() {
		return fiscalQuarter;
	}

	public LocalDate getEffectiveDate() {
		return effectiveDate;
	}

	public String getDatePrecision() {
		return datePrecision;
	}

	public void setEffectiveDate(LocalDate effectiveDate, String datePrecision) {
		this.effectiveDate = effectiveDate;
		this.datePrecision = datePrecision;
	}

	public String getSpeaker() {
		return speaker;
	}

	public void setSpeaker(String speaker) {
		this.speaker = speaker;
	}

	public String getSpeakerRole() {
		return speakerRole;
	}

	public void setSpeakerRole(String speakerRole) {
		this.speakerRole = speakerRole;
	}

	public String getSourceLocation() {
		return sourceLocation;
	}

	public void setSourceLocation(String sourceLocation) {
		this.sourceLocation = sourceLocation;
	}

	public String getAttribution() {
		return attribution;
	}

	public void setAttribution(String attribution) {
		this.attribution = attribution;
	}

	public String getInterpretation() {
		return interpretation;
	}

	public void setInterpretation(String interpretation) {
		this.interpretation = interpretation;
	}

	public UUID getExtractionRunId() {
		return extractionRunId;
	}

	public void setExtractionRunId(UUID extractionRunId) {
		this.extractionRunId = extractionRunId;
	}

	public BigDecimal getConfidence() {
		return confidence;
	}

	public void setExtractionMetadata(String extractionMetadata) {
		this.extractionMetadata = extractionMetadata;
	}

	public void setConfidence(BigDecimal confidence) {
		this.confidence = confidence;
	}

	public Set<String> getCategories() {
		return categories;
	}

}
