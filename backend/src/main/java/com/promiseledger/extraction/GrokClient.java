package com.promiseledger.extraction;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.promiseledger.secrets.ProviderApiKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GrokClient implements LlmClient {

	private final GrokProperties properties;

	private final RestClient restClient;

	@Autowired
	public GrokClient(GrokProperties properties, ProviderApiKeys apiKeys) {
		this(new GrokProperties(apiKeys.grok(properties.apiKey()), properties.model(), properties.baseUrl(),
				properties.timeout(), properties.maxTokens()),
				RestClient.builder().requestFactory(LlmHttp.requestFactory(properties.timeout())));
	}

	GrokClient(GrokProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		this.restClient = restClientBuilder.baseUrl(properties.baseUrl()).build();
	}

	@Override
	public boolean isConfigured() {
		return this.properties.hasApiKey();
	}

	public String modelName() {
		return this.properties.model();
	}

	@Override
	public String unconfiguredReason() {
		return "the xAI Grok API key is not configured.";
	}

	@Override
	public String complete(String systemPrompt, String userMessage) {
		if (!isConfigured()) {
			throw new ClaudeException("xAI Grok API key is not configured.");
		}
		ChatRequest request = new ChatRequest(this.properties.model(),
				List.of(new Message("system", systemPrompt), new Message("user", userMessage)),
				this.properties.maxTokens());
		ChatResponse response;
		try {
			response = this.restClient.post()
				.uri("/v1/chat/completions")
				.header("Authorization", "Bearer " + this.properties.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(ChatResponse.class);
		}
		catch (RestClientResponseException ex) {
			throw LlmHttp.httpStatus("Grok", ex);
		}
		catch (ResourceAccessException ex) {
			throw LlmHttp.unreachable("Grok", this.properties.timeout(), ex, "Could not reach the xAI Grok API.");
		}
		catch (RestClientException ex) {
			throw new ClaudeException("Grok API returned an unreadable response.", ex);
		}
		if (response == null || response.choices() == null || response.choices().isEmpty()
				|| response.choices().get(0).message() == null) {
			throw new ClaudeException("Grok API returned no content.");
		}
		Choice choice = response.choices().get(0);
		if ("length".equals(choice.finishReason())) {
			throw new ClaudeException("Grok's reply was cut off at the max-tokens limit.");
		}
		if (choice.message().content() == null || choice.message().content().isBlank()) {
			throw new ClaudeException("Grok API returned no content.");
		}
		return choice.message().content();
	}

	record ChatRequest(String model, List<Message> messages, @JsonProperty("max_tokens") int maxTokens) {
	}

	record Message(String role, String content) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ChatResponse(List<Choice> choices) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {
	}

}
