package com.promiseledger.reconciliation;

import java.util.UUID;

public interface CandidateRetriever {

	Retrieval retrieve(UUID companyId, String objective);

}
