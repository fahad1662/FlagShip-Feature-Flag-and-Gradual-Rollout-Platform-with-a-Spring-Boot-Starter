package io.flagship.server.repo;

import io.flagship.server.domain.Exposure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ExposureRepository extends JpaRepository<Exposure, Long> {
    @Query("select e.userKey from Exposure e where e.environmentId = ?1 and e.flagKey = ?2 and e.userKey in ?3")
    List<String> existingUsers(Long environmentId, String flagKey, Collection<String> userKeys);
}
