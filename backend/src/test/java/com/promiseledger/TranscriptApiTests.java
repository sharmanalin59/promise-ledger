package com.promiseledger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.promiseledger.promise.Promise;
import com.promiseledger.promise.PromiseImportance;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.transcript.SubmitTranscriptRequest;
import com.promiseledger.transcript.Transcript;
import com.promiseledger.transcript.TranscriptRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TranscriptApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TranscriptRepository transcriptRepository;

	@Autowired
	private PromiseRepository promiseRepository;

	@Test
	void storesTranscriptAndReturnsItsDetails() throws Exception {
		String response = submit(request("kpittech", 2026, 1, "We expect revenue growth of 15% next year."))
			.andExpect(status().isCreated())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.*", hasSize(7)))
			.andExpect(jsonPath("$.id").isNotEmpty())
			.andExpect(jsonPath("$.companyTicker").value("KPITTECH"))
			.andExpect(jsonPath("$.companyName").value("KPIT Technologies"))
			.andExpect(jsonPath("$.fiscalYear").value(2026))
			.andExpect(jsonPath("$.fiscalQuarter").value(1))
			.andExpect(jsonPath("$.textLength").value(42))
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();

		UUID id = UUID.fromString(JsonPath.read(response, "$.id"));
		Transcript stored = this.transcriptRepository.findById(id).orElseThrow();
		assertThat(stored.getText()).isEqualTo("We expect revenue growth of 15% next year.");
		assertThat(stored.getCompany().getTicker()).isEqualTo("KPITTECH");
	}

	@Test
	void returnsTranscriptTextAndItsPromises() throws Exception {
		String created = submit(request("NEWGEN", 2025, 3, "We will hire 500 engineers this year."))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		UUID id = UUID.fromString(JsonPath.read(created, "$.id"));
		Transcript stored = this.transcriptRepository.findById(id).orElseThrow();
		Promise promise = new Promise(stored, "Hire 500 engineers this year.", PromiseImportance.HIGH);
		promise.setCategory("hiring");
		promise.setTimeframe("this year");
		this.promiseRepository.saveAndFlush(promise);

		this.mockMvc.perform(get("/api/transcripts/" + id).with(user("demo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.companyTicker").value("NEWGEN"))
			.andExpect(jsonPath("$.text").value("We will hire 500 engineers this year."))
			.andExpect(jsonPath("$.extractionStatus").value("NOT_EXTRACTED"))
			.andExpect(jsonPath("$.extractionError").value(nullValue()))
			.andExpect(jsonPath("$.promises", hasSize(1)))
			.andExpect(jsonPath("$.promises[0].statement").value("Hire 500 engineers this year."))
			.andExpect(jsonPath("$.promises[0].assessment").value("Unassessed"));
	}

	@Test
	void missingTranscriptIsNotFound() throws Exception {
		this.mockMvc.perform(get("/api/transcripts/" + UUID.randomUUID()).with(user("demo")))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail", containsString("was not found")));
	}

	@Test
	void acceptsTextAtMaximumLength() throws Exception {
		submit(request("COFORGE", 2026, 2, "a".repeat(SubmitTranscriptRequest.MAX_TEXT_LENGTH)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.textLength").value(SubmitTranscriptRequest.MAX_TEXT_LENGTH));
	}

	@Test
	void rejectsMissingAndBlankFields() throws Exception {
		submit("""
				{"companyTicker": " ", "text": "   "}
				""")
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value("One or more fields are invalid."))
			.andExpect(jsonPath("$.errors", hasSize(4)))
			.andExpect(jsonPath("$.errors[0].field").value("companyTicker"))
			.andExpect(jsonPath("$.errors[0].message").value("is required"))
			.andExpect(jsonPath("$.errors[1].field").value("fiscalQuarter"))
			.andExpect(jsonPath("$.errors[2].field").value("fiscalYear"))
			.andExpect(jsonPath("$.errors[3].field").value("text"))
			.andExpect(jsonPath("$.errors[3].message").value("is required and must not be blank"));
	}

	@Test
	void rejectsOutOfRangeFiscalPeriod() throws Exception {
		submit(request("KPITTECH", 1999, 5, "Transcript text"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasSize(2)))
			.andExpect(jsonPath("$.errors[0].field").value("fiscalQuarter"))
			.andExpect(jsonPath("$.errors[0].message").value("must be between 1 and 4"))
			.andExpect(jsonPath("$.errors[1].field").value("fiscalYear"))
			.andExpect(jsonPath("$.errors[1].message").value("must be between 2000 and 2100"));
	}

	@Test
	void rejectsOversizedText() throws Exception {
		submit(request("KPITTECH", 2026, 1, "a".repeat(SubmitTranscriptRequest.MAX_TEXT_LENGTH + 1)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasSize(1)))
			.andExpect(jsonPath("$.errors[0].field").value("text"))
			.andExpect(jsonPath("$.errors[0].message").value("must be at most 500000 characters"));
		assertThat(this.transcriptRepository.count()).isZero();
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		submit("{\"companyTicker\": \"KPITTECH\", ")
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail")
				.value("Request body is missing or is not valid JSON with the expected field types."));
	}

	@Test
	void rejectsWrongFieldType() throws Exception {
		submit("""
				{"companyTicker": "KPITTECH", "fiscalYear": "last year", "fiscalQuarter": 1, "text": "Text"}
				""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail")
				.value("Request body is missing or is not valid JSON with the expected field types."));
	}

	@Test
	void rejectsNonJsonContentType() throws Exception {
		this.mockMvc
			.perform(post("/api/transcripts").with(user("demo"))
				.with(csrf())
				.contentType(MediaType.TEXT_PLAIN)
				.content("Transcript text"))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
	}

	@Test
	void rejectsUnknownCompanyTicker() throws Exception {
		submit(request("TCS", 2026, 1, "Transcript text"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(
					"Unknown companyTicker 'TCS'. Supported tickers: COFORGE, KPITTECH, LTIM, NEWGEN, PERSISTENT."));
	}

	@Test
	void rejectsSecondTranscriptForSameCompanyAndQuarter() throws Exception {
		submit(request("NEWGEN", 2026, 3, "First transcript")).andExpect(status().isCreated());

		submit(request("NEWGEN", 2026, 3, "Second transcript"))
			.andExpect(status().isConflict())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail", containsString("NEWGEN FY2026 Q3 already exists")));
		assertThat(this.transcriptRepository.count()).isEqualTo(1);
	}

	@Test
	void storesTextExtractedFromPdf() throws Exception {
		byte[] pdf = pdf("We expect revenue growth of 15 percent next year.");

		String response = upload("KPITTECH", 2026, 1, pdf, "call.pdf")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.companyTicker").value("KPITTECH"))
			.andExpect(jsonPath("$.fiscalYear").value(2026))
			.andExpect(jsonPath("$.fiscalQuarter").value(1))
			.andReturn()
			.getResponse()
			.getContentAsString();

		UUID id = UUID.fromString(JsonPath.read(response, "$.id"));
		assertThat(this.transcriptRepository.findById(id).orElseThrow().getText())
			.contains("We expect revenue growth of 15 percent next year.");
	}

	@Test
	void rejectsNonPdfUpload() throws Exception {
		upload("KPITTECH", 2026, 1, "not a pdf".getBytes(), "notes.txt")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("File must be a PDF."));
		assertThat(this.transcriptRepository.count()).isZero();
	}

	@Test
	void rejectsPdfWithNoExtractableText() throws Exception {
		upload("KPITTECH", 2026, 2, pdf(null), "blank.pdf")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("The PDF contains no extractable text."));
	}

	@Test
	void rejectsSecondPdfForSameCompanyAndQuarter() throws Exception {
		upload("LTIM", 2026, 4, pdf("First call."), "first.pdf").andExpect(status().isCreated());

		upload("LTIM", 2026, 4, pdf("Second call."), "second.pdf")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail", containsString("LTIM FY2026 Q4 already exists")));
	}

	private ResultActions upload(String ticker, int fiscalYear, int fiscalQuarter, byte[] bytes, String filename)
			throws Exception {
		MockMultipartFile file = new MockMultipartFile("file", filename, MediaType.APPLICATION_PDF_VALUE, bytes);
		return this.mockMvc.perform(multipart("/api/transcripts/pdf").file(file)
			.param("companyTicker", ticker)
			.param("fiscalYear", String.valueOf(fiscalYear))
			.param("fiscalQuarter", String.valueOf(fiscalQuarter))
			.with(user("demo"))
			.with(csrf()));
	}

	private static byte[] pdf(String text) throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage();
			document.addPage(page);
			if (text != null) {
				try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
					stream.beginText();
					stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
					stream.newLineAtOffset(50, 700);
					stream.showText(text);
					stream.endText();
				}
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			document.save(out);
			return out.toByteArray();
		}
	}

	private ResultActions submit(String json) throws Exception {
		return this.mockMvc.perform(post("/api/transcripts").with(user("demo"))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private static String request(String ticker, int fiscalYear, int fiscalQuarter, String text) {
		return """
				{"companyTicker": "%s", "fiscalYear": %d, "fiscalQuarter": %d, "text": "%s"}
				""".formatted(ticker, fiscalYear, fiscalQuarter, text);
	}

}
