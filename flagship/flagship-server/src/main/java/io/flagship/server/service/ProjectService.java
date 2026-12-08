package io.flagship.server.service;

import io.flagship.server.domain.AppUser;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Membership;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.repo.AppUserRepository;
import io.flagship.server.repo.EnvironmentRepository;
import io.flagship.server.repo.MembershipRepository;
import io.flagship.server.repo.ProjectRepository;
import io.flagship.server.security.ProjectAccess;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/** Projects, environments and members (FR1, FR10). */
@Service
@Transactional
public class ProjectService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ProjectRepository projects;
    private final EnvironmentRepository environments;
    private final MembershipRepository memberships;
    private final AppUserRepository users;
    private final ProjectAccess access;

    public ProjectService(ProjectRepository projects, EnvironmentRepository environments,
                          MembershipRepository memberships, AppUserRepository users, ProjectAccess access) {
        this.projects = projects;
        this.environments = environments;
        this.memberships = memberships;
        this.users = users;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public Project get(String key) {
        return projects.findByKey(key).orElseThrow(() -> new NotFoundException("project " + key + " not found"));
    }

    @Transactional(readOnly = true)
    public Environment environment(Project project, String envKey) {
        return environments.findByProjectAndKey(project, envKey)
                .orElseThrow(() -> new NotFoundException("environment " + envKey + " not found"));
    }

    @Transactional(readOnly = true)
    public List<Environment> environments(Project project) {
        return environments.findByProjectOrderBySortOrder(project);
    }

    /** Projects the current user can see: all for system admins, otherwise those with a membership. */
    @Transactional(readOnly = true)
    public List<Project> visibleProjects() {
        if (access.isSystemAdmin()) {
            return projects.findAll().stream().sorted((a, b) -> a.getKey().compareTo(b.getKey())).toList();
        }
        String user = ProjectAccess.currentUsername();
        return memberships.findByUsername(user).stream().map(Membership::getProject)
                .sorted((a, b) -> a.getKey().compareTo(b.getKey())).toList();
    }

    /** Creates a project with development, staging and production (approval required) environments. */
    public Project create(String key, String name, String description) {
        if (!access.isSystemAdmin()) {
            throw new AccessDeniedException("only system administrators can create projects");
        }
        if (key == null || !key.matches("[a-z0-9][a-z0-9-]{1,49}")) {
            throw new InvalidChangeException("project key must be 2-50 lowercase letters, digits or '-'");
        }
        if (projects.findByKey(key).isPresent()) {
            throw new InvalidChangeException("project " + key + " already exists");
        }
        Project p = projects.save(new Project(key, name == null || name.isBlank() ? key : name, description));
        environments.save(new Environment(p, "development", "Development", newSdkKey(key, "development"), false, 0));
        environments.save(new Environment(p, "staging", "Staging", newSdkKey(key, "staging"), false, 1));
        environments.save(new Environment(p, "production", "Production", newSdkKey(key, "production"), true, 2));
        users.findByUsername(access.requireUsername())
                .ifPresent(u -> memberships.save(new Membership(p, u, ProjectRole.ADMIN)));
        return p;
    }

    public Environment addEnvironment(String projectKey, String envKey, String name, boolean requireApproval) {
        access.require(projectKey, ProjectRole.ADMIN);
        Project p = get(projectKey);
        if (envKey == null || !envKey.matches("[a-z0-9][a-z0-9-]{1,49}")) {
            throw new InvalidChangeException("environment key must be 2-50 lowercase letters, digits or '-'");
        }
        int order = environments(p).size();
        return environments.save(new Environment(p, envKey, name == null || name.isBlank() ? envKey : name,
                newSdkKey(projectKey, envKey), requireApproval, order));
    }

    public void setRequireApproval(String projectKey, String envKey, boolean value) {
        access.require(projectKey, ProjectRole.ADMIN);
        environment(get(projectKey), envKey).setRequireApproval(value);
    }

    /** Issues a new SDK key; clients with the old key stop receiving updates (but keep their snapshot). */
    public Environment rotateSdkKey(String projectKey, String envKey) {
        access.require(projectKey, ProjectRole.ADMIN);
        Environment env = environment(get(projectKey), envKey);
        env.setSdkKey(newSdkKey(projectKey, envKey));
        return env;
    }

    @Transactional(readOnly = true)
    public List<Membership> members(String projectKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        return memberships.findByProjectOrderByUserUsername(get(projectKey));
    }

    public Membership setMember(String projectKey, String username, ProjectRole role) {
        access.require(projectKey, ProjectRole.ADMIN);
        Project p = get(projectKey);
        AppUser user = users.findByUsername(username)
                .orElseThrow(() -> new NotFoundException("user " + username + " not found"));
        Membership m = memberships.find(projectKey, username).orElse(null);
        if (m == null) {
            return memberships.save(new Membership(p, user, role));
        }
        m.setRole(role);
        return m;
    }

    public void removeMember(String projectKey, String username) {
        access.require(projectKey, ProjectRole.ADMIN);
        memberships.find(projectKey, username).ifPresent(memberships::delete);
    }

    static String newSdkKey(String project, String env) {
        byte[] b = new byte[12];
        RANDOM.nextBytes(b);
        return "sdk-" + project + "-" + env + "-" + HexFormat.of().formatHex(b);
    }
}
