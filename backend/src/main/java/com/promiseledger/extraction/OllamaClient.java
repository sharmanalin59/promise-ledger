package com.promiseledger.extraction;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class OllamaClient implements LlmClient {

	private final OllamaProperties properties;

	private final RestClient restClient;

	@Autowired
	public OllamaClient(OllamaProperties properties) {
		this(properties, RestClient.builder().requestFactory(LlmHttp.requestFactory(properties.timeout())));
	}

	OllamaClient(OllamaProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		this.restClient = restClientBuilder.baseUrl(properties.baseUrl()).build();
	}

	@Override
	public boolean isConfigured() {
		return this.properties.hasModel();
	}

	public String modelName() {
		return this.properties.model();
	}

	@Override
	public String unconfiguredReason() {
		return "an Ollama model name and base URL are not configured.";
	}

	@Override
	public String complete(String systemPrompt, String userMessage) {
		if (!isConfigured()) {
			throw new ClaudeException("Ollama model name is not configured.");
		}
		ChatRequest request = new ChatRequest(this.properties.model(), false,
				List.of(new Message("system", systemPrompt), new Message("user", userMessage)),
				new Options(this.properties.maxTokens()));
		ChatResponse response;
		try {
			response = this.restClient.post()
				.uri("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(ChatResponse.class);
		}
		catch (RestClientResponseException ex) {
			throw LlmHttp.httpStatus("Ollama", ex);
		}
		catch (ResourceAccessException ex) {
			throw LlmHttp.unreachable("Ollama", this.properties.timeout(), ex, unreachableMessage());
		}
		catch (RestClientException ex) {
			throw new ClaudeException("Ollama returned an unreadable response.", ex);
		}
		if (response == null || response.message() == null || response.message().content() == null
				|| response.message().content().isBlank()) {
			throw new ClaudeException("Ollama returned no content.");
		}
		if ("length".equals(response.doneReason())) {
			throw new ClaudeException("Ollama's reply was cut off at the max-tokens limit.");
		}
		return response.message().content();
	}

	private String unreachableMessage() {
		return "Could not reach Ollama at " + this.properties.baseUrl()
				+ ". Install Ollama, start it, and pull the model " + this.properties.model() + ".";
	}

	record ChatRequest(String model, boolean stream, List<Message> messages, Options options) {
	}

	record Message(String role, String content) {
	}

	record Options(@JsonProperty("num_predict") int numPredict) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record ChatResponse(Message message, @JsonProperty("done_reason") String doneReason) {
	}

}
