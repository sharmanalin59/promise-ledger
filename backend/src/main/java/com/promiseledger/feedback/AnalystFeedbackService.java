package com.promiseledger.feedback;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.promiseledger.assessment.CompanyAssessmentRepository;
import com.promiseledger.assessment.PromisePeriodAssessmentRepository;
import com.promiseledger.development.CompanyDevelopmentRepository;
import com.promiseledger.promise.PromiseRepository;
import com.promiseledger.user.User;
import com.promiseledger.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

@Service
public class AnalystFeedbackService {

	static final Set<String> ENTITY_TYPES = Set.of("PROMISE", "COMPANY_DEVELOPMENT", "PROMISE_ASSESSMENT",
			"COMPANY_ASSESSMENT");

	static final Set<String> FEEDBACK_TYPES = Set.of("DISAGREEMENT", "CORRECTION", "ADDITIONAL_CONTEXT", "APPROVAL");

	static final Set<String> ASSESSMENT_TARGETS = Set.of("PROMISE_ASSESSMENT", "COMPANY_ASSESSMENT");

	static final Set<String> PROGRESS = Set.of("ON_TRACK", "AT_RISK", "BEHIND", "INSUFFICIENT_EVIDENCE");

	static final Set<String> OUTCOMES = Set.of("ACHIEVED", "PARTIALLY_ACHIEVED", "MISSED", "UNDETERMINED");

	static final Set<String> LIFECYCLE = Set.of("ACTIVE", "WITHDRAWN", "CLOSED");

	private final AnalystFeedbackRepository feedbackRepository;

	private final AssessmentOverrideRepository overrideRepository;

	private final UserRepository userRepository;

	private final PromiseRepository promiseRepository;

	private final CompanyDevelopmentRepository developmentRepository;

	private final PromisePeriodAssessmentRepository promiseAssessmentRepository;

	private final CompanyAssessmentRepository companyAssessmentRepository;

	public AnalystFeedbackService(AnalystFeedbackRepository feedbackRepository,
			AssessmentOverrideRepository overrideRepository, UserRepository userRepository,
			PromiseRepository promiseRepository, CompanyDevelopmentRepository developmentRepository,
			PromisePeriodAssessmentRepository promiseAssessmentRepository,
			CompanyAssessmentRepository companyAssessmentRepository) {
		this.feedbackRepository = feedbackRepository;
		this.overrideRepository = overrideRepository;
		this.userRepository = userRepository;
		this.promiseRepository = promiseRepository;
		this.developmentRepository = developmentRepository;
		this.promiseAssessmentRepository = promiseAssessmentRepository;
		this.companyAssessmentRepository = companyAssessmentRepository;
	}

	@Transactional
	public AnalystFeedback addFeedback(String username, String entityType, UUID entityId, String feedbackType,
			String body) {
		requireEntity(entityType, entityId);
		if (!FEEDBACK_TYPES.contains(feedbackType)) {
			throw badRequest("Feedback type is not supported.");
		}
		String text = requiredText(body, "Feedback text is required.");
		return this.feedbackRepository
			.saveAndFlush(new AnalystFeedback(user(username), entityType, entityId, feedbackType, text));
	}

	@Transactional(readOnly = true)
	public List<AnalystFeedback> listFeedback(String username, String entityType, UUID entityId) {
		requireKnownEntity(entityType);
		return this.feedbackRepository.findByUser_IdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(user(username).getId(),
				entityType, entityId);
	}

	@Transactional
	public AnalystFeedback editFeedback(String username, UUID feedbackId, String feedbackType, String body) {
		if (!FEEDBACK_TYPES.contains(feedbackType)) {
			throw badRequest("Feedback type is not supported.");
		}
		User author = user(username);
		AnalystFeedback feedback = this.feedbackRepository.findById(feedbackId)
			.filter((row) -> row.getUserId().equals(author.getId()))
			.orElseThrow(() -> notFound("Feedback was not found."));
		feedback.setFeedbackType(feedbackType);
		feedback.setBody(requiredText(body, "Feedback text is required."));
		return this.feedbackRepository.saveAndFlush(feedback);
	}

	@Transactional
	public AssessmentOverride addOverride(String username, OverrideInput input) {
		if (!ASSESSMENT_TARGETS.contains(input.targetType())) {
			throw badRequest("Only a promise assessment or a company assessment can be overridden.");
		}
		requireEntity(input.targetType(), input.targetId());
		String note = blankToNull(input.note());
		User author = user(username);
		if ("PROMISE_ASSESSMENT".equals(input.targetType())) {
			rejectCompanyFields(input);
			String progress = enumValue(input.progress(), PROGRESS, "Progress is not a supported value.");
			String outcome = enumValue(input.outcome(), OUTCOMES, "Outcome is not a supported value.");
			String lifecycle = enumValue(input.lifecycleStatus(), LIFECYCLE, "Lifecycle is not a supported value.");
			if (note == null && progress == null && outcome == null && lifecycle == null) {
				throw badRequest("An override needs a note or a structured value.");
			}
			return this.overrideRepository.saveAndFlush(new AssessmentOverride(author, input.targetType(),
					input.targetId(), note, progress, outcome, lifecycle, null, null, null, null, null));
		}
		rejectPromiseFields(input);
		String summary = blankToNull(input.summary());
		String direction = blankToNull(input.businessDirection());
		String keyChanges = blankToNull(input.keyChanges());
		String risks = blankToNull(input.risks());
		String opportunities = blankToNull(input.opportunities());
		if (note == null && summary == null && direction == null && keyChanges == null && risks == null
				&& opportunities == null) {
			throw badRequest("An override needs a note or a structured value.");
		}
		return this.overrideRepository.saveAndFlush(new AssessmentOverride(author, input.targetType(), input.targetId(),
				note, null, null, null, summary, direction, keyChanges, risks, opportunities));
	}

	@Transactional(readOnly = true)
	public List<AssessmentOverride> listOverrides(String username, String targetType, UUID targetId) {
		if (!ASSESSMENT_TARGETS.contains(targetType)) {
			throw badRequest("Only a promise assessment or a company assessment can be overridden.");
		}
		user(username);
		return this.overrideRepository.findForTarget(targetType, targetId);
	}

	private void requireEntity(String entityType, UUID entityId) {
		requireKnownEntity(entityType);
		boolean found = switch (entityType) {
			case "PROMISE" -> this.promiseRepository.existsById(entityId);
			case "COMPANY_DEVELOPMENT" -> this.developmentRepository.existsById(entityId);
			case "PROMISE_ASSESSMENT" -> this.promiseAssessmentRepository.existsById(entityId);
			case "COMPANY_ASSESSMENT" -> this.companyAssessmentRepository.existsById(entityId);
			default -> false;
		};
		if (!found) {
			throw notFound("The record was not found.");
		}
	}

	private static void requireKnownEntity(String entityType) {
		if (!ENTITY_TYPES.contains(entityType)) {
			throw badRequest("Entity type is not supported.");
		}
	}

	private static void rejectCompanyFields(OverrideInput input) {
		if (blankToNull(input.summary()) != null || blankToNull(input.businessDirection()) != null
				|| blankToNull(input.keyChanges()) != null || blankToNull(input.risks()) != null
				|| blankToNull(input.opportunities()) != null) {
			throw badRequest("A promise assessment override does not replace the company assessment.");
		}
	}

	private static void rejectPromiseFields(OverrideInput input) {
		if (blankToNull(input.progress()) != null || blankToNull(input.outcome()) != null
				|| blankToNull(input.lifecycleStatus()) != null) {
			throw badRequest("A company assessment override does not replace the promise assessment.");
		}
	}

	private static String enumValue(String value, Set<String> allowed, String message) {
		String text = blankToNull(value);
		if (text != null && !allowed.contains(text)) {
			throw badRequest(message);
		}
		return text;
	}

	private static String requiredText(String value, String message) {
		String text = blankToNull(value);
		if (text == null) {
			throw badRequest(message);
		}
		return text;
	}

	private static String blankToNull(String value) {
		if (value == null) {
			return null;
		}
		String text = value.trim();
		return text.isEmpty() ? null : text;
	}

	private User user(String username) {
		if (username == null || username.isBlank()) {
			throw unauthorized();
		}
		return this.userRepository.findByUsernameIgnoreCase(username).orElseThrow(this::unauthorized);
	}

	private ErrorResponseException unauthorized() {
		return new ErrorResponseException(HttpStatus.UNAUTHORIZED,
				ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Authentication is required."), null);
	}

	private static ErrorResponseException badRequest(String detail) {
		return new ErrorResponseException(HttpStatus.BAD_REQUEST,
				ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail), null);
	}

	private static ErrorResponseException notFound(String detail) {
		return new ErrorResponseException(HttpStatus.NOT_FOUND,
				ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, detail), null);
	}

	public record OverrideInput(String targetType, UUID targetId, String note, String progress, String outcome,
			String lifecycleStatus, String summary, String businessDirection, String keyChanges, String risks,
			String opportunities) {
	}

}
