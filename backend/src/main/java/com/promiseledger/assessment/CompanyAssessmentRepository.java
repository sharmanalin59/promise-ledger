package com.promiseledger.assessment;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyAssessmentRepository extends JpaRepository<CompanyAssessment, UUID> {

	List<CompanyAssessment> findByCompany_IdAndAssessmentType(UUID companyId, String assessmentType);

}
