package io.flagship.server.repo;

import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EnvironmentRepository extends JpaRepository<Environment, Long> {
    List<Environment> findByProjectOrderBySortOrder(Project project);

    Optional<Environment> findByProjectAndKey(Project project, String key);

    @Query("select e from Environment e join fetch e.project where e.sdkKey = ?1")
    Optional<Environment> findBySdkKey(String sdkKey);
}
