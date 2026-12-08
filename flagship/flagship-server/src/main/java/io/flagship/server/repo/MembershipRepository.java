package io.flagship.server.repo;

import io.flagship.server.domain.Membership;
import io.flagship.server.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {
    @Query("select m from Membership m where m.project.key = ?1 and m.user.username = ?2")
    Optional<Membership> find(String projectKey, String username);

    List<Membership> findByProjectOrderByUserUsername(Project project);

    @Query("select m from Membership m join fetch m.project where m.user.username = ?1")
    List<Membership> findByUsername(String username);
}
