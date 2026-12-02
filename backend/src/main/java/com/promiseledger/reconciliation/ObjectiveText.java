package com.promiseledger.reconciliation;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ObjectiveText {

	private static final Set<String> STOP_WORDS = Set.of("the", "and", "for", "with", "our", "will", "that", "this",
			"from", "have", "into", "over", "than", "then", "they", "their", "about", "after", "before", "your");

	private ObjectiveText() {
	}

	public static String normalize(String text) {
		if (text == null) {
			return "";
		}
		return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9%]+", " ").replaceAll("\\s+", " ").strip();
	}

	public static List<String> terms(String normalized) {
		if (normalized == null || normalized.isBlank()) {
			return List.of();
		}
		return java.util.Arrays.stream(normalized.split(" "))
			.filter((term) -> term.length() >= 4 || term.chars().anyMatch(Character::isDigit))
			.filter((term) -> !STOP_WORDS.contains(term))
			.distinct()
			.limit(8)
			.toList();
	}

}
