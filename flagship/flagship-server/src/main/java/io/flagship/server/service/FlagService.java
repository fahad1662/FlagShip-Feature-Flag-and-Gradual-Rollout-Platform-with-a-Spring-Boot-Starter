package io.flagship.server.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.eval.FlagValidator;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Snapshot;
import io.flagship.core.model.Variation;
import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEntity;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.domain.SegmentEntity;
import io.flagship.server.domain.TargetType;
import io.flagship.server.repo.FlagEnvStateRepository;
import io.flagship.server.repo.FlagRepository;
import io.flagship.server.repo.SegmentRepository;
import io.flagship.server.security.ProjectAccess;
import io.flagship.server.service.command.CommandFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Flags: create, edit targeting (through change control), preview and consistency digests. */
@Service
public class FlagService {
    private final FlagRepository flags;
    private final FlagEnvStateRepository states;
    private final SegmentRepository segments;
    private final ProjectService projects;
    private final ChangeService changes;
    private final CommandFactory commands;
    private final SnapshotService snapshots;
    private final ProjectAccess access;
    private final FlagEvaluator evaluator = new FlagEvaluator();

    public FlagService(FlagRepository flags, FlagEnvStateRepository states, SegmentRepository segments,
                       ProjectService projects, ChangeService changes, CommandFactory commands,
                       SnapshotService snapshots, ProjectAccess access) {
        this.flags = flags;
        this.states = states;
        this.segments = segments;
        this.projects = projects;
        this.changes = changes;
        this.commands = commands;
        this.snapshots = snapshots;
        this.access = access;
    }

    /** A flag with its config in every environment, for list and detail views. */
    public record FlagView(FlagEntity flag, List<Variation> variations, Map<String, EnvView> environments) {
    }

    public record EnvView(Environment environment, FlagEnvState state, FlagConfig config) {
    }

    @Transactional(readOnly = true)
    public List<FlagView> list(String projectKey, boolean includeArchived) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        List<FlagEntity> list = includeArchived ? flags.findByProjectOrderByKey(p)
                : flags.findByProjectAndArchivedFalseOrderByKey(p);
        return list.stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public FlagView get(String projectKey, String flagKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        return view(entity(projectKey, flagKey));
    }

    private FlagView view(FlagEntity f) {
        Map<String, EnvView> envs = new LinkedHashMap<>();
        for (FlagEnvState s : states.findByFlag(f)) {
            envs.put(s.getEnvironment().getKey(),
                    new EnvView(s.getEnvironment(), s, Json.read(s.getConfigJson(), FlagConfig.class)));
        }
        return new FlagView(f, FlagMapper.variations(f), envs);
    }

    private FlagEntity entity(String projectKey, String flagKey) {
        return flags.findByProjectAndKey(projects.get(projectKey), flagKey)
                .orElseThrow(() -> new NotFoundException("flag " + flagKey + " not found"));
    }

    /** FR1: creates a flag with its variations; every environment starts serving the off/first variation. */
    @Transactional
    public FlagEntity create(String projectKey, String key, String name, String description, FlagType type,
                             List<Variation> variations, String owner) {
        access.require(projectKey, ProjectRole.EDITOR);
        String author = access.requireUsername();
        Project p = projects.get(projectKey);
        if (flags.findByProjectAndKey(p, key).isPresent()) {
            throw new InvalidChangeException("flag " + key + " already exists");
        }
        if (variations == null || variations.isEmpty()) {
            variations = defaultVariations(type);
        }
        FlagConfig initial = FlagConfig.initial(variations, type);
        List<String> errors = FlagValidator.validate(initial.toFlag(key, type, variations, 1), Set.of());
        if (!errors.isEmpty()) {
            throw new InvalidChangeException(errors);
        }
        FlagEntity f = flags.save(new FlagEntity(p, key, name, description, type, Json.write(variations),
                owner == null || owner.isBlank() ? author : owner));
        for (Environment env : projects.environments(p)) {
            String content = Json.write(initial);
            states.save(new FlagEnvState(f, env, content, author));
            env.bumpSnapshotVersion();
            changes.recordInitialVersion(p, env, TargetType.FLAG_CONFIG, key, content, author, "Flag created");
        }
        publishAll(p);
        return f;
    }

    /**
     * Edits name, description, owner and variations. Variation changes must keep every
     * environment's targeting valid (e.g. you cannot delete a variation that is still served).
     */
    @Transactional
    public FlagEntity updateDefinition(String projectKey, String flagKey, String name, String description,
                                       String owner, List<Variation> variations) {
        access.require(projectKey, ProjectRole.EDITOR);
        FlagEntity f = entity(projectKey, flagKey);
        if (variations != null && !variations.isEmpty()) {
            Set<String> segs = segmentKeys(f.getProject());
            List<String> errors = new ArrayList<>();
            for (FlagEnvState s : states.findByFlag(f)) {
                FlagConfig c = Json.read(s.getConfigJson(), FlagConfig.class);
                FlagValidator.validate(c.toFlag(f.getKey(), f.getType(), variations, s.getVersion()), segs)
                        .forEach(e -> errors.add(s.getEnvironment().getKey() + ": " + e));
            }
            if (!errors.isEmpty()) {
                throw new InvalidChangeException(errors);
            }
            f.setVariationsJson(Json.write(variations));
            states.findByFlag(f).forEach(s -> {
                s.setVersion(s.getVersion() + 1);
                s.getEnvironment().bumpSnapshotVersion();
            });
        }
        if (name != null) {
            f.setName(name);
        }
        if (description != null) {
            f.setDescription(description);
        }
        if (owner != null && !owner.isBlank()) {
            f.setOwner(owner);
        }
        publishAll(f.getProject());
        return f;
    }

    /** Archived flags disappear from snapshots; clients then get their code defaults. */
    @Transactional
    public void setArchived(String projectKey, String flagKey, boolean archived) {
        access.require(projectKey, ProjectRole.ADMIN);
        FlagEntity f = entity(projectKey, flagKey);
        f.setArchived(archived);
        projects.environments(f.getProject()).forEach(Environment::bumpSnapshotVersion);
        publishAll(f.getProject());
    }

    @Transactional(readOnly = true)
    public FlagConfig config(String projectKey, String envKey, String flagKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        FlagEnvState s = commands.state(p, projects.environment(p, envKey), flagKey);
        return Json.read(s.getConfigJson(), FlagConfig.class);
    }

    /** Submits a full new targeting config for one environment (FR7 rules apply). */
    @Transactional
    public ChangeRequest updateConfig(String projectKey, String envKey, String flagKey, FlagConfig config,
                                      String summary, String reason, Instant scheduledAt) {
        Project p = projects.get(projectKey);
        FlagEnvState s = commands.state(p, projects.environment(p, envKey), flagKey);
        return changes.submit(commands.flagConfig(s, config, summary == null ? "Update targeting" : summary),
                reason, scheduledAt);
    }

    /** FR2 kill switch. Turning it on is applied immediately even where approval is required. */
    @Transactional
    public ChangeRequest setKilled(String projectKey, String envKey, String flagKey, boolean killed, String reason) {
        Project p = projects.get(projectKey);
        FlagEnvState s = commands.state(p, projects.environment(p, envKey), flagKey);
        FlagConfig c = Json.read(s.getConfigJson(), FlagConfig.class);
        return changes.submit(commands.flagConfig(s, c.withKilled(killed), killed ? "Kill switch ON" : "Kill switch off"),
                reason, null);
    }

    /** Convenience for boolean ramps: {@code percent}% get {@code on}, the rest {@code off}. */
    @Transactional
    public ChangeRequest setRollout(String projectKey, String envKey, String flagKey, Rollout rollout, String reason,
                                    Instant scheduledAt) {
        Project p = projects.get(projectKey);
        FlagEnvState s = commands.state(p, projects.environment(p, envKey), flagKey);
        FlagConfig c = Json.read(s.getConfigJson(), FlagConfig.class);
        return changes.submit(commands.flagConfig(s, c.withRollout(rollout), "Rollout " + describe(rollout)),
                reason, scheduledAt);
    }

    /** FR7: restores an earlier version of one environment's targeting in one action. */
    @Transactional
    public ChangeRequest restore(String projectKey, String envKey, String flagKey, long version, String reason) {
        Project p = projects.get(projectKey);
        return changes.restore(p, projects.environment(p, envKey), TargetType.FLAG_CONFIG, flagKey, version, reason);
    }

    /** Evaluation preview with the same evaluator the clients use. */
    @Transactional(readOnly = true)
    public EvaluationResult preview(String projectKey, String envKey, String flagKey, EvaluationContext ctx) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        Snapshot s = snapshots.get(projects.environment(p, envKey).getId()).snapshot();
        return evaluator.evaluate(s, flagKey, ctx);
    }

    /** Result of evaluating many synthetic users; used to prove client/server agreement (QA4). */
    public record Digest(String flagKey, long snapshotVersion, int users, String sha256, Map<String, Integer> counts) {
    }

    /**
     * Evaluates users {@code prefix0 .. prefix(count-1)} and returns per-variation counts plus a SHA-256
     * over the sequence of served variations. A client computing the same digest locally proves both
     * sides agree for every single user.
     */
    @Transactional(readOnly = true)
    public Digest digest(String projectKey, String envKey, String flagKey, String prefix, int count) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        Snapshot s = snapshots.get(projects.environment(p, envKey).getId()).snapshot();
        return computeDigest(evaluator, s, flagKey, prefix, Math.min(count, 5_000_000));
    }

    public static Digest computeDigest(FlagEvaluator evaluator, Snapshot s, String flagKey, String prefix, int count) {
        Flag flag = s.flag(flagKey);
        if (flag == null) {
            throw new NotFoundException("flag " + flagKey + " not in snapshot");
        }
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        Map<String, Integer> counts = new TreeMap<>();
        for (int i = 0; i < count; i++) {
            EvaluationResult r = evaluator.evaluate(flag, EvaluationContext.of(prefix + i), s.segments());
            String v = String.valueOf(r.variation());
            counts.merge(v, 1, Integer::sum);
            sha.update(v.getBytes(StandardCharsets.UTF_8));
            sha.update((byte) '\n');
        }
        return new Digest(flagKey, s.version(), count, HexFormat.of().formatHex(sha.digest()), counts);
    }

    private Set<String> segmentKeys(Project p) {
        return segments.findByProjectOrderByKey(p).stream().map(SegmentEntity::getKey).collect(Collectors.toSet());
    }

    private void publishAll(Project p) {
        Set<Long> ids = new HashSet<>();
        projects.environments(p).forEach(e -> ids.add(e.getId()));
        changes.publish(new FlagsChangedEvent(ids));
    }

    static String describe(Rollout r) {
        if (r == null) {
            return "removed";
        }
        return r.weights().stream().map(w -> w.variation() + " " + (w.weight() / 1000.0) + "%")
                .collect(Collectors.joining(", "));
    }

    static List<Variation> defaultVariations(FlagType type) {
        var f = Json.mapper().getNodeFactory();
        return switch (type) {
            case BOOLEAN -> List.of(Variation.of("on", f.booleanNode(true)), Variation.of("off", f.booleanNode(false)));
            case STRING -> List.of(Variation.of("control", f.textNode("control")), Variation.of("treatment", f.textNode("treatment")));
            case NUMBER -> List.of(Variation.of("low", f.numberNode(0)), Variation.of("high", f.numberNode(1)));
            case JSON -> List.of(Variation.of("empty", f.objectNode()), Variation.of("custom", (JsonNode) f.objectNode().put("enabled", true)));
        };
    }
}
