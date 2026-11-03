package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.entity.UserGitHubInstallationEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserGitHubInstallationRepository extends JpaRepository<UserGitHubInstallationEntity, UUID> {
    List<UserGitHubInstallationEntity> findByUser(UserEntity user);
    List<UserGitHubInstallationEntity> findByUserId(UUID userId);
    List<UserGitHubInstallationEntity> findByUserIdAndStatus(UUID userId, String status);
    List<UserGitHubInstallationEntity> findByInstallationId(Long installationId);
    Optional<UserGitHubInstallationEntity> findByUserIdAndInstallationId(UUID userId, Long installationId);
    boolean existsByUserIdAndInstallationId(UUID userId, Long installationId);
    boolean existsByUserIdAndInstallationIdAndStatus(UUID userId, Long installationId, String status);
    void deleteByInstallationId(Long installationId);
    void deleteByUserIdAndInstallationId(UUID userId, Long installationId);
}
