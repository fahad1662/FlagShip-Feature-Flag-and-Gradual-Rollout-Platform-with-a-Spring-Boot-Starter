package io.flagship.server.repo;

import io.flagship.server.domain.GoalHit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface GoalHitRepository extends JpaRepository<GoalHit, Long> {
    @Query("select distinct g.goalKey from GoalHit g where g.environmentId = ?1 order by g.goalKey")
    List<String> goalKeys(Long environmentId);
}
