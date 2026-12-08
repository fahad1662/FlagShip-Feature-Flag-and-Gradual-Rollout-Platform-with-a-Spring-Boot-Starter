package io.flagship.server.repo;

import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.ChangeStatus;
import io.flagship.server.domain.Project;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ChangeRequestRepository extends JpaRepository<ChangeRequest, Long> {
    @EntityGraph(attributePaths = {"project", "environment"})
    List<ChangeRequest> findByProjectAndStatusInOrderByCreatedAtDesc(Project project, Collection<ChangeStatus> statuses);

    @EntityGraph(attributePaths = {"project", "environment"})
    List<ChangeRequest> findTop50ByProjectOrderByCreatedAtDesc(Project project);

    @Query("select c.id from ChangeRequest c where c.status = io.flagship.server.domain.ChangeStatus.SCHEDULED and c.scheduledAt <= ?1 order by c.scheduledAt")
    List<Long> findDueIds(Instant now);

    long countByProjectAndStatus(Project project, ChangeStatus status);
}
