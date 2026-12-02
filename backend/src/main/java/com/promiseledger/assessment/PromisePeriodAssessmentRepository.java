package com.promiseledger.assessment;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PromisePeriodAssessmentRepository extends JpaRepository<PromisePeriodAssessment, UUID> {

	List<PromisePeriodAssessment> findByPromiseIdOrderByVersionAsc(UUID promiseId);

}
