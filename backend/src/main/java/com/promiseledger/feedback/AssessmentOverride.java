package com.promiseledger.feedback;

import java.time.Instant;
import java.util.UUID;

import com.promiseledger.user.User;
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
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "assessment_overrides")
public class AssessmentOverride {

	static final String SOURCE = "ANALYST";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false, updatable = false)
	private User user;

	@Column(name = "target_type", nullable = false, length = 40, updatable = false)
	private String targetType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "target_id", length = 36, nullable = false, updatable = false)
	private UUID targetId;

	@Column(name = "note", columnDefinition = "text")
	private String note;

	@Column(name = "progress", length = 40)
	private String progress;

	@Column(name = "outcome", length = 40)
	private String outcome;

	@Column(name = "lifecycle_status", length = 20)
	private String lifecycleStatus;

	@Column(name = "summary", columnDefinition = "text")
	private String summary;

	@Column(name = "business_direction", columnDefinition = "text")
	private String businessDirection;

	@Column(name = "key_changes", columnDefinition = "text")
	private String keyChanges;

	@Column(name = "risks", columnDefinition = "text")
	private String risks;

	@Column(name = "opportunities", columnDefinition = "text")
	private String opportunities;

	@Column(name = "source", nullable = false, length = 20, updatable = false)
	private String source = SOURCE;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AssessmentOverride() {
	}

	public AssessmentOverride(User user, String targetType, UUID targetId, String note, String progress, String outcome,
			String lifecycleStatus, String summary, String businessDirection, String keyChanges, String risks,
			String opportunities) {
		this.user = user;
		this.targetType = targetType;
		this.targetId = targetId;
		this.note = note;
		this.progress = progress;
		this.outcome = outcome;
		this.lifecycleStatus = lifecycleStatus;
		this.summary = summary;
		this.businessDirection = businessDirection;
		this.keyChanges = keyChanges;
		this.risks = risks;
		this.opportunities = opportunities;
		this.source = SOURCE;
	}

	public UUID getId() {
		return id;
	}

	public User getUser() {
		return user;
	}

	public String getTargetType() {
		return targetType;
	}

	public UUID getTargetId() {
		return targetId;
	}

	public String getNote() {
		return note;
	}

	public String getProgress() {
		return progress;
	}

	public String getOutcome() {
		return outcome;
	}

	public String getLifecycleStatus() {
		return lifecycleStatus;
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

	public String getRisks() {
		return risks;
	}

	public String getOpportunities() {
		return opportunities;
	}

	public String getSource() {
		return source;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
