package ru.feelo.calendar_integration_service.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface TaskCalendarEventRepository extends JpaRepository<TaskCalendarEventEntity, UUID> {
    Optional<TaskCalendarEventEntity> findByUserIdAndTaskId(UUID userId, UUID taskId);
    void deleteByUserIdAndTaskId(UUID userId, UUID taskId);
}
