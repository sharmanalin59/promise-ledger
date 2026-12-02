package com.promiseledger.secrets;

import java.time.Duration;
import java.util.Optional;

import com.promiseledger.extraction.ClaudeClient;
import com.promiseledger.extraction.ClaudeProperties;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueRequest;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueResponse;
import software.amazon.awssdk.services.secretsmanager.model.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecretsTests {

	private final SecretsProperties properties = new SecretsProperties(true, "us-east-1", "http://localhost:4566",
			"promise-ledger/anthropic-api-key", "promise-ledger/gemini-api-key", "promise-ledger/xai-api-key");

	@Test
	void readsASecretAndInitialisesClaudeWithoutAPropertyKey() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class))).thenReturn(
				GetSecretValueResponse.builder().secretString("from-localstack").build());
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(this.properties, aws), this.properties);

		ClaudeClient client = new ClaudeClient(
				ClaudeProperties.forTests("", "claude-test", "https://api.anthropic.com", Duration.ofSeconds(5), 100),
				keys);

		assertThat(client.isConfigured()).isTrue();
		verify(aws).getSecretValue(GetSecretValueRequest.builder()
			.secretId("promise-ledger/anthropic-api-key")
			.build());
	}

	@Test
	void secretIsUsedBeforeTheEnvironmentVariable() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class)))
			.thenReturn(GetSecretValueResponse.builder().secretString("from-secret").build());
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(this.properties, aws), this.properties);

		assertThat(keys.gemini("from-env")).isEqualTo("from-secret");
		verify(aws).getSecretValue(any(GetSecretValueRequest.class));
	}

	@Test
	void missingSecretFallsBackToTheEnvironmentVariable() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class))).thenThrow(ResourceNotFoundException.builder()
			.message("not found")
			.build());
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(this.properties, aws), this.properties);

		assertThat(keys.gemini("from-env")).isEqualTo("from-env");
	}

	@Test
	void missingSecretWithoutAnEnvironmentVariableNamesTheSecret() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class))).thenThrow(ResourceNotFoundException.builder()
			.message("not found")
			.build());
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(this.properties, aws), this.properties);

		assertThatThrownBy(() -> keys.grok("")).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("promise-ledger/xai-api-key");
	}

	@Test
	void connectionFailureDoesNotUseTheEnvironmentVariable() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class)))
			.thenThrow(SdkClientException.create("Unable to connect to http://localhost:4566"));
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(this.properties, aws), this.properties);

		assertThatThrownBy(() -> keys.gemini("from-env")).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("promise-ledger/gemini-api-key")
			.hasMessageNotContaining("from-env");
	}

	@Test
	void disabledStoreLeavesABlankKeyAlone() {
		SecretsProperties disabled = new SecretsProperties(false, "us-east-1", "", "promise-ledger/anthropic-api-key",
				"promise-ledger/gemini-api-key", "promise-ledger/xai-api-key");
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		ProviderApiKeys keys = new ProviderApiKeys(new AwsSecretStore(disabled, aws), disabled);

		assertThat(keys.claude("")).isEmpty();
		verify(aws, never()).getSecretValue(any(GetSecretValueRequest.class));
	}

	@Test
	void blankSecretStringIsTreatedAsMissing() {
		SecretsManagerClient aws = mock(SecretsManagerClient.class);
		when(aws.getSecretValue(any(GetSecretValueRequest.class)))
			.thenReturn(GetSecretValueResponse.builder().secretString("  ").build());
		AwsSecretStore store = new AwsSecretStore(this.properties, aws);

		assertThat(store.get("promise-ledger/anthropic-api-key")).isEqualTo(Optional.empty());
	}

}
