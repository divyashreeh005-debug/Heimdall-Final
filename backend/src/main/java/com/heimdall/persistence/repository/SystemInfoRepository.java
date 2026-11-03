package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.SystemInfoEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SystemInfoRepository extends JpaRepository<SystemInfoEntity, UUID> {
    Optional<SystemInfoEntity> findByKey(String key);
}
