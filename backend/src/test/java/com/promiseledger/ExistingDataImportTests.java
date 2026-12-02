package com.promiseledger;

import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.promiseledger.transcript.ContentHash;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ExistingDataImportTests {

	private static final String DATABASE = "import_check";

	@Autowired
	private PostgreSQLContainer postgres;

	@Test
	void importedMysqlRowsKeepRelationshipsAndPgvectorIsUsable() throws Exception {
		recreateDatabase();
		String url = this.postgres.getJdbcUrl().replace("/" + this.postgres.getDatabaseName(), "/" + DATABASE);
		SingleConnectionDataSource dataSource = new SingleConnectionDataSource(url, this.postgres.getUsername(),
				this.postgres.getPassword(), true);
		try {
			Flyway flyway = Flyway.configure().dataSource(dataSource).load();
			flyway.migrate();
			assertThat(flyway.info().applied()).hasSize(15);

			JdbcTemplate jdbc = new JdbcTemplate(dataSource);
			jdbc.execute(
					"TRUNCATE TABLE legacy_migration_notes, evidence, promises, transcripts, users, companies CASCADE");
			try (Connection connection = dataSource.getConnection()) {
				copy(connection, """
						COPY companies (id, name, ticker, created_at, updated_at)
						FROM STDIN WITH (FORMAT text)
						""", "/mysql-export/companies.tsv");
				copy(connection, """
						COPY users (id, username, password_hash, created_at, updated_at)
						FROM STDIN WITH (FORMAT text)
						""", "/mysql-export/users.tsv");
				copy(connection, """
						COPY transcripts (id, company_id, fiscal_year, fiscal_quarter, text, created_at, updated_at,
						                  extraction_status, extraction_error)
						FROM STDIN WITH (FORMAT text)
						""", "/mysql-export/transcripts.tsv");
				copy(connection, """
						COPY promises (id, transcript_id, statement, source_quote, category, importance,
						               progress_percent, timeframe, status, created_at, updated_at)
						FROM STDIN WITH (FORMAT text)
						""", "/mysql-export/promises.tsv");
				copy(connection, """
						COPY evidence (id, promise_id, source_type, text, confidence, created_at, updated_at)
						FROM STDIN WITH (FORMAT text)
						""", "/mysql-export/evidence.tsv");
			}

			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM companies", Integer.class)).isEqualTo(2);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transcripts", Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promises", Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evidence", Integer.class)).isEqualTo(1);
			assertThat(orphans(jdbc, """
					SELECT COUNT(*) FROM transcripts t
					LEFT JOIN companies c ON c.id = t.company_id
					WHERE c.id IS NULL
					""")).isZero();
			assertThat(orphans(jdbc, """
					SELECT COUNT(*) FROM promises p
					LEFT JOIN transcripts t ON t.id = p.transcript_id
					WHERE t.id IS NULL
					""")).isZero();
			assertThat(orphans(jdbc, """
					SELECT COUNT(*) FROM evidence e
					LEFT JOIN promises p ON p.id = e.promise_id
					WHERE p.id IS NULL
					""")).isZero();
			assertThat(jdbc.queryForObject("""
					SELECT COUNT(*) FROM (
					    SELECT ticker FROM companies GROUP BY ticker HAVING COUNT(*) > 1
					) duplicates
					""", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("SELECT text FROM transcripts WHERE id = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'",
					String.class)).isEqualTo("Line one.\nLine two.");
			assertThat(jdbc.queryForObject("""
					SELECT p.statement FROM promises p
					JOIN transcripts t ON t.id = p.transcript_id
					JOIN companies c ON c.id = t.company_id
					WHERE c.ticker = 'KPITTECH'
					""", String.class)).isEqualTo("Revenue will grow.");
			assertThat(jdbc.queryForObject("SELECT username FROM users", String.class)).isEqualTo("analyst");
			jdbc.update("UPDATE promises SET discovered_at = created_at");
			jdbc.execute("SELECT map_legacy_promises()");
			assertThat(jdbc.queryForObject("SELECT content_hash FROM transcripts", String.class))
				.isEqualTo(ContentHash.sha256("Line one.\nLine two."));
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promise_events WHERE event_type = 'CREATED'",
					Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("SELECT exact_text FROM statement_references", String.class))
				.isEqualTo("Line one.");
			assertThat(jdbc.queryForObject("SELECT deadline IS NULL FROM promises", Boolean.class)).isTrue();

			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector'", Integer.class))
				.isEqualTo(1);
			jdbc.execute("CREATE TABLE vector_probe (id INT PRIMARY KEY, embedding vector(3))");
			jdbc.execute(
					"CREATE INDEX vector_probe_embedding_hnsw ON vector_probe USING hnsw (embedding vector_l2_ops)");
			jdbc.update("INSERT INTO vector_probe (id, embedding) VALUES (1, '[0.1,0.2,0.3]')");
			assertThat(jdbc.queryForObject("SELECT embedding <-> '[0.1,0.2,0.3]'::vector FROM vector_probe",
					Double.class)).isEqualTo(0.0d);
			jdbc.execute("DROP TABLE vector_probe");
		}
		finally {
			dataSource.destroy();
		}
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

	private static void copy(Connection connection, String sql, String resource) throws Exception {
		PGConnection postgres = connection.unwrap(PGConnection.class);
		try (InputStream input = ExistingDataImportTests.class.getResourceAsStream(resource)) {
			assertThat(input).isNotNull();
			postgres.getCopyAPI().copyIn(sql, input);
		}
	}

	private static int orphans(JdbcTemplate jdbc, String sql) {
		Integer count = jdbc.queryForObject(sql, Integer.class);
		return count == null ? 0 : count;
	}

}
