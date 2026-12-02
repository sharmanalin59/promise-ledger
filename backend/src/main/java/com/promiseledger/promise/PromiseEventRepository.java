package com.promiseledger.promise;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromiseEventRepository extends JpaRepository<PromiseEvent, UUID> {

	List<PromiseEvent> findByPromiseId(UUID promiseId);

	@Query("""
			SELECT event FROM PromiseEvent event
			WHERE event.promise.transcript.company.id = :companyId
			""")
	List<PromiseEvent> findByCompanyId(@Param("companyId") UUID companyId);

}
