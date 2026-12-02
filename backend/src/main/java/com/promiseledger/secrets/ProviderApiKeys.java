package com.promiseledger.secrets;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ProviderApiKeys {

	private static final Logger log = LoggerFactory.getLogger(ProviderApiKeys.class);

	private final SecretStore secretStore;

	private final SecretsProperties properties;

	public ProviderApiKeys(SecretStore secretStore, SecretsProperties properties) {
		this.secretStore = secretStore;
		this.properties = properties;
	}

	public String claude(String configured) {
		return resolve(configured, this.properties.anthropicSecretId(), "Claude");
	}

	public String gemini(String configured) {
		return resolve(configured, this.properties.geminiSecretId(), "Gemini");
	}

	public String grok(String configured) {
		return resolve(configured, this.properties.xaiSecretId(), "Grok");
	}

	String resolve(String configured, String secretId, String provider) {
		if (!this.secretStore.enabled()) {
			return configured;
		}
		Optional<String> secret;
		try {
			secret = this.secretStore.get(secretId);
		}
		catch (RuntimeException ex) {
			Throwable cause = ex.getCause() == null ? ex : ex.getCause();
			log.error(
					"Secrets Manager request failed for secret '{}' ({}). The environment variable was not used. cause={}",
					secretId, provider, cause.toString());
			throw ex;
		}
		if (secret.isPresent()) {
			return secret.get();
		}
		if (configured != null && !configured.isBlank()) {
			log.warn("Secrets Manager secret '{}' was not found. Using the {} API key from the environment.", secretId,
					provider);
			return configured;
		}
		throw new IllegalStateException(provider + " API key was not found in Secrets Manager secret '" + secretId
				+ "', and no environment variable is set.");
	}

}
