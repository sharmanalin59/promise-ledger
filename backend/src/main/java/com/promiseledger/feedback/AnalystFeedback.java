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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "analyst_feedback")
public class AnalystFeedback {

	static final String SOURCE = "ANALYST";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false, updatable = false)
	private User user;

	@Column(name = "entity_type", nullable = false, length = 40, updatable = false)
	private String entityType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "entity_id", length = 36, nullable = false, updatable = false)
	private UUID entityId;

	@Column(name = "feedback_type", nullable = false, length = 40)
	private String feedbackType;

	@Column(name = "body", nullable = false, columnDefinition = "text")
	private String body;

	@Column(name = "source", nullable = false, length = 20, updatable = false)
	private String source = SOURCE;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AnalystFeedback() {
	}

	public AnalystFeedback(User user, String entityType, UUID entityId, String feedbackType, String body) {
		this.user = user;
		this.entityType = entityType;
		this.entityId = entityId;
		this.feedbackType = feedbackType;
		this.body = body;
		this.source = SOURCE;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return user.getId();
	}

	public String getEntityType() {
		return entityType;
	}

	public UUID getEntityId() {
		return entityId;
	}

	public String getFeedbackType() {
		return feedbackType;
	}

	public String getBody() {
		return body;
	}

	public String getSource() {
		return source;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setFeedbackType(String feedbackType) {
		this.feedbackType = feedbackType;
	}

	public void setBody(String body) {
		this.body = body;
	}

}
