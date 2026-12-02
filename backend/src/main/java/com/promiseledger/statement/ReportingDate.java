package com.promiseledger.statement;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

public final class ReportingDate {

	public static final String DAY = "DAY";

	public static final String QUARTER = "QUARTER";

	private ReportingDate() {
	}

	public record Value(LocalDate date, String precision) {
	}

	public static Value of(StatementReference reference) {
		if (reference.getEffectiveDate() != null) {
			String precision = reference.getDatePrecision() == null ? QUARTER : reference.getDatePrecision();
			return new Value(reference.getEffectiveDate(), precision);
		}
		return quarter(reference.getFiscalYear(), reference.getFiscalQuarter());
	}

	public static Value quarter(int year, int quarter) {
		int month = quarter >= 1 && quarter <= 4 ? ((quarter - 1) * 3) + 1 : 1;
		return new Value(LocalDate.of(year, month, 1), QUARTER);
	}

	public static Instant instant(LocalDate date) {
		return date.atStartOfDay(ZoneOffset.UTC).toInstant();
	}

	public static boolean notAfter(LocalDate origin, LocalDate asOf) {
		return origin == null || !origin.isAfter(asOf);
	}

}
