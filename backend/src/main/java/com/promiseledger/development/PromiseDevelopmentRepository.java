package com.promiseledger.development;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PromiseDevelopmentRepository extends JpaRepository<PromiseDevelopment, UUID> {

	List<PromiseDevelopment> findByPromiseId(UUID promiseId);

	List<PromiseDevelopment> findByDevelopment_Id(UUID developmentId);

}
