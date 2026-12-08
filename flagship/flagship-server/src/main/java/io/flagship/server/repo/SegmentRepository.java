package io.flagship.server.repo;

import io.flagship.server.domain.Project;
import io.flagship.server.domain.SegmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SegmentRepository extends JpaRepository<SegmentEntity, Long> {
    List<SegmentEntity> findByProjectOrderByKey(Project project);

    Optional<SegmentEntity> findByProjectAndKey(Project project, String key);
}
