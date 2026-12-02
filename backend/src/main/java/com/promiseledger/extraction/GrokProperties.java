package com.promiseledger.extraction;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("grok")
public record GrokProperties(String apiKey, String model, String baseUrl, Duration timeout, int maxTokens) {

	public boolean hasApiKey() {
		return this.apiKey != null && !this.apiKey.isBlank();
	}

	@Override
	public String toString() {
		return "GrokProperties[apiKey=" + (hasApiKey() ? "****" : "<not set>") + ", model=" + this.model
				+ ", baseUrl=" + this.baseUrl + ", timeout=" + this.timeout + ", maxTokens=" + this.maxTokens + "]";
	}

}
