package io.flagship.server.service;

import io.flagship.core.model.Flag;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.model.WeightedVariation;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.security.ProjectAccess;
import org.apache.commons.math3.distribution.ChiSquaredDistribution;
import org.apache.commons.math3.distribution.NormalDistribution;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FR8: conversion per variation, a sample-ratio-mismatch (SRM) check and a significance test.
 *
 * <ul>
 *   <li>Exposed users: distinct users the split assigned to a variation (first assignment counts).</li>
 *   <li>Converted users: exposed users with at least one goal event at or after their exposure.</li>
 *   <li>SRM: chi-square goodness of fit of exposed counts against the configured split weights; a
 *       p-value below 0.001 means the split is broken (bucketing bug, bots, dropped events) and the
 *       results should not be trusted.</li>
 *   <li>Significance: two-sided two-proportion z-test of each variation against the control, at
 *       α = 0.05, with a 95% confidence interval for the difference.</li>
 * </ul>
 * Frequentist only; Bayesian statistics are out of scope.
 */
@Service
public class ExperimentService {
    public static final double SRM_THRESHOLD = 0.001;
    public static final double ALPHA = 0.05;

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final SnapshotService snapshots;
    private final ProjectAccess access;

    public ExperimentService(JdbcTemplate jdbc, ProjectService projects, SnapshotService snapshots, ProjectAccess access) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.snapshots = snapshots;
        this.access = access;
    }

    public record VariationResult(String variation, boolean control, long exposed, long converted, double rate,
                                  Double expectedShare, Double observedShare, Double lift, Double zScore,
                                  Double pValue, Double ciLow, Double ciHigh, boolean significant) {
    }

    public record Report(String flagKey, String environment, String goal, String control, long totalExposed,
                         List<VariationResult> variations, Double srmChiSquare, Double srmPValue, boolean srmDetected,
                         String splitSource, List<String> notes) {
    }

    @Transactional(readOnly = true)
    public Report report(String projectKey, String envKey, String flagKey, String goalKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        Environment env = projects.environment(p, envKey);
        Flag flag = snapshots.get(env.getId()).snapshot().flag(flagKey);
        Map<String, long[]> counts = query(env.getId(), flagKey, goalKey);
        List<String> notes = new ArrayList<>();

        // Expected split: the flag-level rollout, else the first rule that uses a rollout.
        Map<String, Double> expected = new LinkedHashMap<>();
        String splitSource = "none";
        Rollout split = flag == null ? null : flag.rollout();
        if (split != null) {
            splitSource = "flag rollout";
        } else if (flag != null) {
            for (TargetingRule r : flag.rules()) {
                if (r.rollout() != null) {
                    split = r.rollout();
                    splitSource = "rule '" + r.id() + "' rollout";
                    break;
                }
            }
        }
        if (split != null) {
            for (WeightedVariation w : split.weights()) {
                if (w.weight() > 0) {
                    expected.merge(w.variation(), w.weight() / (double) Rollout.TOTAL_WEIGHT, Double::sum);
                }
            }
        } else {
            notes.add("The flag has no percentage split now, so the SRM check is skipped.");
        }
        for (String v : expected.keySet()) {
            counts.putIfAbsent(v, new long[2]);
        }

        String control = chooseControl(flag, counts, expected);
        long total = counts.values().stream().mapToLong(c -> c[0]).sum();
        long[] ctrl = counts.getOrDefault(control, new long[2]);
        double pc = ctrl[0] == 0 ? 0 : ctrl[1] / (double) ctrl[0];

        NormalDistribution normal = new NormalDistribution();
        List<VariationResult> rows = new ArrayList<>();
        for (Map.Entry<String, long[]> e : counts.entrySet()) {
            String v = e.getKey();
            long n = e.getValue()[0];
            long x = e.getValue()[1];
            double rate = n == 0 ? 0 : x / (double) n;
            Double expShare = expected.get(v);
            Double obsShare = total == 0 ? null : n / (double) total;
            if (v.equals(control)) {
                rows.add(new VariationResult(v, true, n, x, rate, expShare, obsShare, null, null, null, null, null, false));
                continue;
            }
            Double lift = null, z = null, pValue = null, lo = null, hi = null;
            boolean significant = false;
            if (n > 0 && ctrl[0] > 0) {
                lift = pc == 0 ? null : (rate - pc) / pc;
                double pooled = (x + ctrl[1]) / (double) (n + ctrl[0]);
                double se = Math.sqrt(pooled * (1 - pooled) * (1.0 / n + 1.0 / ctrl[0]));
                if (se > 0) {
                    z = (rate - pc) / se;
                    pValue = 2 * (1 - normal.cumulativeProbability(Math.abs(z)));
                    significant = pValue < ALPHA;
                }
                double seDiff = Math.sqrt(rate * (1 - rate) / n + pc * (1 - pc) / ctrl[0]);
                double zCrit = normal.inverseCumulativeProbability(1 - ALPHA / 2);
                lo = (rate - pc) - zCrit * seDiff;
                hi = (rate - pc) + zCrit * seDiff;
            }
            rows.add(new VariationResult(v, false, n, x, rate, expShare, obsShare, lift, z, pValue, lo, hi, significant));
        }

        Double chi = null, srmP = null;
        boolean srm = false;
        if (expected.size() >= 2 && total > 0) {
            double sum = 0;
            for (Map.Entry<String, Double> e : expected.entrySet()) {
                double exp = e.getValue() * total;
                long obs = counts.getOrDefault(e.getKey(), new long[2])[0];
                sum += (obs - exp) * (obs - exp) / exp;
            }
            chi = sum;
            srmP = 1 - new ChiSquaredDistribution(expected.size() - 1).cumulativeProbability(sum);
            srm = srmP < SRM_THRESHOLD;
            long unexpected = counts.entrySet().stream().filter(c -> !expected.containsKey(c.getKey()))
                    .mapToLong(c -> c.getValue()[0]).sum();
            if (unexpected > 0) {
                notes.add(unexpected + " exposures are for variations outside the current split (the split changed during the test).");
            }
        }
        if (total < 100) {
            notes.add("Fewer than 100 exposed users; results are not reliable yet.");
        }
        return new Report(flagKey, envKey, goalKey, control, total, rows, chi, srmP, srm, splitSource, notes);
    }

    private static String chooseControl(Flag flag, Map<String, long[]> counts, Map<String, Double> expected) {
        if (flag != null && flag.offVariation() != null
                && (expected.containsKey(flag.offVariation()) || counts.containsKey(flag.offVariation()))) {
            return flag.offVariation();
        }
        if (!expected.isEmpty()) {
            return expected.keySet().iterator().next();
        }
        return counts.isEmpty() ? null : counts.keySet().iterator().next();
    }

    /** variation -> [exposed users, converted users]. */
    private Map<String, long[]> query(Long envId, String flagKey, String goalKey) {
        Map<String, long[]> out = new LinkedHashMap<>();
        jdbc.query("""
                select e.variation,
                       count(*) as exposed,
                       sum(case when exists (select 1 from goal_hit g
                                             where g.environment_id = e.environment_id and g.user_key = e.user_key
                                               and g.goal_key = ? and g.occurred_at >= e.first_seen)
                                then 1 else 0 end) as converted
                from exposure e
                where e.environment_id = ? and e.flag_key = ?
                group by e.variation
                order by e.variation
                """, rs -> {
            out.put(rs.getString(1), new long[]{rs.getLong(2), rs.getLong(3)});
        }, goalKey, envId, flagKey);
        return out;
    }
}
