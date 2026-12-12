package ru.feelo.calendar_integration_service.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.time.Instant;

public interface GoogleOAuthStateRepository extends JpaRepository<GoogleOAuthStateEntity, String> {
    void deleteByExpiresAtBefore(Instant instant);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from GoogleOAuthStateEntity s where s.state = :state")
    Optional<GoogleOAuthStateEntity> findByStateForUpdate(@Param("state") String state);
}
