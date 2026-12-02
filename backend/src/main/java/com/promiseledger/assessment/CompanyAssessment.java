package com.promiseledger.assessment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.promiseledger.company.Company;
import com.promiseledger.transcript.ContentHash;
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
@Table(name = "company_assessments", uniqueConstraints = @UniqueConstraint(name = "uk_company_assessments_version",
		columnNames = { "company_id", "assessment_type", "period_start", "period_end", "version" }))
public class CompanyAssessment {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "company_id", nullable = false, updatable = false)
	private Company company;

	@Column(name = "assessment_type", nullable = false, length = 40)
	private String assessmentType;

	@Column(name = "period_start", nullable = false)
	private LocalDate periodStart;

	@Column(name = "period_end", nullable = false)
	private LocalDate periodEnd;

	@Column(name = "generated_at", nullable = false)
	private Instant generatedAt;

	@Column(name = "version", nullable = false)
	private int version;

	@Column(name = "summary", nullable = false, columnDefinition = "text")
	private String summary;

	@Column(name = "business_direction", columnDefinition = "text")
	private String businessDirection;

	@Column(name = "key_changes", columnDefinition = "text")
	private String keyChanges;

	@Column(name = "inferred_meaning", columnDefinition = "text")
	private String inferredMeaning;

	@Column(name = "risks", columnDefinition = "text")
	private String risks;

	@Column(name = "opportunities", columnDefinition = "text")
	private String opportunities;

	@Column(name = "review_status", nullable = false, length = 20)
	private String reviewStatus;

	@Column(name = "run_key", nullable = false, length = 64)
	private String runKey;

	@Column(name = "regeneration_reason", columnDefinition = "text")
	private String regenerationReason;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "trigger_transcript_id", length = 36)
	private UUID triggerTranscriptId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "trigger_run_id", length = 36)
	private UUID triggerRunId;

	@Column(name = "superseded_version")
	private Integer supersededVersion;

	protected CompanyAssessment() {
	}

	public CompanyAssessment(Company company, String assessmentType, LocalDate periodStart, LocalDate periodEnd,
			Instant generatedAt, int version, String summary, String reviewStatus) {
		this.company = company;
		this.assessmentType = assessmentType;
		this.periodStart = periodStart;
		this.periodEnd = periodEnd;
		this.generatedAt = generatedAt;
		this.version = version;
		this.summary = summary;
		this.reviewStatus = reviewStatus;
		this.runKey = ContentHash.sha256(assessmentType + "|" + periodStart + "|" + periodEnd + "|" + version + "|"
				+ summary);
	}

	public UUID getId() {
		return id;
	}

	public int getVersion() {
		return version;
	}

	public String getAssessmentType() {
		return assessmentType;
	}

	public LocalDate getPeriodStart() {
		return periodStart;
	}

	public LocalDate getPeriodEnd() {
		return periodEnd;
	}

	public Instant getGeneratedAt() {
		return generatedAt;
	}

	public String getSummary() {
		return summary;
	}

	public String getBusinessDirection() {
		return businessDirection;
	}

	public String getKeyChanges() {
		return keyChanges;
	}

	public String getInferredMeaning() {
		return inferredMeaning;
	}

	public String getRisks() {
		return risks;
	}

	public String getOpportunities() {
		return opportunities;
	}

	public String getReviewStatus() {
		return reviewStatus;
	}

	public String getRunKey() {
		return runKey;
	}

	public void setRunKey(String runKey) {
		this.runKey = runKey;
	}

	public void setBusinessDirection(String businessDirection) {
		this.businessDirection = businessDirection;
	}

	public void setKeyChanges(String keyChanges) {
		this.keyChanges = keyChanges;
	}

	public void setInferredMeaning(String inferredMeaning) {
		this.inferredMeaning = inferredMeaning;
	}

	public void setRisks(String risks) {
		this.risks = risks;
	}

	public void setOpportunities(String opportunities) {
		this.opportunities = opportunities;
	}

	public String getRegenerationReason() {
		return this.regenerationReason;
	}

	public void setRegenerationReason(String regenerationReason) {
		this.regenerationReason = regenerationReason;
	}

	public UUID getTriggerTranscriptId() {
		return this.triggerTranscriptId;
	}

	public void setTriggerTranscriptId(UUID triggerTranscriptId) {
		this.triggerTranscriptId = triggerTranscriptId;
	}

	public UUID getTriggerRunId() {
		return this.triggerRunId;
	}

	public void setTriggerRunId(UUID triggerRunId) {
		this.triggerRunId = triggerRunId;
	}

	public Integer getSupersededVersion() {
		return this.supersededVersion;
	}

	public void setSupersededVersion(Integer supersededVersion) {
		this.supersededVersion = supersededVersion;
	}

}
