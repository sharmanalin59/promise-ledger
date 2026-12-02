package com.promiseledger.development;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.promiseledger.reconciliation.ReconciliationCount;

public interface DevelopmentReconciliationRepository extends JpaRepository<DevelopmentReconciliation, UUID> {

	Optional<DevelopmentReconciliation> findByStatementReferenceId(UUID statementReferenceId);

	java.util.List<DevelopmentReconciliation> findByRunId(UUID runId);

	@Query("""
			select r.outcome as outcome, r.candidateCount as candidateCount,
			r.statementReference.fiscalYear as fiscalYear, r.statementReference.fiscalQuarter as fiscalQuarter
			from DevelopmentReconciliation r where r.runId = :runId
			""")
	List<ReconciliationCount> summarizeByRunId(UUID runId);

}
