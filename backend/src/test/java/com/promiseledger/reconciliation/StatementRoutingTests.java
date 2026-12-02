package com.promiseledger.reconciliation;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatementRoutingTests {

	@Test
	void progressAttachedToADevelopmentIsNotCopiedAsPromiseProgress() {
		Set<String> categories = Set.of("DEVELOPMENT", "PROMISE_PROGRESS");

		assertThat(StatementRouting.promiseSide(categories)).isFalse();
		assertThat(StatementRouting.developmentSide(categories)).isTrue();
	}

	@Test
	void aCommitmentAndADevelopmentStayTwoFacts() {
		Set<String> categories = Set.of("PROMISE_NEW", "DEVELOPMENT");

		assertThat(StatementRouting.promiseSide(categories)).isTrue();
		assertThat(StatementRouting.developmentSide(categories)).isTrue();
	}

	@Test
	void progressWithoutADevelopmentStaysOnThePromiseSide() {
		assertThat(StatementRouting.promiseSide(Set.of("PROMISE_PROGRESS"))).isTrue();
		assertThat(StatementRouting.developmentSide(Set.of("PROMISE_PROGRESS"))).isFalse();
	}

}
