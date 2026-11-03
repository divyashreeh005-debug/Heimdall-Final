package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.ContextFileEntryEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ContextFileEntryRepository extends JpaRepository<ContextFileEntryEntity, UUID> {
    List<ContextFileEntryEntity> findByContext_IdOrderByFilePathAsc(UUID contextId);
}
