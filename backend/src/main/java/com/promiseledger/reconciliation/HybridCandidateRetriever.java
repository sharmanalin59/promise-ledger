package com.promiseledger.reconciliation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class HybridCandidateRetriever implements CandidateRetriever {

	private static final Logger logger = LoggerFactory.getLogger(HybridCandidateRetriever.class);

	private final JdbcTemplate jdbcTemplate;

	private final EmbeddingClient embeddingClient;

	private final EmbeddingProperties embeddings;

	private final PromiseEmbeddingStore embeddingStore;

	HybridCandidateRetriever(JdbcTemplate jdbcTemplate, EmbeddingClient embeddingClient, EmbeddingProperties embeddings,
			PromiseEmbeddingStore embeddingStore) {
		this.jdbcTemplate = jdbcTemplate;
		this.embeddingClient = embeddingClient;
		this.embeddings = embeddings;
		this.embeddingStore = embeddingStore;
	}

	@Override
	public Retrieval retrieve(UUID companyId, String objective) {
		this.embeddingStore.refresh(companyId);
		List<PromiseEmbeddingStore.ScoredPromise> structured = structured(companyId, objective);
		List<PromiseEmbeddingStore.ScoredPromise> semantic = List.of();
		boolean semanticRan = false;
		if (this.embeddingClient.isConfigured()) {
			try {
				semantic = this.embeddingStore.nearest(companyId, objective, this.embeddings.limit());
				semanticRan = true;
			}
			catch (RuntimeException ex) {
				logger.warn("companyId={} stage=embedding status=unavailable retrievalMode=STRUCTURED reason={}",
						companyId, ex.getClass().getSimpleName());
			}
		}
		Map<UUID, PromiseEmbeddingStore.ScoredPromise> merged = new LinkedHashMap<>();
		for (PromiseEmbeddingStore.ScoredPromise candidate : semantic) {
			merged.put(candidate.id(), candidate);
		}
		for (PromiseEmbeddingStore.ScoredPromise candidate : structured) {
			merged.putIfAbsent(candidate.id(), new PromiseEmbeddingStore.ScoredPromise(candidate.id(),
					candidate.statement(), candidate.category(), candidate.project(), candidate.segment(),
					candidate.metric(), candidate.timeframe(), Double.MAX_VALUE));
		}
		List<PromiseEmbeddingStore.ScoredPromise> ranked = merged.values()
			.stream()
			.sorted((left, right) -> Double.compare(left.distance(), right.distance()))
			.limit(this.embeddings.limit())
			.toList();
		List<Candidate> candidates = new ArrayList<>();
		for (int i = 0; i < ranked.size(); i++) {
			PromiseEmbeddingStore.ScoredPromise candidate = ranked.get(i);
			candidates.add(new Candidate(candidate.id(), candidate.statement(), candidate.category(),
					candidate.project(), candidate.segment(), candidate.metric(), candidate.timeframe(), i + 1));
		}
		String mode = semanticRan ? "HYBRID" : "STRUCTURED";
		if (semanticRan && structured.isEmpty() && !semantic.isEmpty()) {
			mode = "SEMANTIC";
		}
		return new Retrieval(mode, candidates);
	}

	private List<PromiseEmbeddingStore.ScoredPromise> structured(UUID companyId, String objective) {
		List<String> terms = ObjectiveText.terms(ObjectiveText.normalize(objective));
		if (terms.isEmpty()) {
			return List.of();
		}
		StringBuilder sql = new StringBuilder("""
				SELECT p.id, p.statement, p.category, p.project, p.segment, p.metric, p.timeframe
				FROM promises p
				JOIN transcripts t ON t.id = p.transcript_id
				WHERE t.company_id = ?::char(36)
				  AND (
				""");
		List<Object> args = new ArrayList<>();
		args.add(companyId.toString());
		for (int i = 0; i < terms.size(); i++) {
			if (i > 0) {
				sql.append(" OR ");
			}
			sql.append("""
					p.statement ILIKE ? ESCAPE '\\'
					OR COALESCE(p.category, '') ILIKE ? ESCAPE '\\'
					OR COALESCE(p.project, '') ILIKE ? ESCAPE '\\'
					OR COALESCE(p.segment, '') ILIKE ? ESCAPE '\\'
					OR COALESCE(p.metric, '') ILIKE ? ESCAPE '\\'
					OR COALESCE(p.target, '') ILIKE ? ESCAPE '\\'
					OR COALESCE(p.timeframe, '') ILIKE ? ESCAPE '\\'
					""");
			String pattern = "%" + terms.get(i).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
			for (int column = 0; column < 7; column++) {
				args.add(pattern);
			}
		}
		sql.append(") LIMIT ?");
		args.add(this.embeddings.limit());
		return this.jdbcTemplate.query(sql.toString(), (rs, row) -> new PromiseEmbeddingStore.ScoredPromise(
				UUID.fromString(rs.getString("id").trim()), rs.getString("statement"), rs.getString("category"),
				rs.getString("project"), rs.getString("segment"), rs.getString("metric"), rs.getString("timeframe"),
				Double.MAX_VALUE), args.toArray());
	}

}
