package com.promiseledger.reconciliation;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.promiseledger.extraction.GeminiProperties;
import com.promiseledger.secrets.ProviderApiKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GeminiEmbeddingClient implements EmbeddingClient {

	private final GeminiProperties gemini;

	private final EmbeddingProperties embeddings;

	private final RestClient restClient;

	@Autowired
	public GeminiEmbeddingClient(GeminiProperties gemini, EmbeddingProperties embeddings, ProviderApiKeys apiKeys) {
		this(new GeminiProperties(apiKeys.gemini(gemini.apiKey()), gemini.model(), gemini.baseUrl(), gemini.timeout(),
				gemini.maxTokens()), embeddings, client(gemini.timeout()));
	}

	GeminiEmbeddingClient(GeminiProperties gemini, EmbeddingProperties embeddings, RestClient.Builder builder) {
		this.gemini = gemini;
		this.embeddings = embeddings;
		this.restClient = builder.baseUrl(gemini.baseUrl()).build();
	}

	private static RestClient.Builder client(Duration timeout) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(timeout);
		return RestClient.builder().requestFactory(requestFactory);
	}

	@Override
	public boolean isConfigured() {
		return this.embeddings.enabled() && this.gemini.hasApiKey();
	}

	@Override
	public String modelName() {
		return this.embeddings.model();
	}

	@Override
	public int dimensions() {
		return this.embeddings.dimensions();
	}

	@Override
	public float[] embed(String text) {
		if (!isConfigured()) {
			throw new EmbeddingException("Embeddings are not configured.");
		}
		EmbedResponse response;
		try {
			response = this.restClient.post()
				.uri("/v1beta/models/{model}:embedContent", this.embeddings.model())
				.header("x-goog-api-key", this.gemini.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(new EmbedRequest(new Content(List.of(new Part(text))), this.embeddings.dimensions()))
				.retrieve()
				.body(EmbedResponse.class);
		}
		catch (RestClientResponseException ex) {
			throw new EmbeddingException("Gemini embeddings API returned HTTP " + ex.getStatusCode().value() + ".", ex);
		}
		catch (ResourceAccessException ex) {
			throw new EmbeddingException("Could not reach the Gemini embeddings API.", ex);
		}
		catch (RestClientException ex) {
			throw new EmbeddingException("Gemini embeddings returned an unreadable response.", ex);
		}
		if (response == null || response.embedding() == null || response.embedding().values() == null
				|| response.embedding().values().size() != this.embeddings.dimensions()) {
			throw new EmbeddingException("Gemini embeddings returned a vector of the wrong size.");
		}
		float[] vector = new float[response.embedding().values().size()];
		for (int i = 0; i < vector.length; i++) {
			vector[i] = response.embedding().values().get(i).floatValue();
		}
		return vector;
	}

	record EmbedRequest(Content content, int outputDimensionality) {
	}

	record Content(List<Part> parts) {
	}

	record Part(String text) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EmbedResponse(EmbeddingValue embedding) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EmbeddingValue(List<Number> values) {
	}

}
