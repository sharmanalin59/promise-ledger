package com.promiseledger;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import com.promiseledger.transcript.ContentHash;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DomainMigrationTests {

	private static final String DATABASE = "domain_migration";

	private static final String TRANSCRIPT = "We expect revenue growth of 15 percent.";

	@Autowired
	private PostgreSQLContainer postgres;

	@Test
	void mapsLegacyRowsAndReportsWhatWasNotStored() throws SQLException {
		recreateDatabase();
		String url = this.postgres.getJdbcUrl().replace("/" + this.postgres.getDatabaseName(), "/" + DATABASE);
		SingleConnectionDataSource dataSource = new SingleConnectionDataSource(url, this.postgres.getUsername(),
				this.postgres.getPassword(), true);
		try {
			Flyway.configure().dataSource(dataSource).target("6").load().migrate();
			JdbcTemplate jdbc = new JdbcTemplate(dataSource);
			jdbc.update("""
					INSERT INTO transcripts (id, company_id, fiscal_year, fiscal_quarter, text, created_at, updated_at)
					SELECT 't-quoted', id, 2026, 1, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
					FROM companies WHERE ticker = 'KPITTECH'
					""", TRANSCRIPT);
			jdbc.update("""
					INSERT INTO promises (id, transcript_id, statement, source_quote, importance, progress_percent,
					                      timeframe, status, created_at, updated_at)
					VALUES ('p-quoted', 't-quoted', 'Revenue will grow 15 percent.', 'revenue growth of 15 percent',
					        'HIGH', 40.00, 'next year', 'DELIVERED', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
					""");
			jdbc.update("""
					INSERT INTO promises (id, transcript_id, statement, importance, status, created_at, updated_at)
					VALUES ('p-empty', 't-quoted', 'Hiring will continue.', 'MEDIUM', 'OPEN',
					        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
					""");
			jdbc.update("""
					INSERT INTO evidence (id, promise_id, source_type, text, created_at, updated_at)
					VALUES ('e-quoted', 'p-quoted', 'EARNINGS_CALL', 'The call mentioned growth.',
					        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
					""");

			Flyway.configure().dataSource(dataSource).load().migrate();

			assertThat(jdbc.queryForObject("SELECT content_hash FROM transcripts WHERE id = 't-quoted'", String.class))
				.isEqualTo(ContentHash.sha256(TRANSCRIPT));
			assertThat(jdbc.queryForObject("SELECT ingestion_status FROM transcripts WHERE id = 't-quoted'",
					String.class)).isEqualTo("STORED");
			assertThat(jdbc.queryForObject("SELECT statement FROM promises WHERE id = 'p-quoted'", String.class))
				.isEqualTo("Revenue will grow 15 percent.");
			assertThat(jdbc.queryForObject("SELECT status FROM promises WHERE id = 'p-quoted'", String.class))
				.isEqualTo("DELIVERED");
			assertThat(jdbc.queryForObject("SELECT lifecycle_status FROM promises WHERE id = 'p-quoted'", String.class))
				.isEqualTo("OPEN");
			assertThat(jdbc.queryForObject("SELECT deadline IS NULL AND origin_date IS NULL FROM promises WHERE id = 'p-quoted'",
					Boolean.class)).isTrue();
			assertThat(jdbc.queryForObject("SELECT exact_text FROM statement_references WHERE id = 'p-quoted'",
					String.class)).isEqualTo("revenue growth of 15 percent");
			assertThat(jdbc.queryForObject("SELECT speaker IS NULL AND source_location IS NULL FROM statement_references WHERE id = 'p-quoted'",
					Boolean.class)).isTrue();
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM statement_references WHERE id = 'p-empty'", Integer.class))
				.isZero();
			assertThat(jdbc.queryForObject(
					"SELECT COUNT(*) FROM promise_events WHERE promise_id = 'p-quoted' AND event_type = 'CREATED'",
					Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject(
					"SELECT previous_terms IS NULL FROM promise_events WHERE promise_id = 'p-quoted'", Boolean.class))
				.isTrue();
			assertThat(jdbc.queryForObject("SELECT new_terms FROM promise_events WHERE promise_id = 'p-quoted'",
					String.class)).contains("Revenue will grow 15 percent.");
			assertThat(jdbc.queryForObject(
					"SELECT COUNT(*) FROM promise_events WHERE promise_id = 'p-empty' AND event_type = 'CREATED'",
					Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject(
					"SELECT progress_percent FROM promise_progress WHERE promise_id = 'p-quoted'", BigDecimal.class))
				.isEqualByComparingTo("40.00");
			assertThat(jdbc.queryForObject(
					"SELECT COUNT(*) FROM promise_progress WHERE promise_id = 'p-empty'", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promise_progress_statements", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promise_assessments", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("SELECT text FROM evidence WHERE id = 'e-quoted'", String.class))
				.isEqualTo("The call mentioned growth.");

			List<String> quotedNotes = notes(jdbc, "p-quoted");
			assertThat(quotedNotes).anyMatch((note) -> note.contains("No promise assessment was created"));
			assertThat(quotedNotes).anyMatch((note) -> note.contains("deadline was left null"));
			assertThat(quotedNotes).anyMatch((note) -> note.contains("speaker and source location were left null"));
			assertThat(quotedNotes).anyMatch((note) -> note.contains("progress observation was created"));
			assertThat(quotedNotes).noneMatch((note) -> note.contains("source_quote was empty"));
			List<String> emptyNotes = notes(jdbc, "p-empty");
			assertThat(emptyNotes).anyMatch((note) -> note.contains("source_quote was empty"));
			assertThat(emptyNotes).anyMatch((note) -> note.contains("progress_percent was null"));
			assertThat(emptyNotes).noneMatch((note) -> note.contains("deadline was left null"));
			assertThat(notes(jdbc, "e-quoted")).anyMatch((note) -> note.contains("was not copied into a statement reference"));

			jdbc.execute("SELECT map_legacy_promises()");
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promise_events WHERE event_type = 'CREATED'",
					Integer.class)).isEqualTo(2);
		}
		finally {
			dataSource.destroy();
		}
	}

	private static List<String> notes(JdbcTemplate jdbc, String entityId) {
		return jdbc.queryForList("SELECT note FROM legacy_migration_notes WHERE entity_id = ?", String.class, entityId);
	}

	private void recreateDatabase() throws SQLException {
		try (Connection admin = DriverManager.getConnection(this.postgres.getJdbcUrl(), this.postgres.getUsername(),
				this.postgres.getPassword());
				Statement statement = admin.createStatement()) {
			try (ResultSet sessions = statement.executeQuery(
					"SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + DATABASE + "'")) {
				while (sessions.next()) {
					sessions.getBoolean(1);
				}
			}
			statement.execute("DROP DATABASE IF EXISTS " + DATABASE);
			statement.execute("CREATE DATABASE " + DATABASE);
		}
	}

}
