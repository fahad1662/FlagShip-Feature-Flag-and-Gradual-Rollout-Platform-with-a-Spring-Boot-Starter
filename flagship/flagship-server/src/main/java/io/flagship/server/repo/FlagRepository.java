package io.flagship.server.repo;

import io.flagship.server.domain.FlagEntity;
import io.flagship.server.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FlagRepository extends JpaRepository<FlagEntity, Long> {
    List<FlagEntity> findByProjectAndArchivedFalseOrderByKey(Project project);

    List<FlagEntity> findByProjectOrderByKey(Project project);

    Optional<FlagEntity> findByProjectAndKey(Project project, String key);
}
