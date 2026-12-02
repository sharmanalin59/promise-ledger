package com.promiseledger.reconciliation;

import java.util.List;
import java.util.UUID;

import com.promiseledger.transcript.ContentHash;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class PromiseEmbeddingStore {

	private static final Logger logger = LoggerFactory.getLogger(PromiseEmbeddingStore.class);

	private final JdbcTemplate jdbcTemplate;

	private final EmbeddingClient embeddingClient;

	PromiseEmbeddingStore(JdbcTemplate jdbcTemplate, EmbeddingClient embeddingClient) {
		this.jdbcTemplate = jdbcTemplate;
		this.embeddingClient = embeddingClient;
	}

	void refresh(UUID companyId) {
		if (!this.embeddingClient.isConfigured()) {
			return;
		}
		List<PromiseText> promises = this.jdbcTemplate.query("""
				SELECT p.id, p.statement
				FROM promises p
				JOIN transcripts t ON t.id = p.transcript_id
				WHERE t.company_id = ?::char(36)
				""", (rs, row) -> new PromiseText(UUID.fromString(rs.getString("id").trim()), rs.getString("statement")),
				companyId.toString());
		for (PromiseText promise : promises) {
			String normalized = ObjectiveText.normalize(promise.statement());
			String hash = ContentHash.sha256(normalized);
			String stored = this.jdbcTemplate.query("""
					SELECT content_hash FROM promise_embeddings WHERE promise_id = ?
					""", (rs, row) -> rs.getString("content_hash"), promise.id().toString())
				.stream()
				.findFirst()
				.orElse(null);
			if (hash.equals(stored)) {
				continue;
			}
			try {
				float[] vector = this.embeddingClient.embed(normalized);
				if (vector.length != this.embeddingClient.dimensions()) {
					throw new EmbeddingException("Embedding length does not match the configured dimensions.");
				}
				this.jdbcTemplate.update("""
						INSERT INTO promise_embeddings (promise_id, embedding, model, content_hash, updated_at)
						VALUES (?::char(36), ?::vector, ?, ?, CURRENT_TIMESTAMP(6))
						ON CONFLICT (promise_id) DO UPDATE
						SET embedding = EXCLUDED.embedding, model = EXCLUDED.model,
						    content_hash = EXCLUDED.content_hash, updated_at = CURRENT_TIMESTAMP(6)
						""", promise.id().toString(), literal(vector), this.embeddingClient.modelName(), hash);
			}
			catch (RuntimeException ex) {
				logger.warn("promiseId={} stage=embedding status=unavailable reason={}", promise.id(),
						ex.getClass().getSimpleName());
				if (stored != null) {
					this.jdbcTemplate.update("DELETE FROM promise_embeddings WHERE promise_id = ?",
							promise.id().toString());
				}
			}
		}
	}

	List<ScoredPromise> nearest(UUID companyId, String objective, int limit) {
		float[] vector = this.embeddingClient.embed(ObjectiveText.normalize(objective));
		if (vector.length != this.embeddingClient.dimensions()) {
			throw new EmbeddingException("Embedding length does not match the configured dimensions.");
		}
		String literal = literal(vector);
		return this.jdbcTemplate.query("""
				SELECT p.id, p.statement, p.category, p.project, p.segment, p.metric, p.timeframe,
				       (e.embedding <=> ?::vector) AS distance
				FROM promise_embeddings e
				JOIN promises p ON p.id = e.promise_id
				JOIN transcripts t ON t.id = p.transcript_id
				WHERE t.company_id = ?::char(36)
				ORDER BY e.embedding <=> ?::vector
				LIMIT ?
				""", (rs, row) -> new ScoredPromise(UUID.fromString(rs.getString("id").trim()), rs.getString("statement"),
						rs.getString("category"), rs.getString("project"), rs.getString("segment"),
						rs.getString("metric"), rs.getString("timeframe"), rs.getDouble("distance")),
				literal, companyId.toString(), literal, limit);
	}

	static String literal(float[] vector) {
		StringBuilder builder = new StringBuilder("[");
		for (int i = 0; i < vector.length; i++) {
			if (i > 0) {
				builder.append(',');
			}
			builder.append(Float.toString(vector[i]));
		}
		return builder.append(']').toString();
	}

	record PromiseText(UUID id, String statement) {
	}

	record ScoredPromise(UUID id, String statement, String category, String project, String segment, String metric,
			String timeframe, double distance) {
	}

}
