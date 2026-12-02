package com.promiseledger.extraction;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseStatus;
import com.promiseledger.statement.StatementReference;

public record ExtractionResponse(UUID transcriptId, int promiseCount, List<ExtractedPromiseResponse> promises,
		int statementCount, List<ExtractedStatementResponse> statements, ExtractionUsage usage) {

	static ExtractionResponse from(UUID transcriptId, List<Promise> promises, List<StatementReference> statements,
			ExtractionUsage usage) {
		return new ExtractionResponse(transcriptId, promises.size(),
				promises.stream().map(ExtractedPromiseResponse::from).toList(), statements.size(),
				statements.stream().map(ExtractedStatementResponse::from).toList(), usage);
	}

	public record ExtractedPromiseResponse(UUID id, String statement, String sourceQuote, String category,
			PromiseImportance importance, String timeframe, PromiseStatus status) {

		static ExtractedPromiseResponse from(Promise promise) {
			return new ExtractedPromiseResponse(promise.getId(), promise.getStatement(), promise.getSourceQuote(),
					promise.getCategory(), promise.getImportance(), promise.getTimeframe(), promise.getStatus());
		}

	}

	public record ExtractedStatementResponse(UUID id, String exactQuote, String speaker, String speakerRole,
			String sourceLocation, List<String> categories, String attribution, String interpretation,
			BigDecimal confidence, int fiscalYear, int fiscalQuarter, UUID extractionRunId) {

		static ExtractedStatementResponse from(StatementReference reference) {
			return new ExtractedStatementResponse(reference.getId(), reference.getExactText(), reference.getSpeaker(),
					reference.getSpeakerRole(), reference.getSourceLocation(),
					reference.getCategories().stream().sorted().toList(), reference.getAttribution(),
					reference.getInterpretation(), reference.getConfidence(), reference.getFiscalYear(),
					reference.getFiscalQuarter(), reference.getExtractionRunId());
		}

	}

	public record ExtractionUsage(String provider, String model, int attempts, Integer inputTokens,
			Integer outputTokens, BigDecimal estimatedCostUsd, long latencyMillis) {
	}

}
