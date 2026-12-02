package com.promiseledger;

import java.util.List;

import com.promiseledger.company.CompanyRepository;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PromiseLedgerApplicationTests {

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CompanyRepository companyRepository;

	@Test
	void flywayAppliesAllMigrations() {
		MigrationInfo[] applied = this.flyway.info().applied();

		assertThat(applied).extracting((info) -> info.getVersion().getVersion())
			.containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16");
		assertThat(applied).allSatisfy((info) -> assertThat(info.getState().isFailed()).isFalse());
	}

	@Test
	void schemaContainsTheMvpTables() {
		List<String> tables = this.jdbcTemplate.queryForList("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = current_schema()
				  AND table_type = 'BASE TABLE'
				  AND table_name <> 'flyway_schema_history'
				""", String.class);

		assertThat(tables).containsExactlyInAnyOrder("companies", "transcripts", "promises", "evidence", "users",
				"statement_references", "promise_events", "promise_event_statements", "promise_progress",
				"promise_progress_statements", "promise_assessments", "promise_assessment_statements",
				"company_developments", "company_development_updates", "company_development_update_statements",
				"promise_developments", "promise_development_supports", "promise_relationships",
				"promise_relationship_statements",
				"company_assessments", "legacy_migration_notes", "statement_reference_categories",
				"promise_embeddings", "promise_reconciliations", "development_reconciliations",
				"company_assessment_inputs", "analyst_feedback", "assessment_overrides", "reconciliation_runs",
				"reconciliation_run_scans", "extraction_runs");
	}

	@Test
	void seedsTheFiveMvpCompanies() {
		assertThat(this.companyRepository.findAll()).extracting("ticker")
			.containsExactlyInAnyOrder("KPITTECH", "COFORGE", "NEWGEN", "PERSISTENT", "LTIM");
	}

}
