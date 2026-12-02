package com.promiseledger.development;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyDevelopmentRepository extends JpaRepository<CompanyDevelopment, UUID> {

	List<CompanyDevelopment> findByCompany_Id(UUID companyId);

}
