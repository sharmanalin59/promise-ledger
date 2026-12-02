package com.promiseledger.extraction;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
record ExtractionOutput(
		@NotNull(message = "is required") @Size(max = ExtractionOutput.MAX_PROMISES,
				message = "must contain at most " + ExtractionOutput.MAX_PROMISES + " items")
		List<@NotNull(message = "must not be null") @Valid ExtractedPromise> promises,
		@NotNull(message = "is required") @Size(max = ExtractionOutput.MAX_STATEMENTS,
				message = "must contain at most " + ExtractionOutput.MAX_STATEMENTS + " items")
		List<@NotNull(message = "must not be null") @Valid ExtractedStatement> statements) {

	static final int MAX_PROMISES = 100;

	static final int MAX_STATEMENTS = 200;

	static final String CATEGORIES = "PROMISE_NEW|PROMISE_REAFFIRMED|PROMISE_REVISED|PROMISE_PROGRESS|DEVELOPMENT|DEVELOPMENT_UPDATE|FINANCIAL_FACT|OUTLOOK|RISK|OPPORTUNITY|OBSERVATION";

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ExtractedPromise(
			@NotBlank(message = "is required") @Size(max = 2000,
					message = "must be at most 2000 characters") String statement,
			@NotBlank(message = "is required") @Size(max = 2000,
					message = "must be at most 2000 characters") String sourceQuote,
			@Size(max = 100, message = "must be at most 100 characters") String category,
			@NotNull(message = "is required") @Pattern(regexp = "HIGH|MEDIUM|LOW",
					message = "must be HIGH, MEDIUM, or LOW") String importance,
			@Size(max = 255, message = "must be at most 255 characters") String timeframe) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ExtractedStatement(
			@NotBlank(message = "is required") @Size(max = 2000,
					message = "must be at most 2000 characters") String exactQuote,
			@Size(max = 255, message = "must be at most 255 characters") String speaker,
			@Size(max = 255, message = "must be at most 255 characters") String speakerRole,
			@Size(max = 255, message = "must be at most 255 characters") String sourceLocation,
			@NotEmpty(message = "is required") @Size(max = 11,
					message = "must contain at most 11 items") List<@NotBlank(message = "is required") @Pattern(
							regexp = CATEGORIES, message = "must be a supported statement category") String> categories,
			@NotNull(message = "is required") @Pattern(regexp = "REPORTED|INFERRED",
					message = "must be REPORTED or INFERRED") String attribution,
			@Size(max = 2000, message = "must be at most 2000 characters") String interpretation,
			@DecimalMin(value = "0.0000", message = "must be from 0 to 1") @DecimalMax(value = "1.0000",
					message = "must be from 0 to 1") BigDecimal confidence) {
	}

}
