package com.promiseledger.reconciliation;

import java.util.List;

public record Retrieval(String mode, List<Candidate> candidates) {
}
