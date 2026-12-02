package com.promiseledger.extraction;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ollama")
public record OllamaProperties(String model, String baseUrl, Duration timeout, int maxTokens) {

	public boolean hasModel() {
		return this.model != null && !this.model.isBlank() && this.baseUrl != null && !this.baseUrl.isBlank();
	}

	@Override
	public String toString() {
		return "OllamaProperties[model=" + this.model + ", baseUrl=" + this.baseUrl + ", timeout=" + this.timeout
				+ ", maxTokens=" + this.maxTokens + "]";
	}

}
