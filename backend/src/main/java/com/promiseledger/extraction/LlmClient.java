package com.promiseledger.extraction;

/**
 * One completion call against the configured language-model provider.
 * Implementations return the model's raw text. Parsing and validation stay in
 * {@link PromiseExtractionService}.
 */
public interface LlmClient {

	boolean isConfigured();

	/**
	 * Sentence fragment used after "Promise extraction is unavailable: ".
	 */
	String unconfiguredReason();

	String complete(String systemPrompt, String userMessage);

	/**
	 * Extraction-only call. Gemini attaches the promise/statement schema.
	 * Reconciliation and assessment keep {@link #complete} so they can return their own JSON.
	 */
	default String completeExtraction(String systemPrompt, String userMessage) {
		return complete(systemPrompt, userMessage);
	}

	default String providerName() {
		return "unspecified";
	}

	default String modelName() {
		return "unspecified";
	}

}
