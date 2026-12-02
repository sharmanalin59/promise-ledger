package com.promiseledger.extraction;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TranscriptQuoteMatchTest {

	private static final String BANNER = "\nCoforge Limited\nOctober 23, 2026\n";

	@Test
	void matchesTheCoforgeSentenceThatARunningHeaderSplits() {
		String transcript = """
				At the end of H1, we are at FCF to PAT""" + BANNER + """
				Page 10 of 23
				conversion of 92%. We remain confident of delivering FCF to PAT guidance of 100% for FY2027.
				""" + BANNER + """
				Page 11 of 23
				The order book grew.
				""" + BANNER + """
				Page 12 of 23
				Margins held.
				""";

		assertThat(PromiseExtractionService.quoteFound(transcript,
				"At the end of H1, we are at FCF to PAT conversion of 92%.")).isTrue();
		assertThat(PromiseExtractionService.quoteFound(transcript,
				"At the end of H1, we are at FCF to PAT Coforge Limited October 23, 2026 Page 10 of 23 conversion of 92%."))
			.isTrue();
		assertThat(PromiseExtractionService.quoteFound(transcript, "At the end of H1, we are at conversion of 92%."))
			.isFalse();
	}

	@Test
	void leavesATranscriptAloneWhenTheBannerIsNotRepeated() {
		String transcript = """
				We expect revenue growth of 15% in FY27.
				Coforge Limited
				October 23, 2026
				Page 2 of 23
				driven by our automotive clients.
				""";

		assertThat(PromiseExtractionService.quoteFound(transcript,
				"We expect revenue growth of 15% in FY27. driven by our automotive clients.")).isFalse();
	}

}
