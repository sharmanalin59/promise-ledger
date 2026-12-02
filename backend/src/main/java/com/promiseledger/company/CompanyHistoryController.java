package com.promiseledger.company;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CompanyHistoryController {

	private final CompanyHistoryService companyHistoryService;

	private final CompanyWorkspaceService workspaceService;

	CompanyHistoryController(CompanyHistoryService companyHistoryService, CompanyWorkspaceService workspaceService) {
		this.companyHistoryService = companyHistoryService;
		this.workspaceService = workspaceService;
	}

	@GetMapping("/api/companies/{companyId}/developments")
	List<CompanyHistoryService.DevelopmentView> developments(@PathVariable UUID companyId) {
		return this.companyHistoryService.developments(companyId);
	}

	@GetMapping("/api/companies/{companyId}/assessments")
	List<CompanyHistoryService.AssessmentView> assessments(@PathVariable UUID companyId) {
		return this.companyHistoryService.quarterlyAssessments(companyId);
	}

	@GetMapping("/api/companies/{companyId}/promises")
	List<CompanyWorkspaceService.PromiseRow> promises(@PathVariable UUID companyId) {
		return this.workspaceService.promises(companyId);
	}

	@GetMapping("/api/companies/{companyId}/quarters/{fiscalYear}/{fiscalQuarter}")
	CompanyWorkspaceService.QuarterView quarter(@PathVariable UUID companyId, @PathVariable int fiscalYear,
			@PathVariable int fiscalQuarter) {
		return this.workspaceService.quarter(companyId, fiscalYear, fiscalQuarter);
	}

	@GetMapping("/api/companies/{companyId}/developments/{developmentId}")
	CompanyHistoryService.DevelopmentView development(@PathVariable UUID companyId, @PathVariable UUID developmentId) {
		return this.companyHistoryService.developments(companyId)
			.stream()
			.filter((development) -> developmentId.equals(development.id()))
			.findFirst()
			.orElseThrow(() -> new org.springframework.web.ErrorResponseException(org.springframework.http.HttpStatus.NOT_FOUND,
					org.springframework.http.ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatus.NOT_FOUND,
							"Development was not found."),
					null));
	}

}
