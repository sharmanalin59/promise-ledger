package com.promiseledger.development;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PromiseDevelopmentSupportRepository extends JpaRepository<PromiseDevelopmentSupport, UUID> {

	boolean existsByPromiseDevelopment_IdAndDevelopmentUpdate_Id(UUID promiseDevelopmentId, UUID developmentUpdateId);

	boolean existsByPromiseDevelopment_Promise_IdAndDevelopmentUpdate_Id(UUID promiseId, UUID developmentUpdateId);

}
