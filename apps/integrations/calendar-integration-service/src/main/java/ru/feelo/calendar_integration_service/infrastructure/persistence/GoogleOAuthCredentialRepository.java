
package ru.feelo.calendar_integration_service.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface GoogleOAuthCredentialRepository
        extends JpaRepository<GoogleOAuthCredentialEntity, UUID> {

    Optional<GoogleOAuthCredentialEntity> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from GoogleOAuthCredentialEntity c where c.userId = :userId")
    Optional<GoogleOAuthCredentialEntity> findByUserIdForUpdate(@Param("userId") UUID userId);

    void deleteByUserId(UUID userId);
}
