package com.promiseledger.transcript;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseAssessment;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseStatus;

public record TranscriptDetailResponse(UUID id, UUID companyId, String companyTicker, String companyName,
		int fiscalYear, int fiscalQuarter, String text, Instant createdAt, ExtractionStatus extractionStatus,
		String extractionError, List<PromiseItem> promises) {

	public record PromiseItem(UUID id, String statement, String category, PromiseImportance importance,
			String timeframe, PromiseStatus status, String assessment) {
	}

	static TranscriptDetailResponse from(Transcript transcript, List<Promise> promises) {
		List<PromiseItem> items = promises.stream().map(TranscriptDetailResponse::toItem).toList();
		return new TranscriptDetailResponse(transcript.getId(), transcript.getCompany().getId(),
				transcript.getCompany().getTicker(), transcript.getCompany().getName(), transcript.getFiscalYear(),
				transcript.getFiscalQuarter(), transcript.getText(), transcript.getCreatedAt(),
				transcript.getExtractionStatus(), transcript.getExtractionError(), items);
	}

	private static PromiseItem toItem(Promise promise) {
		return new PromiseItem(promise.getId(), promise.getStatement(), promise.getCategory(), promise.getImportance(),
				promise.getTimeframe(), promise.getStatus(), PromiseAssessment.labelFor(promise.getStatus()));
	}

}
