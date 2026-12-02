package com.promiseledger.reconciliation;

import java.util.List;
import java.util.Set;

import com.promiseledger.statement.StatementReference;

final class StatementRouting {

	private static final Set<String> PROMISE_CATEGORIES = Set.of("PROMISE_NEW", "PROMISE_REAFFIRMED", "PROMISE_REVISED",
			"PROMISE_PROGRESS");

	private StatementRouting() {
	}

	static List<StatementReference> promiseStatements(List<StatementReference> statements) {
		if (statements == null || statements.isEmpty()) {
			return List.of();
		}
		return statements.stream().filter((statement) -> statement != null && promiseSide(statement.getCategories())).toList();
	}

	static boolean promiseSide(Set<String> categories) {
		if (categories == null || categories.stream().noneMatch(PROMISE_CATEGORIES::contains)) {
			return false;
		}
		boolean development = categories.contains("DEVELOPMENT") || categories.contains("DEVELOPMENT_UPDATE");
		boolean commitment = categories.contains("PROMISE_NEW") || categories.contains("PROMISE_REAFFIRMED")
				|| categories.contains("PROMISE_REVISED");
		return !development || commitment;
	}

	static boolean developmentSide(Set<String> categories) {
		return categories != null && (categories.contains("DEVELOPMENT") || categories.contains("DEVELOPMENT_UPDATE"));
	}

}
