package io.flagship.server.repo;

import io.flagship.server.domain.ChangeRecord;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.TargetType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ChangeRecordRepository extends JpaRepository<ChangeRecord, Long> {
    @Query("select r from ChangeRecord r where r.project = ?1 and r.targetType = ?2 and r.targetKey = ?3 "
            + "and ((?4 is null and r.environment is null) or r.environment = ?4) order by r.version desc")
    List<ChangeRecord> history(Project project, TargetType type, String key, Environment env);

    @Query("select r from ChangeRecord r where r.project = ?1 and r.targetType = ?2 and r.targetKey = ?3 "
            + "and ((?4 is null and r.environment is null) or r.environment = ?4) and r.version = ?5")
    Optional<ChangeRecord> findVersion(Project project, TargetType type, String key, Environment env, long version);
}
