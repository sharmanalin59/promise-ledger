package com.promiseledger.extraction;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.promiseledger.secrets.ProviderApiKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GeminiClient implements LlmClient {

	private final GeminiProperties properties;

	private final RestClient restClient;

	@Autowired
	public GeminiClient(GeminiProperties properties, ProviderApiKeys apiKeys) {
		this(new GeminiProperties(apiKeys.gemini(properties.apiKey()), properties.model(), properties.baseUrl(),
				properties.timeout(), properties.maxTokens()),
				RestClient.builder().requestFactory(LlmHttp.requestFactory(properties.timeout())));
	}

	GeminiClient(GeminiProperties properties, RestClient.Builder restClientBuilder) {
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
		return "the Gemini API key is not configured.";
	}

	@Override
	public String complete(String systemPrompt, String userMessage) {
		return generate(systemPrompt, userMessage, new GenerationConfig(this.properties.maxTokens(), null, null));
	}

	@Override
	public String completeExtraction(String systemPrompt, String userMessage) {
		return generate(systemPrompt, userMessage, generationConfig(this.properties.maxTokens()));
	}

	private String generate(String systemPrompt, String userMessage, GenerationConfig config) {
		if (!isConfigured()) {
			throw new ClaudeException("Gemini API key is not configured.");
		}
		GenerateRequest request = new GenerateRequest(new Content(List.of(new Part(systemPrompt))),
				List.of(new ContentWithRole("user", List.of(new Part(userMessage)))), config);
		GenerateResponse response;
		try {
			response = this.restClient.post()
				.uri("/v1beta/models/{model}:generateContent", this.properties.model())
				.header("x-goog-api-key", this.properties.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(GenerateResponse.class);
		}
		catch (RestClientResponseException ex) {
			throw LlmHttp.httpStatus("Gemini", ex);
		}
		catch (ResourceAccessException ex) {
			throw LlmHttp.unreachable("Gemini", this.properties.timeout(), ex, "Could not reach the Gemini API.");
		}
		catch (RestClientException ex) {
			throw new ClaudeException("Gemini API returned an unreadable response.", ex);
		}
		if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
			throw new ClaudeException("Gemini API returned no content.");
		}
		Candidate candidate = response.candidates().get(0);
		if ("MAX_TOKENS".equals(candidate.finishReason())) {
			throw new ClaudeException("Gemini's reply was cut off at the max-tokens limit.");
		}
		if (candidate.content() == null || candidate.content().parts() == null) {
			throw new ClaudeException("Gemini API returned no content.");
		}
		String text = candidate.content()
			.parts()
			.stream()
			.map(Part::text)
			.filter((part) -> part != null && !part.isBlank())
			.reduce("", String::concat);
		if (text.isBlank()) {
			throw new ClaudeException("Gemini API returned no content.");
		}
		return text;
	}

	record GenerateRequest(Content systemInstruction, List<ContentWithRole> contents, GenerationConfig generationConfig) {
	}

	record Content(List<Part> parts) {
	}

	record ContentWithRole(String role, List<Part> parts) {
	}

	record Part(String text) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	record GenerationConfig(int maxOutputTokens, String responseMimeType, Map<String, Object> responseSchema) {
	}

	private static GenerationConfig generationConfig(int maxOutputTokens) {
		return new GenerationConfig(maxOutputTokens, "application/json", responseSchema());
	}

	private static Map<String, Object> responseSchema() {
		List<String> categories = List.of(ExtractionOutput.CATEGORIES.split("\\|"));
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "OBJECT");
		schema.put("properties", Map.of("statements", statementArray(categories), "promises", promiseArray()));
		schema.put("required", List.of("statements", "promises"));
		return schema;
	}

	private static Map<String, Object> statementArray(List<String> categories) {
		Map<String, Object> quote = Map.of("type", "STRING");
		Map<String, Object> category = new LinkedHashMap<>();
		category.put("type", "STRING");
		category.put("enum", categories);
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("exactQuote", quote);
		properties.put("speaker", quote);
		properties.put("speakerRole", quote);
		properties.put("sourceLocation", quote);
		properties.put("categories", Map.of("type", "ARRAY", "items", category));
		properties.put("attribution", Map.of("type", "STRING", "enum", List.of("REPORTED", "INFERRED")));
		properties.put("interpretation", quote);
		properties.put("confidence", Map.of("type", "NUMBER"));
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("type", "OBJECT");
		item.put("properties", properties);
		item.put("required", List.of("exactQuote", "categories", "attribution"));
		return Map.of("type", "ARRAY", "items", item);
	}

	private static Map<String, Object> promiseArray() {
		Map<String, Object> quote = Map.of("type", "STRING");
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("statement", quote);
		properties.put("sourceQuote", quote);
		properties.put("category", quote);
		properties.put("importance", Map.of("type", "STRING", "enum", List.of("HIGH", "MEDIUM", "LOW")));
		properties.put("timeframe", quote);
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("type", "OBJECT");
		item.put("properties", properties);
		item.put("required", List.of("statement", "sourceQuote", "importance"));
		return Map.of("type", "ARRAY", "items", item);
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record GenerateResponse(List<Candidate> candidates) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Candidate(Content content, String finishReason) {
	}

}
