package com.promiseledger.extraction;

import java.util.List;

import com.promiseledger.promise.Promise;
import com.promiseledger.statement.StatementReference;

public record ExtractionResult(List<Promise> promises, List<StatementReference> statements,
		ExtractionResponse.ExtractionUsage usage) {

	public ExtractionResult(List<Promise> promises, List<StatementReference> statements) {
		this(promises, statements, null);
	}

}
