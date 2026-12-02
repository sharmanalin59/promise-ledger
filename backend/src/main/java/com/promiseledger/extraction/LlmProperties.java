package com.promiseledger.extraction;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("llm")
public record LlmProperties(LlmProvider provider) {

	public LlmProperties {
		if (provider == null) {
			provider = LlmProvider.GEMINI;
		}
	}

}
