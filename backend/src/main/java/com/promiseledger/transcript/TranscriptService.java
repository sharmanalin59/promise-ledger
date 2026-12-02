package com.promiseledger.transcript;

import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.promiseledger.company.Company;
import com.promiseledger.company.CompanyRepository;
import com.promiseledger.promise.PromiseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TranscriptService {

	private static final Logger log = LoggerFactory.getLogger(TranscriptService.class);

	private final CompanyRepository companyRepository;

	private final TranscriptRepository transcriptRepository;

	private final PromiseRepository promiseRepository;

	private final PdfTextExtractor pdfTextExtractor;

	private final Validator validator;

	public TranscriptService(CompanyRepository companyRepository, TranscriptRepository transcriptRepository,
			PromiseRepository promiseRepository, PdfTextExtractor pdfTextExtractor, Validator validator) {
		this.companyRepository = companyRepository;
		this.transcriptRepository = transcriptRepository;
		this.promiseRepository = promiseRepository;
		this.pdfTextExtractor = pdfTextExtractor;
		this.validator = validator;
	}

	@Transactional(readOnly = true)
	public TranscriptDetailResponse get(UUID id) {
		Transcript transcript = this.transcriptRepository.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
					"Transcript " + id + " was not found."));
		return TranscriptDetailResponse.from(transcript,
				this.promiseRepository.findByTranscriptIdOrderByCreatedAtAsc(id));
	}

	@Transactional
	public Transcript submitPdf(String companyTicker, Integer fiscalYear, Integer fiscalQuarter, MultipartFile file) {
		String text = this.pdfTextExtractor.extract(file);
		SubmitTranscriptRequest request = new SubmitTranscriptRequest(companyTicker, fiscalYear, fiscalQuarter, text);
		Set<ConstraintViolation<SubmitTranscriptRequest>> violations = this.validator.validate(request);
		if (!violations.isEmpty()) {
			String detail = violations.stream()
				.sorted(Comparator.comparing(violation -> violation.getPropertyPath().toString()))
				.map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
				.collect(Collectors.joining("; "));
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
		}
		return submit(request);
	}

	@Transactional
	public Transcript submit(SubmitTranscriptRequest request) {
		String ticker = request.companyTicker().trim().toUpperCase(Locale.ROOT);
		Company company = this.companyRepository.findByTicker(ticker).orElseThrow(() -> {
			log.warn(
					"ticker={} fiscalYear={} fiscalQuarter={} stage=submission status=rejected reason=unknown-company",
					ticker, request.fiscalYear(), request.fiscalQuarter());
			return new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Unknown companyTicker '%s'. Supported tickers: %s.".formatted(ticker, supportedTickers()));
		});
		if (this.transcriptRepository.existsByCompanyAndFiscalYearAndFiscalQuarter(company, request.fiscalYear(),
				request.fiscalQuarter())) {
			log.warn(
					"ticker={} fiscalYear={} fiscalQuarter={} stage=submission status=rejected reason=duplicate-quarter",
					ticker, request.fiscalYear(), request.fiscalQuarter());
			throw new ResponseStatusException(HttpStatus.CONFLICT, "A transcript for %s FY%d Q%d already exists."
				.formatted(ticker, request.fiscalYear(), request.fiscalQuarter()));
		}
		Transcript saved = this.transcriptRepository
			.saveAndFlush(new Transcript(company, request.fiscalYear(), request.fiscalQuarter(), request.text()));
		log.info(
				"transcriptId={} ticker={} fiscalYear={} fiscalQuarter={} stage=stored status=stored textChars={}",
				saved.getId(), ticker, request.fiscalYear(), request.fiscalQuarter(), request.text().length());
		return saved;
	}

	private String supportedTickers() {
		return this.companyRepository.findAll()
			.stream()
			.map(Company::getTicker)
			.sorted()
			.collect(Collectors.joining(", "));
	}

}
