package com.promiseledger.reconciliation;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class BoundedSearchRunner {

	private final ExecutorService pool;

	public BoundedSearchRunner(@Value("${reconciliation.search-concurrency:4}") int concurrency) {
		int size = Math.max(1, concurrency);
		this.pool = Executors.newFixedThreadPool(size, (runnable) -> {
			Thread thread = new Thread(runnable, "reconciliation-search");
			thread.setDaemon(true);
			return thread;
		});
	}

	public void run(List<Runnable> tasks) {
		if (tasks == null || tasks.isEmpty()) {
			return;
		}
		if (tasks.size() == 1 || TransactionSynchronizationManager.isActualTransactionActive()) {
			tasks.forEach(Runnable::run);
			return;
		}
		List<Future<?>> futures = new ArrayList<>();
		for (Runnable task : tasks) {
			futures.add(this.pool.submit(task));
		}
		for (Future<?> future : futures) {
			try {
				future.get();
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Relationship search was interrupted.", ex);
			}
			catch (ExecutionException ex) {
				Throwable cause = ex.getCause() == null ? ex : ex.getCause();
				if (cause instanceof RuntimeException runtime) {
					throw runtime;
				}
				throw new IllegalStateException("Relationship search failed.", cause);
			}
		}
	}

	@PreDestroy
	void shutdown() {
		this.pool.shutdownNow();
	}

}
