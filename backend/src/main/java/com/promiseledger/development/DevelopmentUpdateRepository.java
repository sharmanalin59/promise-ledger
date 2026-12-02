package com.promiseledger.development;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DevelopmentUpdateRepository extends JpaRepository<DevelopmentUpdate, UUID> {

	List<DevelopmentUpdate> findByDevelopmentIdOrderByReportedAtAsc(UUID developmentId);

	@Query("""
			SELECT DISTINCT developmentUpdate FROM DevelopmentUpdate developmentUpdate, PromiseDevelopment link
			WHERE developmentUpdate.development = link.development
			  AND link.promise.id = :promiseId
			""")
	List<DevelopmentUpdate> findByPromiseId(@Param("promiseId") UUID promiseId);

	@Query("""
			SELECT developmentUpdate FROM DevelopmentUpdate developmentUpdate
			WHERE developmentUpdate.development.company.id = :companyId
			  AND developmentUpdate.effectiveDate > :origin
			""")
	List<DevelopmentUpdate> findLaterThan(@Param("companyId") UUID companyId, @Param("origin") LocalDate origin);

}
