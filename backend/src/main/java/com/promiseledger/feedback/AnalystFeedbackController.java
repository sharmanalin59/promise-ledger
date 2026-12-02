package com.promiseledger.feedback;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AnalystFeedbackController {

	private final AnalystFeedbackService feedbackService;

	AnalystFeedbackController(AnalystFeedbackService feedbackService) {
		this.feedbackService = feedbackService;
	}

	@PostMapping("/api/feedback")
	FeedbackResponse add(@AuthenticationPrincipal UserDetails principal, @Valid @RequestBody FeedbackRequest request) {
		return FeedbackResponse.from(this.feedbackService.addFeedback(username(principal), request.entityType(),
				request.entityId(), request.feedbackType(), request.body()));
	}

	@GetMapping("/api/feedback")
	List<FeedbackResponse> list(@AuthenticationPrincipal UserDetails principal, @RequestParam String entityType,
			@RequestParam UUID entityId) {
		return this.feedbackService.listFeedback(username(principal), entityType, entityId)
			.stream()
			.map(FeedbackResponse::from)
			.toList();
	}

	@PutMapping("/api/feedback/{feedbackId}")
	FeedbackResponse edit(@AuthenticationPrincipal UserDetails principal, @PathVariable UUID feedbackId,
			@Valid @RequestBody FeedbackEditRequest request) {
		return FeedbackResponse.from(this.feedbackService.editFeedback(username(principal), feedbackId,
				request.feedbackType(), request.body()));
	}

	@PostMapping("/api/assessment-overrides")
	OverrideResponse addOverride(@AuthenticationPrincipal UserDetails principal,
			@Valid @RequestBody OverrideRequest request) {
		return OverrideResponse.from(this.feedbackService.addOverride(username(principal), request.toInput()));
	}

	@GetMapping("/api/assessment-overrides")
	List<OverrideResponse> listOverrides(@AuthenticationPrincipal UserDetails principal, @RequestParam String targetType,
			@RequestParam UUID targetId) {
		return this.feedbackService.listOverrides(username(principal), targetType, targetId)
			.stream()
			.map(OverrideResponse::from)
			.toList();
	}

	private static String username(UserDetails principal) {
		if (principal == null || principal.getUsername() == null || principal.getUsername().isBlank()) {
			throw new ErrorResponseException(HttpStatus.UNAUTHORIZED,
					ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Signed-in user is required."), null);
		}
		return principal.getUsername();
	}

	record FeedbackRequest(@NotBlank String entityType, @NotNull UUID entityId, @NotBlank String feedbackType,
			@NotBlank String body) {
	}

	record FeedbackEditRequest(@NotBlank String feedbackType, @NotBlank String body) {
	}

	record FeedbackResponse(UUID id, String entityType, UUID entityId, String feedbackType, String body, String source,
			String createdAt, String updatedAt) {

		static FeedbackResponse from(AnalystFeedback feedback) {
			return new FeedbackResponse(feedback.getId(), feedback.getEntityType(), feedback.getEntityId(),
					feedback.getFeedbackType(), feedback.getBody(), feedback.getSource(),
					feedback.getCreatedAt().toString(), feedback.getUpdatedAt().toString());
		}

	}

	record OverrideRequest(@NotBlank String targetType, @NotNull UUID targetId, String note, String progress,
			String outcome, String lifecycleStatus, String summary, String businessDirection, String keyChanges,
			String risks, String opportunities) {

		AnalystFeedbackService.OverrideInput toInput() {
			return new AnalystFeedbackService.OverrideInput(targetType, targetId, note, progress, outcome,
					lifecycleStatus, summary, businessDirection, keyChanges, risks, opportunities);
		}

	}

	record OverrideResponse(UUID id, String author, String targetType, UUID targetId, String note, String progress,
			String outcome, String lifecycleStatus, String summary, String businessDirection, String keyChanges,
			String risks, String opportunities, String source, String createdAt) {

		static OverrideResponse from(AssessmentOverride override) {
			return new OverrideResponse(override.getId(), override.getUser().getUsername(), override.getTargetType(),
					override.getTargetId(), override.getNote(), override.getProgress(), override.getOutcome(),
					override.getLifecycleStatus(), override.getSummary(), override.getBusinessDirection(),
					override.getKeyChanges(), override.getRisks(), override.getOpportunities(), override.getSource(),
					override.getCreatedAt().toString());
		}

	}

}
