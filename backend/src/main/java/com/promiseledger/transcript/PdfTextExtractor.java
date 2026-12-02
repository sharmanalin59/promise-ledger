package com.promiseledger.transcript;

import java.io.IOException;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Component
class PdfTextExtractor {

	private static final Logger log = LoggerFactory.getLogger(PdfTextExtractor.class);

	static final long MAX_BYTES = 10L * 1024 * 1024;

	String extract(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw reject("A PDF file is required.");
		}
		String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
		if (!filename.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
			throw reject("File must be a PDF.");
		}
		if (file.getSize() > MAX_BYTES) {
			throw reject("PDF must be at most 10 MB.");
		}
		try (PDDocument document = Loader.loadPDF(file.getBytes())) {
			String text = new PDFTextStripper().getText(document).trim();
			if (text.isBlank()) {
				throw reject("The PDF contains no extractable text.");
			}
			return text;
		}
		catch (ResponseStatusException ex) {
			throw ex;
		}
		catch (IOException ex) {
			log.warn("stage=submission status=rejected reason=unreadable-pdf", ex);
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The PDF could not be read.", ex);
		}
	}

	private static ResponseStatusException reject(String reason) {
		log.warn("stage=submission status=rejected reason={}", reason);
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
	}

}
