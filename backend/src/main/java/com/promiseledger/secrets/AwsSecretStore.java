package com.promiseledger.secrets;

import java.net.URI;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClientBuilder;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueRequest;
import software.amazon.awssdk.services.secretsmanager.model.ResourceNotFoundException;
import software.amazon.awssdk.services.secretsmanager.model.SecretsManagerException;

@Component
public class AwsSecretStore implements SecretStore {

	private final SecretsProperties properties;

	private final SecretsManagerClient injectedClient;

	private volatile SecretsManagerClient client;

	@Autowired
	public AwsSecretStore(SecretsProperties properties) {
		this(properties, null);
	}

	AwsSecretStore(SecretsProperties properties, SecretsManagerClient injectedClient) {
		this.properties = properties;
		this.injectedClient = injectedClient;
	}

	@Override
	public boolean enabled() {
		return this.properties.enabled();
	}

	@Override
	public Optional<String> get(String secretId) {
		if (!enabled()) {
			return Optional.empty();
		}
		try {
			String value = client().getSecretValue(GetSecretValueRequest.builder().secretId(secretId).build())
				.secretString();
			return (value == null || value.isBlank()) ? Optional.empty() : Optional.of(value);
		}
		catch (ResourceNotFoundException ex) {
			return Optional.empty();
		}
		catch (SecretsManagerException | SdkClientException ex) {
			throw new IllegalStateException(
					"Could not read Secrets Manager secret '" + secretId + "'. Check the endpoint and credentials.",
					ex);
		}
	}

	private SecretsManagerClient client() {
		if (this.injectedClient != null) {
			return this.injectedClient;
		}
		SecretsManagerClient existing = this.client;
		if (existing == null) {
			synchronized (this) {
				if (this.client == null) {
					this.client = buildClient();
				}
				existing = this.client;
			}
		}
		return existing;
	}

	private SecretsManagerClient buildClient() {
		SecretsManagerClientBuilder builder = SecretsManagerClient.builder()
			.region(Region.of(this.properties.region()))
			.credentialsProvider(DefaultCredentialsProvider.create());
		if (this.properties.hasEndpoint()) {
			builder.endpointOverride(URI.create(this.properties.endpoint()));
		}
		return builder.build();
	}

}
