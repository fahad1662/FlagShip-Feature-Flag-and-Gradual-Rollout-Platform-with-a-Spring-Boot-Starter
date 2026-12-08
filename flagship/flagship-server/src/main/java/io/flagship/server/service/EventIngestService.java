package io.flagship.server.service;

import io.flagship.core.events.EventBatch;
import io.flagship.core.events.ExposureEvent;
import io.flagship.core.events.GoalEvent;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Exposure;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.GoalHit;
import io.flagship.server.repo.ExposureRepository;
import io.flagship.server.repo.FlagEnvStateRepository;
import io.flagship.server.repo.GoalHitRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Stores what clients report: exposures and goals (FR8) and evaluation counts (FR9). */
@Service
public class EventIngestService {
    private static final int MAX_KEY_LENGTH = 200;

    private final ExposureRepository exposures;
    private final GoalHitRepository goals;
    private final FlagEnvStateRepository states;
    private final TransactionTemplate tx;
    private final Clock clock;

    public EventIngestService(ExposureRepository exposures, GoalHitRepository goals, FlagEnvStateRepository states,
                              TransactionTemplate tx, Clock clock) {
        this.exposures = exposures;
        this.goals = goals;
        this.states = states;
        this.tx = tx;
        this.clock = clock;
    }

    public void ingest(Environment env, EventBatch batch) {
        tx.executeWithoutResult(s -> recordUsage(env, batch.evaluations()));
        tx.executeWithoutResult(s -> recordGoals(env, batch.goals()));
        recordExposures(env, batch.exposures());
    }

    private void recordUsage(Environment env, Map<String, Long> counts) {
        if (counts.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        for (FlagEnvState s : states.findByEnvironmentAndFlagKeys(env, counts.keySet())) {
            s.setLastEvaluatedAt(now);
            s.setEvaluationCount(s.getEvaluationCount() + counts.getOrDefault(s.getFlag().getKey(), 0L));
        }
    }

    private void recordGoals(Environment env, List<GoalEvent> events) {
        List<GoalHit> hits = new ArrayList<>();
        for (GoalEvent g : events) {
            if (valid(g.goalKey()) && valid(g.userKey())) {
                hits.add(new GoalHit(env.getId(), g.goalKey(), g.userKey(), g.value(),
                        g.timestamp() == null ? clock.instant() : g.timestamp()));
            }
        }
        goals.saveAll(hits);
    }

    /** Keeps only the first exposure per user and flag; duplicates from other instances are ignored. */
    private void recordExposures(Environment env, List<ExposureEvent> events) {
        Map<String, List<ExposureEvent>> byFlag = events.stream()
                .filter(e -> valid(e.flagKey()) && valid(e.userKey()) && valid(e.variation()))
                .collect(Collectors.groupingBy(ExposureEvent::flagKey, LinkedHashMap::new, Collectors.toList()));
        byFlag.forEach((flagKey, list) -> {
            Map<String, ExposureEvent> firstPerUser = new LinkedHashMap<>();
            list.forEach(e -> firstPerUser.putIfAbsent(e.userKey(), e));
            try {
                tx.executeWithoutResult(s -> insertNew(env, flagKey, firstPerUser));
            } catch (DataIntegrityViolationException race) {
                // another instance's batch inserted some of the same users; retry one by one
                for (ExposureEvent e : firstPerUser.values()) {
                    try {
                        tx.executeWithoutResult(s -> insertNew(env, flagKey, Map.of(e.userKey(), e)));
                    } catch (DataIntegrityViolationException ignored) {
                        // already recorded
                    }
                }
            }
        });
    }

    private void insertNew(Environment env, String flagKey, Map<String, ExposureEvent> firstPerUser) {
        Set<String> existing = new HashSet<>();
        List<String> keys = new ArrayList<>(firstPerUser.keySet());
        for (int i = 0; i < keys.size(); i += 500) {
            existing.addAll(exposures.existingUsers(env.getId(), flagKey, keys.subList(i, Math.min(keys.size(), i + 500))));
        }
        List<Exposure> fresh = new ArrayList<>();
        firstPerUser.forEach((user, e) -> {
            if (!existing.contains(user)) {
                fresh.add(new Exposure(env.getId(), flagKey, e.variation(), user,
                        e.timestamp() == null ? clock.instant() : e.timestamp()));
            }
        });
        exposures.saveAllAndFlush(fresh);
    }

    private static boolean valid(String s) {
        return s != null && !s.isBlank() && s.length() <= MAX_KEY_LENGTH;
    }

    @Transactional(readOnly = true)
    public List<String> goalKeys(Environment env) {
        return goals.goalKeys(env.getId());
    }
}
