package io.flagship.server.security;

import io.flagship.server.domain.ProjectRole;
import io.flagship.server.repo.AppUserRepository;
import io.flagship.server.repo.MembershipRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * FR10: answers "does the current user have at least role R in project P?". Used in
 * {@code @PreAuthorize("@access.has(#projectKey, 'EDITOR')")} on controllers and directly in services.
 */
@Component("access")
public class ProjectAccess {
    private final MembershipRepository memberships;
    private final AppUserRepository users;

    public ProjectAccess(MembershipRepository memberships, AppUserRepository users) {
        this.memberships = memberships;
        this.users = users;
    }

    public boolean has(String projectKey, String role) {
        return has(projectKey, ProjectRole.valueOf(role));
    }

    public boolean has(String projectKey, ProjectRole required) {
        return roleOf(projectKey).map(r -> r.includes(required)).orElse(false);
    }

    public void require(String projectKey, ProjectRole required) {
        if (!has(projectKey, required)) {
            throw new AccessDeniedException("requires " + required + " role in project " + projectKey);
        }
    }

    public Optional<ProjectRole> roleOf(String projectKey) {
        String username = currentUsername();
        if (username == null) {
            return Optional.empty();
        }
        if (isSystemAdmin()) {
            return Optional.of(ProjectRole.ADMIN);
        }
        return memberships.find(projectKey, username).map(m -> m.getRole());
    }

    public boolean isSystemAdmin() {
        String username = currentUsername();
        return username != null && users.findByUsername(username).map(u -> u.isSystemAdmin()).orElse(false);
    }

    public static String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return auth.getName();
    }

    public String requireUsername() {
        String u = currentUsername();
        if (u == null) {
            throw new AccessDeniedException("not signed in");
        }
        return u;
    }
}
