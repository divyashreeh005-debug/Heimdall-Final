package com.heimdall.persistence.repository;

import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FindingVerificationRepository extends JpaRepository<FindingVerificationEntity, UUID> {

    List<FindingVerificationEntity> findByJobId(UUID jobId);

    Optional<FindingVerificationEntity> findByFindingId(UUID findingId);

    List<FindingVerificationEntity> findByJobIdAndStatus(UUID jobId, VerificationStatus status);

    void deleteByJobId(UUID jobId);
}
