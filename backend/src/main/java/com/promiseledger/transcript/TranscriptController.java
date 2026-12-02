package com.promiseledger.transcript;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/transcripts")
class TranscriptController {

	private final TranscriptService transcriptService;

	TranscriptController(TranscriptService transcriptService) {
		this.transcriptService = transcriptService;
	}

	@GetMapping("/{id}")
	TranscriptDetailResponse get(@PathVariable UUID id) {
		return this.transcriptService.get(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	TranscriptResponse submit(@Valid @RequestBody SubmitTranscriptRequest request) {
		return TranscriptResponse.from(this.transcriptService.submit(request));
	}

	@PostMapping(path = "/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	TranscriptResponse uploadPdf(@RequestParam(required = false) String companyTicker,
			@RequestParam(required = false) Integer fiscalYear,
			@RequestParam(required = false) Integer fiscalQuarter,
			@RequestParam(name = "file", required = false) MultipartFile file) {
		return TranscriptResponse.from(this.transcriptService.submitPdf(companyTicker, fiscalYear, fiscalQuarter, file));
	}

}
