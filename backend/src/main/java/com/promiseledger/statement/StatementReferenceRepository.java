package com.promiseledger.statement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StatementReferenceRepository extends JpaRepository<StatementReference, UUID> {

	@Query("""
			SELECT reference FROM StatementReference reference
			WHERE reference.sourceDocument.id = :transcriptId
			  AND reference.quoteHash = :quoteHash
			  AND COALESCE(reference.sourceLocation, '') = :locationKey
			""")
	Optional<StatementReference> findByIdentity(@Param("transcriptId") UUID transcriptId,
			@Param("quoteHash") String quoteHash, @Param("locationKey") String locationKey);

	List<StatementReference> findBySourceDocument_Company_IdAndFiscalYearAndFiscalQuarter(UUID companyId, int fiscalYear,
			int fiscalQuarter);

	List<StatementReference> findBySourceDocument_Id(UUID transcriptId);

	@Query("""
			SELECT reference FROM StatementReference reference
			WHERE reference.sourceDocument.company.id = :companyId
			  AND (reference.fiscalYear > :fiscalYear
			    OR (reference.fiscalYear = :fiscalYear AND reference.fiscalQuarter > :fiscalQuarter))
			""")
	List<StatementReference> findLaterPeriods(@Param("companyId") UUID companyId, @Param("fiscalYear") int fiscalYear,
			@Param("fiscalQuarter") int fiscalQuarter);

}
