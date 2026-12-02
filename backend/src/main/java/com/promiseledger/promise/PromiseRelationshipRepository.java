package com.promiseledger.promise;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromiseRelationshipRepository extends JpaRepository<PromiseRelationship, UUID> {

	boolean existsByFromPromise_IdAndToPromise_IdAndRelationshipType(UUID fromPromiseId, UUID toPromiseId,
			String relationshipType);

	List<PromiseRelationship> findByFromPromise_Id(UUID promiseId);

	List<PromiseRelationship> findByToPromise_Id(UUID promiseId);

	@Query("""
			SELECT relationship FROM PromiseRelationship relationship
			WHERE relationship.fromPromise.id = :promiseId OR relationship.toPromise.id = :promiseId
			""")
	List<PromiseRelationship> findByPromiseId(@Param("promiseId") UUID promiseId);

}
