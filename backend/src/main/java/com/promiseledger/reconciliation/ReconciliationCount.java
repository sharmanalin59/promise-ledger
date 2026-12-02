package com.promiseledger.reconciliation;

/**
 * Counts for a finished run. The query reads the period columns so the caller
 * does not touch a lazy statement after the repository session has closed.
 */
public interface ReconciliationCount {

	String getOutcome();

	int getCandidateCount();

	int getFiscalYear();

	int getFiscalQuarter();

}
