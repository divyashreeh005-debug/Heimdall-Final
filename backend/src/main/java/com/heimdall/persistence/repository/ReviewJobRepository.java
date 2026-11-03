package com.heimdall.persistence.repository;

import com.heimdall.common.JobStatus;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ReviewJobRepository extends JpaRepository<ReviewJobEntity, UUID> {
    Optional<ReviewJobEntity> findByRepositoryAndPrNumberAndHeadSha(RepositoryEntity repository, Integer prNumber, String headSha);
    List<ReviewJobEntity> findByStatusOrderByCreatedAtAsc(JobStatus status);
    Page<ReviewJobEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<ReviewJobEntity> findTop50ByOrderByCreatedAtDesc();

    @Query("SELECT j FROM ReviewJobEntity j JOIN FETCH j.repository r WHERE r.active = true AND r.installationId IN :installationIds AND (j.requestedByUserId = :userId OR j.requestedByUserId IS NULL) ORDER BY j.createdAt DESC")
    List<ReviewJobEntity> findVisibleJobsForUser(@Param("userId") UUID userId, @Param("installationIds") List<Long> installationIds, Pageable pageable);


    @Query("SELECT j FROM ReviewJobEntity j JOIN FETCH j.repository WHERE j.id = :id")
    Optional<ReviewJobEntity> findByIdWithRepository(@Param("id") UUID id);

    @Query("SELECT j FROM ReviewJobEntity j JOIN FETCH j.repository LEFT JOIN FETCH j.pullRequest WHERE j.id = :id")
    Optional<ReviewJobEntity> findByIdWithDetails(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM ReviewJobEntity j WHERE j.id = :id")
    Optional<ReviewJobEntity> findByIdForUpdate(@Param("id") UUID id);
}
