package com.promiseledger;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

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
class MigrationTests {

	private static final String DATABASE = "migration_check";

	@Autowired
	private PostgreSQLContainer postgres;

	@Test
	void addingSourceQuotePreservesExistingPromises() throws SQLException {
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
		String url = this.postgres.getJdbcUrl().replace("/" + this.postgres.getDatabaseName(), "/" + DATABASE);
		SingleConnectionDataSource dataSource = new SingleConnectionDataSource(url, this.postgres.getUsername(),
				this.postgres.getPassword(), true);
		try {
			Flyway.configure().dataSource(dataSource).target("2").load().migrate();
			JdbcTemplate jdbc = new JdbcTemplate(dataSource);
			jdbc.update("""
					INSERT INTO transcripts (id, company_id, fiscal_year, fiscal_quarter, text, created_at, updated_at)
					SELECT 't-1', id, 2025, 4, 'Older transcript', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
					FROM companies WHERE ticker = 'KPITTECH'
					""");
			jdbc.update("""
					INSERT INTO promises (id, transcript_id, statement, importance, status, created_at, updated_at)
					VALUES ('p-1', 't-1', 'Margins will improve next year.', 'HIGH', 'DELIVERED',
					        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
					""");
			jdbc.update("""
					INSERT INTO evidence (id, promise_id, source_type, text, created_at, updated_at)
					VALUES ('e-1', 'p-1', 'FINANCIAL_STATEMENT', 'Q4 results show margin expansion.',
					        CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
					""");

			Flyway.configure().dataSource(dataSource).load().migrate();

			Map<String, Object> promise = jdbc.queryForMap("SELECT * FROM promises WHERE id = 'p-1'");
			assertThat(promise).containsEntry("statement", "Margins will improve next year.")
				.containsEntry("importance", "HIGH")
				.containsEntry("status", "DELIVERED")
				.containsEntry("source_quote", null);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evidence WHERE promise_id = 'p-1'", Integer.class))
				.isEqualTo(1);
			assertThat(jdbc.queryForObject("""
					SELECT is_nullable FROM information_schema.columns
					WHERE table_schema = current_schema() AND table_name = 'promises' AND column_name = 'source_quote'
					""", String.class)).isEqualTo("YES");
		}
		finally {
			dataSource.destroy();
		}
	}

}
