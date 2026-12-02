package com.promiseledger.reconciliation;

import java.util.UUID;

public record Candidate(UUID promiseId, String statement, String category, String project, String segment,
		String metric, String timeframe, int similarityRank) {
}
