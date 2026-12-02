package com.promiseledger.assessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.promise.Promise;
import com.promiseledger.statement.StatementReference;
import com.promiseledger.transcript.ContentHash;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "promise_assessments", uniqueConstraints = @UniqueConstraint(name = "uk_promise_assessments_version",
		columnNames = { "promise_id", "period_start", "period_end", "version" }))
public class PromisePeriodAssessment {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "promise_id", nullable = false, updatable = false)
	private Promise promise;

	@Column(name = "period_start", nullable = false)
	private LocalDate periodStart;

	@Column(name = "period_end", nullable = false)
	private LocalDate periodEnd;

	@Column(name = "status", nullable = false, length = 40)
	private String status;

	@Column(name = "explanation", nullable = false, columnDefinition = "text")
	private String explanation;

	@Column(name = "confidence", precision = 5, scale = 4)
	private BigDecimal confidence;

	@Column(name = "uncertainty", columnDefinition = "text")
	private String uncertainty;

	@Column(name = "version", nullable = false)
	private int version;

	@Column(name = "generated_at", nullable = false)
	private Instant generatedAt;

	@Column(name = "lifecycle_status", nullable = false, length = 20)
	private String lifecycleStatus;

	@Column(name = "outcome", nullable = false, length = 40)
	private String outcome;

	@Column(name = "interpretation", columnDefinition = "text")
	private String interpretation;

	@Column(name = "attribution", length = 30)
	private String attribution;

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

	@ManyToMany
	@JoinTable(name = "promise_assessment_statements",
			joinColumns = @JoinColumn(name = "promise_assessment_id"),
			inverseJoinColumns = @JoinColumn(name = "statement_reference_id"))
	private Set<StatementReference> statements = new HashSet<>();

	protected PromisePeriodAssessment() {
	}

	public PromisePeriodAssessment(Promise promise, LocalDate periodStart, LocalDate periodEnd, String status,
			String explanation, int version, Instant generatedAt) {
		this.promise = promise;
		this.periodStart = periodStart;
		this.periodEnd = periodEnd;
		this.status = status;
		this.explanation = explanation;
		this.version = version;
		this.generatedAt = generatedAt;
		this.lifecycleStatus = "ACTIVE";
		this.outcome = "UNDETERMINED";
		this.runKey = ContentHash.sha256(periodStart + "|" + periodEnd + "|" + version + "|" + status + "|" + explanation);
	}

	public UUID getId() {
		return id;
	}

	public int getVersion() {
		return version;
	}

	public String getStatus() {
		return status;
	}

	public String getExplanation() {
		return explanation;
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

	public String getLifecycleStatus() {
		return lifecycleStatus;
	}

	public void setLifecycleStatus(String lifecycleStatus) {
		this.lifecycleStatus = lifecycleStatus;
	}

	public String getOutcome() {
		return outcome;
	}

	public void setOutcome(String outcome) {
		this.outcome = outcome;
	}

	public String getInterpretation() {
		return interpretation;
	}

	public void setInterpretation(String interpretation) {
		this.interpretation = interpretation;
	}

	public String getAttribution() {
		return attribution;
	}

	public void setAttribution(String attribution) {
		this.attribution = attribution;
	}

	public String getRunKey() {
		return runKey;
	}

	public void setRunKey(String runKey) {
		this.runKey = runKey;
	}

	public BigDecimal getConfidence() {
		return confidence;
	}

	public String getUncertainty() {
		return uncertainty;
	}

	public void setConfidence(BigDecimal confidence) {
		this.confidence = confidence;
	}

	public void setUncertainty(String uncertainty) {
		this.uncertainty = uncertainty;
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

	public Set<StatementReference> getStatements() {
		return statements;
	}

}
