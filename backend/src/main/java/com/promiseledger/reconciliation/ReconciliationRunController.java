package com.promiseledger.reconciliation;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReconciliationRunController {

	private final ReconciliationRunService reconciliationRunService;

	ReconciliationRunController(ReconciliationRunService reconciliationRunService) {
		this.reconciliationRunService = reconciliationRunService;
	}

	@GetMapping("/api/transcripts/{transcriptId}/reconciliation-runs")
	List<ReconciliationRunService.RunDetail> list(@PathVariable UUID transcriptId) {
		return this.reconciliationRunService.list(transcriptId);
	}

	@GetMapping("/api/reconciliation-runs/{runId}")
	ReconciliationRunService.RunDetail read(@PathVariable UUID runId) {
		return this.reconciliationRunService.read(runId);
	}

	@PostMapping("/api/transcripts/{transcriptId}/reconcile")
	ReconciliationRunService.RunDetail retry(@PathVariable UUID transcriptId) {
		ReconciliationRun run = this.reconciliationRunService.retry(transcriptId);
		return this.reconciliationRunService.read(run.getId());
	}

}
