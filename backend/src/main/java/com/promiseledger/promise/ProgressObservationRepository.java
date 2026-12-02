package com.promiseledger.promise;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProgressObservationRepository extends JpaRepository<ProgressObservation, UUID> {

	List<ProgressObservation> findByPromiseId(UUID promiseId);

	@Query("""
			SELECT observation FROM ProgressObservation observation
			JOIN observation.statements statement
			WHERE statement.id = :statementId
			""")
	List<ProgressObservation> findByStatementId(@Param("statementId") UUID statementId);

	@Query("""
			SELECT observation.id FROM ProgressObservation observation
			JOIN observation.statements statement
			WHERE observation.promise IS NULL
			  AND EXISTS (
			      SELECT reconciliation.id FROM PromiseReconciliation reconciliation
			      WHERE reconciliation.statementReference = statement
			        AND reconciliation.runId = :runId
			        AND reconciliation.outcome IN ('UNRELATED', 'REVIEW_REQUIRED'))
			""")
	List<UUID> findUnlinkedIdsForRun(@Param("runId") UUID runId);

	@Query("""
			SELECT observation FROM ProgressObservation observation
			WHERE observation.promise IS NOT NULL
			  AND observation.promise.transcript.company.id = :companyId
			""")
	List<ProgressObservation> findByCompanyId(@Param("companyId") UUID companyId);

}
