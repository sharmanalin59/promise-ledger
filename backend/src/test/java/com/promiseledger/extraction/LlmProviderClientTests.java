package com.promiseledger.extraction;

import java.net.ConnectException;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class LlmProviderClientTests {

	@Test
	void geminiMapsGenerateContentResponse() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		GeminiClient client = new GeminiClient(geminiProperties("gemini-key"), builder);
		server.expect(requestTo(
				"https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("x-goog-api-key", "gemini-key"))
			.andExpect(jsonPath("$.systemInstruction.parts[0].text").value("system"))
			.andExpect(jsonPath("$.contents[0].role").value("user"))
			.andExpect(jsonPath("$.contents[0].parts[0].text").value("transcript"))
			.andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(1000))
			.andExpect(jsonPath("$.generationConfig.responseMimeType").doesNotExist())
			.andExpect(jsonPath("$.generationConfig.responseSchema").doesNotExist())
			.andRespond(withSuccess("""
					{"candidates":[{"content":{"parts":[{"text":"{\\"outcome\\": \\"UNRELATED\\"}"}]},"finishReason":"STOP"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(client.complete("system", "transcript")).isEqualTo("{\"outcome\": \"UNRELATED\"}");
		server.verify();
	}

	@Test
	void geminiExtractionRequestsTheClosedCategorySchema() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		GeminiClient client = new GeminiClient(geminiProperties("gemini-key"), builder);
		server.expect(requestTo(
				"https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
			.andExpect(jsonPath("$.generationConfig.responseSchema.properties.statements.items.properties.categories.items.enum[0]")
				.value("PROMISE_NEW"))
			.andRespond(withSuccess("""
					{"candidates":[{"content":{"parts":[{"text":"{\\"promises\\": []}"}]},"finishReason":"STOP"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(client.completeExtraction("system", "transcript")).isEqualTo("{\"promises\": []}");
		server.verify();
	}

	@Test
	void geminiReportsHttpErrorsMalformedRepliesAndMissingKey() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		GeminiClient client = new GeminiClient(geminiProperties("gemini-key"), builder);
		server.expect(requestTo(
				"https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
			.andRespond(withRawStatus(401));
		server.expect(requestTo(
				"https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
			.andRespond(withRawStatus(503));
		server.expect(requestTo(
				"https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
			.andRespond(withSuccess("<html>bad</html>", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.complete("system", "user")).isExactlyInstanceOf(ClaudeException.class)
			.hasMessage("Gemini API returned HTTP 401.")
			.extracting((thrown) -> ((ClaudeException) thrown).category())
			.isEqualTo(ClaudeFailureCategory.CLIENT_ERROR);
		assertThatThrownBy(() -> client.complete("system", "user")).isExactlyInstanceOf(ClaudeException.class)
			.hasMessage("Gemini API returned HTTP 503.")
			.extracting((thrown) -> ((ClaudeException) thrown).category())
			.isEqualTo(ClaudeFailureCategory.TRANSIENT);
		assertThatThrownBy(() -> client.complete("system", "user")).isExactlyInstanceOf(ClaudeException.class)
			.hasMessage("Gemini API returned an unreadable response.");

		GeminiClient unconfigured = new GeminiClient(geminiProperties(" "), builder);
		assertThat(unconfigured.isConfigured()).isFalse();
		assertThat(unconfigured.unconfiguredReason()).isEqualTo("the Gemini API key is not configured.");
		assertThat(geminiProperties("gemini-key").toString()).doesNotContain("gemini-key").contains("apiKey=****");
	}

	@Test
	void ollamaMapsChatResponseAndExplainsWhenTheServerIsDown() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		OllamaClient client = new OllamaClient(ollamaProperties(), builder);
		server.expect(requestTo("http://localhost:11434/api/chat"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(jsonPath("$.model").value("llama-test"))
			.andExpect(jsonPath("$.stream").value(false))
			.andExpect(jsonPath("$.messages[0].role").value("system"))
			.andExpect(jsonPath("$.messages[1].content").value("transcript"))
			.andExpect(jsonPath("$.options.num_predict").value(1000))
			.andRespond(withSuccess("""
					{"message":{"role":"assistant","content":"{\\"promises\\": []}"},"done_reason":"stop"}
					""", MediaType.APPLICATION_JSON));

		server.expect(requestTo("http://localhost:11434/api/chat"))
			.andRespond(withException(new ConnectException("Connection refused")));

		assertThat(client.complete("system", "transcript")).isEqualTo("{\"promises\": []}");
		assertThatThrownBy(() -> client.complete("system", "user")).isExactlyInstanceOf(ClaudeException.class)
			.hasMessageContaining("Could not reach Ollama at http://localhost:11434")
			.hasMessageContaining("llama-test");
		server.verify();
	}

	@Test
	void grokMapsChatCompletionAndRejectsACutOffReply() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		GrokClient client = new GrokClient(grokProperties("xai-key"), builder);
		server.expect(requestTo("https://api.x.ai/v1/chat/completions"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "Bearer xai-key"))
			.andExpect(jsonPath("$.model").value("grok-test"))
			.andExpect(jsonPath("$.messages[0].role").value("system"))
			.andExpect(jsonPath("$.messages[1].content").value("transcript"))
			.andExpect(jsonPath("$.max_tokens").value(1000))
			.andRespond(withSuccess("""
					{"choices":[{"message":{"role":"assistant","content":"{\\"promises\\": []}"},"finish_reason":"stop"}]}
					""", MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://api.x.ai/v1/chat/completions"))
			.andRespond(withSuccess("""
					{"choices":[{"message":{"content":"partial"},"finish_reason":"length"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(client.complete("system", "transcript")).isEqualTo("{\"promises\": []}");
		assertThatThrownBy(() -> client.complete("system", "user")).isExactlyInstanceOf(ClaudeException.class)
			.hasMessage("Grok's reply was cut off at the max-tokens limit.");
		assertThat(grokProperties("xai-key").toString()).doesNotContain("xai-key").contains("apiKey=****");
		server.verify();
	}

	@Test
	void selectorUsesOnlyTheConfiguredProvider() {
		ClaudeClient claude = mock(ClaudeClient.class);
		GeminiClient gemini = mock(GeminiClient.class);
		OllamaClient ollama = mock(OllamaClient.class);
		GrokClient grok = mock(GrokClient.class);
		when(gemini.isConfigured()).thenReturn(true);
		when(gemini.complete("system", "user")).thenReturn("from-gemini");
		when(gemini.completeExtraction("system", "transcript")).thenReturn("extracted");
		SelectingLlmClient selector = new SelectingLlmClient(new LlmProperties(LlmProvider.GEMINI), claude, gemini,
				ollama, grok);

		assertThat(selector.isConfigured()).isTrue();
		assertThat(selector.complete("system", "user")).isEqualTo("from-gemini");
		assertThat(selector.completeExtraction("system", "transcript")).isEqualTo("extracted");
		verify(gemini).complete("system", "user");
		verify(gemini).completeExtraction("system", "transcript");
		verifyNoInteractions(claude, ollama, grok);
	}

	private static GeminiProperties geminiProperties(String apiKey) {
		return new GeminiProperties(apiKey, "gemini-test", "https://generativelanguage.googleapis.com",
				Duration.ofSeconds(30), 1000);
	}

	private static OllamaProperties ollamaProperties() {
		return new OllamaProperties("llama-test", "http://localhost:11434", Duration.ofSeconds(30), 1000);
	}

	private static GrokProperties grokProperties(String apiKey) {
		return new GrokProperties(apiKey, "grok-test", "https://api.x.ai", Duration.ofSeconds(30), 1000);
	}

}
