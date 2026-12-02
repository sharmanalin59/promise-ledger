package com.promiseledger.assessment;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyAssessmentInputRepository extends JpaRepository<CompanyAssessmentInput, UUID> {

	List<CompanyAssessmentInput> findByAssessment_Id(UUID assessmentId);

}
