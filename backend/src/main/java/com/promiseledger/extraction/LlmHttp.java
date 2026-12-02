package com.promiseledger.extraction;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

final class LlmHttp {

	static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

	private LlmHttp() {
	}

	static JdkClientHttpRequestFactory requestFactory(Duration timeout) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(timeout);
		return requestFactory;
	}

	static ClaudeException httpStatus(String provider, RestClientResponseException ex) {
		return new ClaudeException(provider + " API returned HTTP " + ex.getStatusCode().value() + ".", ex);
	}

	static RuntimeException unreachable(String provider, Duration timeout, ResourceAccessException ex,
			String connectionMessage) {
		if (isTimeout(ex)) {
			return new ClaudeTimeoutException(
					provider + " API did not respond within " + timeout.toSeconds() + " seconds.", ex);
		}
		return new ClaudeException(connectionMessage, ex);
	}

	private static boolean isTimeout(Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
				return true;
			}
		}
		return false;
	}

}
