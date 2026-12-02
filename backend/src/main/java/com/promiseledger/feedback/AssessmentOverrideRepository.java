package com.promiseledger.feedback;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssessmentOverrideRepository extends JpaRepository<AssessmentOverride, UUID> {

	@Query("""
			select override from AssessmentOverride override join fetch override.user
			where override.targetType = :targetType and override.targetId = :targetId
			order by override.createdAt asc
			""")
	List<AssessmentOverride> findForTarget(@Param("targetType") String targetType, @Param("targetId") UUID targetId);

}
