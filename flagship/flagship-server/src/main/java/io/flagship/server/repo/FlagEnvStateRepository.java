package io.flagship.server.repo;

import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEntity;
import io.flagship.server.domain.FlagEnvState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface FlagEnvStateRepository extends JpaRepository<FlagEnvState, Long> {
    Optional<FlagEnvState> findByFlagAndEnvironment(FlagEntity flag, Environment environment);

    @Query("select s from FlagEnvState s join fetch s.flag f where s.environment = ?1 and f.archived = false")
    List<FlagEnvState> findActiveByEnvironment(Environment environment);

    @Query("select s from FlagEnvState s join fetch s.environment where s.flag = ?1 order by s.environment.sortOrder")
    List<FlagEnvState> findByFlag(FlagEntity flag);

    @Query("select s from FlagEnvState s join fetch s.flag f where s.environment = ?1 and f.key in ?2")
    List<FlagEnvState> findByEnvironmentAndFlagKeys(Environment environment, java.util.Collection<String> keys);
}
