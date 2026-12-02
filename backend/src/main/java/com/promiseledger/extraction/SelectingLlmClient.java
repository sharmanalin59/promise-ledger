package com.promiseledger.extraction;

import java.util.Locale;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * The extraction pipeline's only provider dependency. The active adapter is chosen
 * with {@code llm.provider} and is not consulted until extraction runs.
 */
@Component
@Primary
public class SelectingLlmClient implements LlmClient {

	private final LlmProperties properties;

	private final ClaudeClient claudeClient;

	private final GeminiClient geminiClient;

	private final OllamaClient ollamaClient;

	private final GrokClient grokClient;

	public SelectingLlmClient(LlmProperties properties, ClaudeClient claudeClient, GeminiClient geminiClient,
			OllamaClient ollamaClient, GrokClient grokClient) {
		this.properties = properties;
		this.claudeClient = claudeClient;
		this.geminiClient = geminiClient;
		this.ollamaClient = ollamaClient;
		this.grokClient = grokClient;
	}

	@Override
	public boolean isConfigured() {
		return active().isConfigured();
	}

	@Override
	public String unconfiguredReason() {
		if (this.properties.provider() == LlmProvider.CLAUDE) {
			return "the Claude API key is not configured.";
		}
		return active().unconfiguredReason();
	}

	@Override
	public String complete(String systemPrompt, String userMessage) {
		return active().complete(systemPrompt, userMessage);
	}

	@Override
	public String completeExtraction(String systemPrompt, String userMessage) {
		LlmClient client = active();
		if (client instanceof GeminiClient gemini) {
			return gemini.completeExtraction(systemPrompt, userMessage);
		}
		return client.complete(systemPrompt, userMessage);
	}

	public ClaudeCompletion lastClaudeCompletion() {
		LlmClient client = active();
		return (client instanceof ClaudeClient claude) ? claude.lastCompletion() : null;
	}

	@Override
	public String providerName() {
		return this.properties.provider().name().toLowerCase(Locale.ROOT);
	}

	@Override
	public String modelName() {
		String model = switch (this.properties.provider()) {
			case CLAUDE -> this.claudeClient.modelName();
			case GEMINI -> this.geminiClient.modelName();
			case OLLAMA -> this.ollamaClient.modelName();
			case GROK -> this.grokClient.modelName();
		};
		return (model == null || model.isBlank()) ? "unspecified" : model;
	}

	private LlmClient active() {
		return switch (this.properties.provider()) {
			case CLAUDE -> this.claudeClient;
			case GEMINI -> this.geminiClient;
			case OLLAMA -> this.ollamaClient;
			case GROK -> this.grokClient;
		};
	}

}
