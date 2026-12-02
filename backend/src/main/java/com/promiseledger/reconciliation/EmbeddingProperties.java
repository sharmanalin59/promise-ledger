package com.promiseledger.reconciliation;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("embeddings")
public record EmbeddingProperties(boolean enabled, String provider, String model, int dimensions, int candidateLimit) {

	public int limit() {
		return this.candidateLimit < 1 ? 8 : this.candidateLimit;
	}

}
