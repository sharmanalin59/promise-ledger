package com.promiseledger.reconciliation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.promiseledger.promise.ProgressObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RelationshipSearchService {

	private static final Logger logger = LoggerFactory.getLogger(RelationshipSearchService.class);

	private final PromiseReconciliationRepository reconciliationRepository;

	private final ProgressObservationRepository progressObservationRepository;

	private final ReconciliationService reconciliationService;

	private final RelationshipTaskService taskService;

	private final BoundedSearchRunner runner;

	public RelationshipSearchService(PromiseReconciliationRepository reconciliationRepository,
			ProgressObservationRepository progressObservationRepository, ReconciliationService reconciliationService,
			RelationshipTaskService taskService, BoundedSearchRunner runner) {
		this.reconciliationRepository = reconciliationRepository;
		this.progressObservationRepository = progressObservationRepository;
		this.reconciliationService = reconciliationService;
		this.taskService = taskService;
		this.runner = runner;
	}

	public SearchResult search(UUID runId, UUID companyId) {
		List<UUID> newPromiseIds = this.reconciliationRepository.findNewPromiseIdsByRunId(runId)
			.stream()
			.distinct()
			.toList();
		AtomicInteger relationships = new AtomicInteger();
		AtomicInteger updateLinks = new AtomicInteger();
		AtomicInteger progressLinks = new AtomicInteger();
		AtomicInteger failures = new AtomicInteger();
		List<Runnable> tasks = new ArrayList<>();
		for (UUID promiseId : newPromiseIds) {
			tasks.add(() -> runTask(runId, promiseId, "promise-relationship",
					() -> relationships.addAndGet(this.taskService.relatePromise(promiseId, runId)), failures));
			tasks.add(() -> runTask(runId, promiseId, "development-update",
					() -> updateLinks.addAndGet(this.taskService.linkLaterUpdates(promiseId, runId)), failures));
		}
		for (UUID progressId : this.progressObservationRepository.findUnlinkedIdsForRun(runId)) {
			tasks.add(() -> runTask(runId, progressId, "promise-progress",
					() -> progressLinks.addAndGet(this.reconciliationService.linkUnlinkedProgress(progressId, runId)),
					failures));
		}
		logger.info(
				"companyId={} reconciliationRunId={} stage=relationship-search status=started tasks={} newPromises={}",
				companyId, runId, tasks.size(), newPromiseIds.size());
		try {
			this.runner.run(tasks);
		}
		catch (RuntimeException ex) {
			failures.incrementAndGet();
			logger.error("companyId={} reconciliationRunId={} stage=relationship-search status=failed reason={}",
					companyId, runId, ex.getMessage(), ex);
		}
		String summary = "tasks=%d relationships=%d updateLinks=%d progressLinks=%d failures=%d".formatted(tasks.size(),
				relationships.get(), updateLinks.get(), progressLinks.get(), failures.get());
		logger.info("companyId={} reconciliationRunId={} stage=relationship-search status=completed {}", companyId,
				runId, summary);
		return new SearchResult(failures.get(), summary);
	}

	private static void runTask(UUID runId, UUID promiseId, String task, Runnable action, AtomicInteger failures) {
		try {
			action.run();
		}
		catch (RuntimeException ex) {
			failures.incrementAndGet();
			logger.error(
					"promiseId={} reconciliationRunId={} stage=relationship-search task={} status=failed reason={}",
					promiseId, runId, task, ex.getMessage(), ex);
		}
	}

	public record SearchResult(int failures, String summary) {
	}

}
