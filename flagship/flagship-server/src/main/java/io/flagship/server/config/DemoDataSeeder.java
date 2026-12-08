package io.flagship.server.config;

import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Segment;
import io.flagship.core.model.Variation;
import io.flagship.core.operators.OperatorType;
import io.flagship.core.rules.Conditions;
import io.flagship.server.domain.AppUser;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Membership;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.repo.AppUserRepository;
import io.flagship.server.repo.EnvironmentRepository;
import io.flagship.server.repo.MembershipRepository;
import io.flagship.server.repo.ProjectRepository;
import io.flagship.server.service.FlagService;
import io.flagship.server.service.Json;
import io.flagship.server.service.SegmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;

/**
 * First-start demo data: four users (one per role), project {@code demo} with three environments
 * and fixed SDK keys so the sample app works without copying keys around.
 *
 * <pre>
 * admin / admin123     system admin
 * alice / alice123     editor
 * bob   / bob123       approver
 * victor/ victor123    viewer
 * </pre>
 */
@Component
@ConditionalOnProperty(prefix = "flagship", name = "seed-demo", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final AppUserRepository users;
    private final ProjectRepository projects;
    private final EnvironmentRepository environments;
    private final MembershipRepository memberships;
    private final FlagService flags;
    private final SegmentService segments;
    private final io.flagship.server.service.ChangeService changes;
    private final PasswordEncoder encoder;
    private final TransactionTemplate tx;

    public DemoDataSeeder(AppUserRepository users, ProjectRepository projects, EnvironmentRepository environments,
                          MembershipRepository memberships, FlagService flags, SegmentService segments,
                          io.flagship.server.service.ChangeService changes, PasswordEncoder encoder, TransactionTemplate tx) {
        this.users = users;
        this.projects = projects;
        this.environments = environments;
        this.memberships = memberships;
        this.flags = flags;
        this.segments = segments;
        this.changes = changes;
        this.encoder = encoder;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        log.info("Seeding demo data (users admin/alice/bob/victor, project 'demo')");
        tx.executeWithoutResult(s -> {
            AppUser admin = users.save(new AppUser("admin", encoder.encode("admin123"), "Admin", true));
            AppUser alice = users.save(new AppUser("alice", encoder.encode("alice123"), "Alice (editor)", false));
            AppUser bob = users.save(new AppUser("bob", encoder.encode("bob123"), "Bob (approver)", false));
            AppUser victor = users.save(new AppUser("victor", encoder.encode("victor123"), "Victor (viewer)", false));
            Project demo = projects.save(new Project("demo", "Demo shop", "Sample project created on first start"));
            environments.save(new Environment(demo, "development", "Development", "sdk-demo-development", false, 0));
            environments.save(new Environment(demo, "staging", "Staging", "sdk-demo-staging", false, 1));
            environments.save(new Environment(demo, "production", "Production", "sdk-demo-production", true, 2));
            memberships.save(new Membership(demo, admin, ProjectRole.ADMIN));
            memberships.save(new Membership(demo, alice, ProjectRole.EDITOR));
            memberships.save(new Membership(demo, bob, ProjectRole.APPROVER));
            memberships.save(new Membership(demo, victor, ProjectRole.VIEWER));
        });
        // Create flags as the admin so change control records an author.
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, AuthorityUtils.createAuthorityList("ROLE_USER")));
        try {
            var n = Json.mapper().getNodeFactory();
            var segmentChange = segments.create("demo", new Segment("beta-testers", "Beta testers", "Opted into early features",
                    Set.of("alice-customer"), Set.of(),
                    Conditions.attr("groups", OperatorType.CONTAINS, "beta")), "Demo data");
            if (segmentChange != null && segmentChange.getStatus() == io.flagship.server.domain.ChangeStatus.PENDING_APPROVAL) {
                // production requires a second person, so the demo approver signs off the seed segment
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "bob", null, AuthorityUtils.createAuthorityList("ROLE_USER")));
                changes.approve(segmentChange.getId(), "Demo data");
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "admin", null, AuthorityUtils.createAuthorityList("ROLE_USER")));
            }
            flags.create("demo", "new-checkout", "New checkout flow", "One-page checkout", FlagType.BOOLEAN,
                    null, "alice");
            for (String env : List.of("development", "staging")) {
                flags.setRollout("demo", env, "new-checkout", Rollout.percentage("on", "off", 100), "Demo data", null);
            }
            flags.create("demo", "banner-text", "Home banner text", null, FlagType.STRING,
                    List.of(Variation.of("default", n.textNode("Welcome!")),
                            Variation.of("sale", n.textNode("Winter sale: 20% off"))), "bob");
            flags.create("demo", "max-cart-items", "Max cart items", null, FlagType.NUMBER,
                    List.of(Variation.of("normal", n.numberNode(20)), Variation.of("large", n.numberNode(50))), "alice");
            flags.create("demo", "pricing-config", "Pricing config", null, FlagType.JSON,
                    List.of(Variation.of("v1", n.objectNode().put("currency", "BDT").put("tax", 0.15)),
                            Variation.of("v2", n.objectNode().put("currency", "BDT").put("tax", 0.15).put("discount", 0.05))),
                    "admin");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
