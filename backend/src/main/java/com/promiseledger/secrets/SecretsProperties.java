package com.promiseledger.secrets;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.secrets")
public record SecretsProperties(boolean enabled, String region, String endpoint, String anthropicSecretId,
		String geminiSecretId, String xaiSecretId) {

	public boolean hasEndpoint() {
		return this.endpoint != null && !this.endpoint.isBlank();
	}

}
