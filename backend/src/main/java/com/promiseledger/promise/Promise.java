package com.promiseledger.promise;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.promiseledger.transcript.Transcript;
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
@Table(name = "promises")
public class Promise {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "transcript_id", nullable = false)
	private Transcript transcript;

	@Column(name = "statement", nullable = false, columnDefinition = "text")
	private String statement;

	@Column(name = "source_quote", columnDefinition = "text")
	private String sourceQuote;

	@Column(name = "category", length = 100)
	private String category;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "importance", nullable = false, length = 20)
	private PromiseImportance importance;

	@Column(name = "progress_percent", precision = 5, scale = 2)
	private BigDecimal progressPercent;

	@Column(name = "timeframe")
	private String timeframe;

	@Column(name = "target")
	private String target;

	@Column(name = "metric")
	private String metric;

	@Column(name = "project")
	private String project;

	@Column(name = "segment")
	private String segment;

	@Column(name = "deadline")
	private LocalDate deadline;

	@Column(name = "origin_date")
	private LocalDate originDate;

	@Column(name = "origin_date_precision", length = 20)
	private String originDatePrecision;

	@Column(name = "discovered_at", nullable = false)
	private Instant discoveredAt;

	@Column(name = "lifecycle_status", nullable = false, length = 20)
	private String lifecycleStatus = "OPEN";

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private PromiseStatus status = PromiseStatus.OPEN;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Promise() {
	}

	public Promise(Transcript transcript, String statement, PromiseImportance importance) {
		this.transcript = transcript;
		this.statement = statement;
		this.importance = importance;
		this.discoveredAt = Instant.now();
	}

	@PrePersist
	void prepareLifecycle() {
		if (this.lifecycleStatus == null) {
			this.lifecycleStatus = "OPEN";
		}
		if (this.discoveredAt == null) {
			this.discoveredAt = Instant.now();
		}
	}

	public UUID getId() {
		return id;
	}

	public Transcript getTranscript() {
		return transcript;
	}

	public String getStatement() {
		return statement;
	}

	public String getSourceQuote() {
		return sourceQuote;
	}

	public void setSourceQuote(String sourceQuote) {
		this.sourceQuote = sourceQuote;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}

	public PromiseImportance getImportance() {
		return importance;
	}

	public BigDecimal getProgressPercent() {
		return progressPercent;
	}

	public void setProgressPercent(BigDecimal progressPercent) {
		this.progressPercent = progressPercent;
	}

	public String getTimeframe() {
		return timeframe;
	}

	public void setTimeframe(String timeframe) {
		this.timeframe = timeframe;
	}

	public PromiseStatus getStatus() {
		return status;
	}

	public void setStatus(PromiseStatus status) {
		this.status = status;
	}

	public String getLifecycleStatus() {
		return lifecycleStatus;
	}

	public void setLifecycleStatus(String lifecycleStatus) {
		this.lifecycleStatus = lifecycleStatus;
	}

	public void setStatement(String statement) {
		this.statement = statement;
	}

	public String getProject() {
		return project;
	}

	public void setProject(String project) {
		this.project = project;
	}

	public String getSegment() {
		return segment;
	}

	public void setSegment(String segment) {
		this.segment = segment;
	}

	public String getMetric() {
		return metric;
	}

	public void setMetric(String metric) {
		this.metric = metric;
	}

	public void setDeadline(LocalDate deadline) {
		this.deadline = deadline;
	}

	public Instant getDiscoveredAt() {
		return discoveredAt;
	}

	public LocalDate getDeadline() {
		return deadline;
	}

	public LocalDate getOriginDate() {
		return originDate;
	}

	public void setOriginDate(LocalDate originDate) {
		this.originDate = originDate;
	}

	public String getOriginDatePrecision() {
		return originDatePrecision;
	}

	public void setOriginDatePrecision(String originDatePrecision) {
		this.originDatePrecision = originDatePrecision;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
