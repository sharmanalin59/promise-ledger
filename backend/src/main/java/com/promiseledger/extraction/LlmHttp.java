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
		int status = ex.getStatusCode().value();
		return new ClaudeException(provider + " API returned HTTP " + status + ".", ex, categoryForStatus(status), 1,
				null, null, null, null);
	}

	static RuntimeException unreachable(String provider, Duration timeout, ResourceAccessException ex,
			String connectionMessage) {
		if (isTimeout(ex)) {
			return new ClaudeTimeoutException(
					provider + " API did not respond within " + timeout.toSeconds() + " seconds.", ex);
		}
		return new ClaudeException(connectionMessage, ex, ClaudeFailureCategory.TRANSIENT, 1, null, null, null, null);
	}

	private static ClaudeFailureCategory categoryForStatus(int status) {
		if (status == 429) {
			return ClaudeFailureCategory.RATE_LIMITED;
		}
		if (status == 408 || status == 500 || status == 502 || status == 503 || status == 504 || status == 529) {
			return ClaudeFailureCategory.TRANSIENT;
		}
		return ClaudeFailureCategory.CLIENT_ERROR;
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
