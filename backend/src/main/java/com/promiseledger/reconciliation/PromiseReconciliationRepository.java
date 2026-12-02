package com.promiseledger.reconciliation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PromiseReconciliationRepository extends JpaRepository<PromiseReconciliation, UUID> {

	Optional<PromiseReconciliation> findByStatementReferenceId(UUID statementReferenceId);

	java.util.List<PromiseReconciliation> findByRunId(UUID runId);

	@Query("""
			select r.promise.id from PromiseReconciliation r
			where r.runId = :runId and r.outcome = 'NEW_PROMISE' and r.promise is not null
			""")
	List<UUID> findNewPromiseIdsByRunId(UUID runId);

	@Query("""
			select r.outcome as outcome, r.candidateCount as candidateCount,
			r.statementReference.fiscalYear as fiscalYear, r.statementReference.fiscalQuarter as fiscalQuarter
			from PromiseReconciliation r where r.runId = :runId
			""")
	List<ReconciliationCount> summarizeByRunId(UUID runId);

}
