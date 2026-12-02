package com.promiseledger.reconciliation;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReconciliationRunScanRepository extends JpaRepository<ReconciliationRunScan, UUID> {

	List<ReconciliationRunScan> findByRunIdOrderByDirectionAscFiscalYearAscFiscalQuarterAsc(UUID runId);

}
