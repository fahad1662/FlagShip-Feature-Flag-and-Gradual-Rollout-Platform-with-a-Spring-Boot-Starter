package io.flagship.server.web;

import com.fasterxml.jackson.core.type.TypeReference;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Segment;
import io.flagship.core.model.Target;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.model.Variation;
import io.flagship.core.model.WeightedVariation;
import io.flagship.core.rules.Condition;
import io.flagship.core.rules.DescribingVisitor;
import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.ChangeStatus;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.domain.TargetType;
import io.flagship.server.repo.ChangeRequestRepository;
import io.flagship.server.security.ProjectAccess;
import io.flagship.server.service.ChangeService;
import io.flagship.server.service.EventIngestService;
import io.flagship.server.service.ExperimentService;
import io.flagship.server.service.FlagConfig;
import io.flagship.server.service.FlagService;
import io.flagship.server.service.HygieneService;
import io.flagship.server.service.InvalidChangeException;
import io.flagship.server.service.Json;
import io.flagship.server.service.ProjectService;
import io.flagship.server.service.SegmentService;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * FR10 admin web app, server-rendered MVC: controllers prepare the model, Thymeleaf views render it,
 * and every write goes through the same services (and change-control rules) as the REST API.
 */
@Controller
public class AdminWebController {
    private static final TypeReference<List<TargetingRule>> RULES = new TypeReference<>() {
    };
    private static final TypeReference<List<Variation>> VARIATIONS = new TypeReference<>() {
    };

    private final ProjectService projects;
    private final FlagService flags;
    private final SegmentService segments;
    private final ChangeService changes;
    private final ChangeRequestRepository changeRequests;
    private final ExperimentService experiments;
    private final HygieneService hygiene;
    private final EventIngestService events;
    private final ProjectAccess access;

    public AdminWebController(ProjectService projects, FlagService flags, SegmentService segments, ChangeService changes,
                              ChangeRequestRepository changeRequests, ExperimentService experiments,
                              HygieneService hygiene, EventIngestService events, ProjectAccess access) {
        this.projects = projects;
        this.flags = flags;
        this.segments = segments;
        this.changes = changes;
        this.changeRequests = changeRequests;
        this.experiments = experiments;
        this.hygiene = hygiene;
        this.events = events;
        this.access = access;
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("projects", projects.visibleProjects());
        model.addAttribute("systemAdmin", access.isSystemAdmin());
        return "projects";
    }

    @PostMapping("/projects")
    public String createProject(@RequestParam String key, @RequestParam String name,
                                @RequestParam(required = false) String description, RedirectAttributes ra) {
        return attempt(ra, "/", () -> {
            projects.create(key, name, description);
            ra.addFlashAttribute("message", "Project created with development, staging and production.");
            return "/p/" + key;
        });
    }

    // ------------------------------------------------------------ project

    @GetMapping("/p/{projectKey}")
    @Transactional(readOnly = true)
    public String project(@PathVariable String projectKey, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        addProjectModel(model, p);
        model.addAttribute("flags", flags.list(projectKey, false));
        model.addAttribute("segments", segments.list(projectKey));
        model.addAttribute("members", projects.members(projectKey));
        model.addAttribute("roles", ProjectRole.values());
        model.addAttribute("pendingCount", changeRequests.countByProjectAndStatus(p, ChangeStatus.PENDING_APPROVAL));
        return "project";
    }

    @PostMapping("/p/{projectKey}/members")
    public String setMember(@PathVariable String projectKey, @RequestParam String username, @RequestParam String role,
                            RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey, () -> {
            if ("REMOVE".equals(role)) {
                projects.removeMember(projectKey, username);
            } else {
                projects.setMember(projectKey, username, ProjectRole.valueOf(role));
            }
            ra.addFlashAttribute("message", "Members updated.");
            return "/p/" + projectKey + "#members";
        });
    }

    @PostMapping("/p/{projectKey}/environments")
    public String addEnvironment(@PathVariable String projectKey, @RequestParam String key, @RequestParam String name,
                                 @RequestParam(defaultValue = "false") boolean requireApproval, RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey, () -> {
            projects.addEnvironment(projectKey, key, name, requireApproval);
            return "/p/" + projectKey + "#environments";
        });
    }

    @PostMapping("/p/{projectKey}/environments/{envKey}")
    public String updateEnvironment(@PathVariable String projectKey, @PathVariable String envKey,
                                    @RequestParam(required = false) String action,
                                    @RequestParam(defaultValue = "false") boolean requireApproval, RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey, () -> {
            if ("rotate".equals(action)) {
                projects.rotateSdkKey(projectKey, envKey);
                ra.addFlashAttribute("message", "New SDK key issued for " + envKey + ". Update your applications.");
            } else {
                projects.setRequireApproval(projectKey, envKey, requireApproval);
                ra.addFlashAttribute("message", "Environment " + envKey + " updated.");
            }
            return "/p/" + projectKey + "#environments";
        });
    }

    // ------------------------------------------------------------ flags

    @GetMapping("/p/{projectKey}/flags/new")
    public String newFlag(@PathVariable String projectKey, Model model) {
        access.require(projectKey, ProjectRole.EDITOR);
        addProjectModel(model, projects.get(projectKey));
        model.addAttribute("types", FlagType.values());
        return "flag-new";
    }

    @PostMapping("/p/{projectKey}/flags")
    public String createFlag(@PathVariable String projectKey, @RequestParam String key,
                             @RequestParam(required = false) String name,
                             @RequestParam(required = false) String description, @RequestParam FlagType type,
                             @RequestParam(required = false) String variationsJson,
                             @RequestParam(required = false) String owner, RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey + "/flags/new", () -> {
            List<Variation> variations = StringUtils.hasText(variationsJson) ? Json.read(variationsJson, VARIATIONS) : null;
            flags.create(projectKey, key.trim(), name, description, type, variations, owner);
            ra.addFlashAttribute("message", "Flag created. It serves its off variation everywhere until you change it.");
            return "/p/" + projectKey + "/flags/" + key.trim();
        });
    }

    @GetMapping("/p/{projectKey}/flags/{flagKey}")
    @Transactional(readOnly = true)
    public String flag(@PathVariable String projectKey, @PathVariable String flagKey,
                       @RequestParam(required = false) String env, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        addProjectModel(model, p);
        FlagService.FlagView view = flags.get(projectKey, flagKey);
        String envKey = env != null && view.environments().containsKey(env) ? env
                : view.environments().keySet().stream().reduce((a, b) -> b).orElseThrow();
        FlagService.EnvView ev = view.environments().get(envKey);
        model.addAttribute("view", view);
        model.addAttribute("envKey", envKey);
        model.addAttribute("ev", ev);
        model.addAttribute("form", ConfigForm.of(ev.config(), view.variations()));
        model.addAttribute("ruleDescriptions", ev.config().rules().stream()
                .map(r -> r.id() + ": IF " + DescribingVisitor.describe(r.condition()) + " THEN "
                        + (r.variation() != null ? "serve " + r.variation() : "split " + describeRollout(r.rollout())))
                .toList());
        model.addAttribute("versions", changes.history(p, ev.environment(), TargetType.FLAG_CONFIG, flagKey));
        model.addAttribute("goals", events.goalKeys(ev.environment()));
        model.addAttribute("variationsJson", Json.pretty(Json.write(view.variations())));
        if (!model.containsAttribute("previewUser")) {
            model.addAttribute("previewUser", "");
            model.addAttribute("previewAttrs", "{\"country\": \"BD\"}");
        }
        return "flag";
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/env/{envKey}/config")
    public String saveConfig(@PathVariable String projectKey, @PathVariable String flagKey, @PathVariable String envKey,
                             @RequestParam Map<String, String> params, RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/flags/" + flagKey + "?env=" + envKey;
        return attempt(ra, back, () -> {
            FlagService.FlagView view = flags.get(projectKey, flagKey);
            FlagConfig config = ConfigForm.parse(params, view.variations(), Json.read(blankTo(params.get("rulesJson"), "[]"), RULES));
            Instant when = parseLocal(params.get("scheduledAt"), params.get("tz"));
            ChangeRequest c = flags.updateConfig(projectKey, envKey, flagKey, config, "Update targeting",
                    params.get("reason"), when);
            ra.addFlashAttribute("message", describeOutcome(c));
            return back;
        });
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/env/{envKey}/kill")
    public String kill(@PathVariable String projectKey, @PathVariable String flagKey, @PathVariable String envKey,
                       @RequestParam(defaultValue = "true") boolean killed, @RequestParam String reason,
                       RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/flags/" + flagKey + "?env=" + envKey;
        return attempt(ra, back, () -> {
            ChangeRequest c = flags.setKilled(projectKey, envKey, flagKey, killed, reason);
            ra.addFlashAttribute("message", describeOutcome(c));
            return back;
        });
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/env/{envKey}/restore/{version}")
    public String restore(@PathVariable String projectKey, @PathVariable String flagKey, @PathVariable String envKey,
                          @PathVariable long version, @RequestParam(required = false) String reason,
                          RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/flags/" + flagKey + "?env=" + envKey;
        return attempt(ra, back, () -> {
            ChangeRequest c = flags.restore(projectKey, envKey, flagKey, version, reason);
            ra.addFlashAttribute("message", describeOutcome(c));
            return back;
        });
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/env/{envKey}/preview")
    public String preview(@PathVariable String projectKey, @PathVariable String flagKey, @PathVariable String envKey,
                          @RequestParam String userKey, @RequestParam(required = false) String attributes,
                          RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/flags/" + flagKey + "?env=" + envKey + "#preview";
        ra.addFlashAttribute("previewUser", userKey);
        ra.addFlashAttribute("previewAttrs", attributes);
        return attempt(ra, back, () -> {
            Map<String, Object> attrs = StringUtils.hasText(attributes)
                    ? Json.read(attributes, new TypeReference<Map<String, Object>>() {
            }) : Map.of();
            ra.addFlashAttribute("previewResult", flags.preview(projectKey, envKey, flagKey,
                    EvaluationContext.builder(StringUtils.hasText(userKey) ? userKey : null).attributes(attrs).build()));
            return back;
        });
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/definition")
    public String saveDefinition(@PathVariable String projectKey, @PathVariable String flagKey,
                                 @RequestParam String name, @RequestParam(required = false) String description,
                                 @RequestParam(required = false) String owner,
                                 @RequestParam(required = false) String variationsJson, RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/flags/" + flagKey;
        return attempt(ra, back, () -> {
            List<Variation> vs = StringUtils.hasText(variationsJson) ? Json.read(variationsJson, VARIATIONS) : null;
            flags.updateDefinition(projectKey, flagKey, name, description, owner, vs);
            ra.addFlashAttribute("message", "Flag details saved.");
            return back;
        });
    }

    @PostMapping("/p/{projectKey}/flags/{flagKey}/archive")
    public String archive(@PathVariable String projectKey, @PathVariable String flagKey, RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey + "/flags/" + flagKey, () -> {
            flags.setArchived(projectKey, flagKey, true);
            ra.addFlashAttribute("message", "Flag " + flagKey + " archived; clients now use their code defaults.");
            return "/p/" + projectKey;
        });
    }

    @GetMapping("/p/{projectKey}/flags/{flagKey}/env/{envKey}/experiment")
    public String experiment(@PathVariable String projectKey, @PathVariable String flagKey, @PathVariable String envKey,
                             @RequestParam(required = false) String goal, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        addProjectModel(model, p);
        model.addAttribute("flagKey", flagKey);
        model.addAttribute("envKey", envKey);
        List<String> goals = events.goalKeys(projects.environment(p, envKey));
        model.addAttribute("goals", goals);
        String g = StringUtils.hasText(goal) ? goal : goals.isEmpty() ? null : goals.getFirst();
        model.addAttribute("goal", g);
        if (g != null) {
            model.addAttribute("report", experiments.report(projectKey, envKey, flagKey, g));
        }
        return "experiment";
    }

    // ------------------------------------------------------------ segments

    @GetMapping("/p/{projectKey}/segments/new")
    public String newSegment(@PathVariable String projectKey, Model model) {
        access.require(projectKey, ProjectRole.EDITOR);
        addProjectModel(model, projects.get(projectKey));
        model.addAttribute("isNew", true);
        model.addAttribute("segmentJson", Json.pretty("""
                {"key":"my-segment","name":"My segment","description":"","included":[],"excluded":[],
                 "condition":{"type":"attribute","attribute":"country","operator":"in","values":["BD"]}}"""));
        return "segment";
    }

    @GetMapping("/p/{projectKey}/segments/{segmentKey}")
    public String segment(@PathVariable String projectKey, @PathVariable String segmentKey, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        addProjectModel(model, p);
        SegmentService.SegmentView v = segments.get(projectKey, segmentKey);
        model.addAttribute("isNew", false);
        model.addAttribute("segmentView", v);
        model.addAttribute("segmentJson", Json.pretty(v.entity().getDefinitionJson()));
        model.addAttribute("versions", changes.history(p, null, TargetType.SEGMENT, segmentKey));
        return "segment";
    }

    @PostMapping("/p/{projectKey}/segments")
    public String saveSegment(@PathVariable String projectKey, @RequestParam String segmentJson,
                              @RequestParam String reason, @RequestParam(defaultValue = "false") boolean isNew,
                              RedirectAttributes ra) {
        return attempt(ra, "/p/" + projectKey + (isNew ? "/segments/new" : ""), () -> {
            Segment s = Json.read(segmentJson, Segment.class);
            ChangeRequest c = isNew ? segments.create(projectKey, s, reason) : segments.update(projectKey, s, reason);
            ra.addFlashAttribute("message", c == null ? "Segment created." : describeOutcome(c));
            return "/p/" + projectKey + "/segments/" + s.key();
        });
    }

    // ------------------------------------------------------------ change requests

    @GetMapping("/p/{projectKey}/changes")
    @Transactional(readOnly = true)
    public String changes(@PathVariable String projectKey, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        addProjectModel(model, p);
        model.addAttribute("open", changeRequests.findByProjectAndStatusInOrderByCreatedAtDesc(p,
                EnumSet.of(ChangeStatus.PENDING_APPROVAL, ChangeStatus.SCHEDULED)));
        model.addAttribute("recent", changeRequests.findTop50ByProjectOrderByCreatedAtDesc(p));
        model.addAttribute("me", ProjectAccess.currentUsername());
        model.addAttribute("canApprove", access.has(projectKey, ProjectRole.APPROVER));
        return "changes";
    }

    @PostMapping("/changes/{id}/{action}")
    public String review(@PathVariable Long id, @PathVariable String action,
                         @RequestParam(required = false) String comment, @RequestParam String projectKey,
                         RedirectAttributes ra) {
        String back = "/p/" + projectKey + "/changes";
        return attempt(ra, back, () -> {
            ChangeRequest c = switch (action) {
                case "approve" -> changes.approve(id, comment);
                case "reject" -> changes.reject(id, comment);
                case "cancel" -> changes.cancel(id);
                case "rollback" -> changes.rollback(id, comment);
                default -> throw new InvalidChangeException("unknown action " + action);
            };
            ra.addFlashAttribute("message", "Change #" + c.getId() + ": " + c.getStatus().name().toLowerCase().replace('_', ' ') + ".");
            return back;
        });
    }

    // ------------------------------------------------------------ hygiene

    @GetMapping("/p/{projectKey}/stale")
    public String stale(@PathVariable String projectKey, Model model) {
        access.require(projectKey, ProjectRole.VIEWER);
        addProjectModel(model, projects.get(projectKey));
        model.addAttribute("stale", hygiene.staleFlags(projectKey));
        return "stale";
    }

    // ------------------------------------------------------------ helpers

    private void addProjectModel(Model model, Project p) {
        model.addAttribute("project", p);
        model.addAttribute("environments", projects.environments(p));
        model.addAttribute("role", access.roleOf(p.getKey()).orElse(null));
        model.addAttribute("canEdit", access.has(p.getKey(), ProjectRole.EDITOR));
        model.addAttribute("isAdmin", access.has(p.getKey(), ProjectRole.ADMIN));
    }

    /** Runs a write; on validation errors returns to {@code back} with the errors shown. */
    private String attempt(RedirectAttributes ra, String back, Supplier<String> action) {
        try {
            return "redirect:" + action.get();
        } catch (InvalidChangeException e) {
            ra.addFlashAttribute("errors", e.getErrors());
        } catch (org.springframework.security.access.AccessDeniedException e) {
            ra.addFlashAttribute("errors", List.of("Not allowed: " + e.getMessage()));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errors", List.of(String.valueOf(e.getMessage())));
        }
        return "redirect:" + back;
    }

    static String describeOutcome(ChangeRequest c) {
        return switch (c.getStatus()) {
            case APPLIED -> "Applied. Connected applications receive it within seconds.";
            case PENDING_APPROVAL -> "Change #" + c.getId() + " is waiting for approval by a second person"
                    + (c.getScheduledAt() != null ? ", then runs at " + c.getScheduledAt() : "") + ".";
            case SCHEDULED -> "Change #" + c.getId() + " is scheduled for " + c.getScheduledAt() + " (UTC).";
            case CONFLICT -> "Someone changed this in the meantime; reload and try again.";
            default -> "Change #" + c.getId() + ": " + c.getStatus();
        };
    }

    static String describeRollout(Rollout r) {
        if (r == null) {
            return "-";
        }
        List<String> parts = new ArrayList<>();
        for (WeightedVariation w : r.weights()) {
            parts.add(w.variation() + " " + (w.weight() / 1000.0) + "%");
        }
        return String.join(", ", parts);
    }

    private static String blankTo(String s, String fallback) {
        return StringUtils.hasText(s) ? s : fallback;
    }

    private static Instant parseLocal(String local, String tz) {
        if (!StringUtils.hasText(local)) {
            return null;
        }
        ZoneId zone;
        try {
            zone = StringUtils.hasText(tz) ? ZoneId.of(tz) : ZoneId.of("UTC");
        } catch (RuntimeException e) {
            zone = ZoneId.of("UTC");
        }
        return LocalDateTime.parse(local).atZone(zone).toInstant();
    }

    /** Form model for the targeting editor. Rules are edited as JSON; everything else as fields. */
    public record ConfigForm(boolean killed, String offVariation, String defaultVariation, Map<String, String> targets,
                             boolean rolloutEnabled, Map<String, String> weights, String bucketBy, String rulesJson,
                             String salt) {

        static ConfigForm of(FlagConfig c, List<Variation> variations) {
            Map<String, String> targets = new LinkedHashMap<>();
            Map<String, String> weights = new LinkedHashMap<>();
            for (Variation v : variations) {
                targets.put(v.key(), "");
                weights.put(v.key(), "0");
            }
            for (Target t : c.targets()) {
                targets.put(t.variation(), String.join(", ", t.userKeys().stream().sorted().toList()));
            }
            if (c.rollout() != null) {
                for (WeightedVariation w : c.rollout().weights()) {
                    weights.put(w.variation(), trim(w.weight() / 1000.0));
                }
            }
            return new ConfigForm(c.killed(), c.offVariation(), c.defaultVariation(), targets, c.rollout() != null,
                    weights, c.rollout() == null ? null : c.rollout().bucketBy(),
                    Json.pretty(Json.write(c.rules())), c.salt());
        }

        static FlagConfig parse(Map<String, String> p, List<Variation> variations, List<TargetingRule> rules) {
            List<Target> targets = new ArrayList<>();
            List<WeightedVariation> weights = new ArrayList<>();
            int total = 0;
            for (Variation v : variations) {
                String users = p.getOrDefault("target_" + v.key(), "");
                Set<String> keys = new LinkedHashSet<>();
                Arrays.stream(users.split("[,\\s]+")).map(String::trim).filter(s -> !s.isEmpty()).forEach(keys::add);
                if (!keys.isEmpty()) {
                    targets.add(new Target(v.key(), keys));
                }
                String w = p.getOrDefault("weight_" + v.key(), "0").trim();
                int milli = (int) Math.round(Double.parseDouble(w.isEmpty() ? "0" : w) * 1000);
                total += milli;
                weights.add(new WeightedVariation(v.key(), milli));
            }
            Rollout rollout = null;
            if ("on".equals(p.get("rolloutEnabled")) || "true".equals(p.get("rolloutEnabled"))) {
                if (total != Rollout.TOTAL_WEIGHT) {
                    throw new InvalidChangeException("rollout percentages add up to " + total / 1000.0 + "%, not 100%");
                }
                rollout = new Rollout(weights, StringUtils.hasText(p.get("bucketBy")) ? p.get("bucketBy").trim() : null);
            }
            return new FlagConfig("on".equals(p.get("killed")) || "true".equals(p.get("killed")),
                    p.get("offVariation"), targets, rules, rollout, p.get("defaultVariation"),
                    StringUtils.hasText(p.get("salt")) ? p.get("salt").trim() : null);
        }

        private static String trim(double d) {
            return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
        }
    }

    /** Readable form of a rule condition, for templates. */
    public static String describe(Condition c) {
        return DescribingVisitor.describe(c);
    }
}
