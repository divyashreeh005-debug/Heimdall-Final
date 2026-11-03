package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.VerificationAuditLogEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VerificationAuditLogRepository extends JpaRepository<VerificationAuditLogEntity, UUID> {

    List<VerificationAuditLogEntity> findByFindingIdOrderByRecordedAtDesc(UUID findingId);

    List<VerificationAuditLogEntity> findByJobIdOrderByRecordedAtDesc(UUID jobId);
}
