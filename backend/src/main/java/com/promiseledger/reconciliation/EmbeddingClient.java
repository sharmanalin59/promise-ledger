package com.promiseledger.reconciliation;

public interface EmbeddingClient {

	boolean isConfigured();

	String modelName();

	int dimensions();

	float[] embed(String text);

}
