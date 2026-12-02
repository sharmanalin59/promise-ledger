package com.promiseledger.feedback;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalystFeedbackRepository extends JpaRepository<AnalystFeedback, UUID> {

	List<AnalystFeedback> findByUser_IdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(UUID userId, String entityType,
			UUID entityId);

}
