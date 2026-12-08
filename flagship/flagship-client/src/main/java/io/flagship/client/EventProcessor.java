package io.flagship.client;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.events.EventBatch;
import io.flagship.core.events.ExposureEvent;
import io.flagship.core.events.GoalEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * FR8/FR9: collects exposures, goals and per-flag evaluation counts in memory and sends them in
 * batches. Recording never blocks the caller: when the queue is full, events are dropped and counted.
 */
final class EventProcessor {
    private static final Logger log = LoggerFactory.getLogger(EventProcessor.class);
    private static final int DEDUPE_CAPACITY = 20_000;

    private final ServerApi api;
    private final int batchSize;
    private final String clientId;
    private final BlockingQueue<Object> queue;
    private final ConcurrentHashMap<String, LongAdder> evaluations = new ConcurrentHashMap<>();
    private final AtomicLong dropped = new AtomicLong();
    /** Same user, flag and variation is reported once per window, not on every call. */
    private final Map<String, Boolean> recentExposures = new LinkedHashMap<>(1024, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > DEDUPE_CAPACITY;
        }
    };

    EventProcessor(ServerApi api, int batchSize, int capacity, String clientId) {
        this.api = api;
        this.batchSize = batchSize;
        this.clientId = clientId;
        this.queue = new ArrayBlockingQueue<>(capacity);
    }

    void recordEvaluation(EvaluationResult result, EvaluationContext ctx) {
        if (result.reason() == io.flagship.core.eval.Reason.FLAG_NOT_FOUND) {
            return;
        }
        evaluations.computeIfAbsent(result.flagKey(), k -> new LongAdder()).increment();
        if (result.inExperiment() && ctx.key() != null) {
            String dedupeKey = result.flagKey() + '\u0000' + result.variation() + '\u0000' + ctx.key();
            boolean seen;
            synchronized (recentExposures) {
                seen = recentExposures.put(dedupeKey, Boolean.TRUE) != null;
            }
            if (!seen) {
                offer(new ExposureEvent(result.flagKey(), result.variation(), ctx.key(), result.flagVersion(), Instant.now()));
            }
        }
    }

    void recordGoal(String goalKey, EvaluationContext ctx, Double value) {
        if (ctx != null && ctx.key() != null) {
            offer(new GoalEvent(goalKey, ctx.key(), value, Instant.now()));
        }
    }

    private void offer(Object event) {
        if (!queue.offer(event)) {
            dropped.incrementAndGet();
        }
    }

    long droppedCount() {
        return dropped.get();
    }

    boolean shouldFlushEarly() {
        return queue.size() >= batchSize;
    }

    /** Sends everything queued so far. Called from the background scheduler, never from app threads. */
    void flush() {
        Map<String, Long> counts = new HashMap<>();
        evaluations.forEach((k, adder) -> {
            long n = adder.sumThenReset();
            if (n > 0) {
                counts.put(k, n);
            }
        });
        boolean first = true;
        while (first || !queue.isEmpty()) {
            List<Object> drained = new ArrayList<>(batchSize);
            queue.drainTo(drained, batchSize);
            List<ExposureEvent> exposures = new ArrayList<>();
            List<GoalEvent> goals = new ArrayList<>();
            for (Object o : drained) {
                if (o instanceof ExposureEvent e) {
                    exposures.add(e);
                } else if (o instanceof GoalEvent g) {
                    goals.add(g);
                }
            }
            EventBatch batch = new EventBatch(clientId, Instant.now(), exposures, goals, first ? counts : Map.of());
            first = false;
            if (batch.isEmpty()) {
                return;
            }
            try {
                api.postEvents(batch);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                dropped.addAndGet(drained.size());
                return;
            } catch (Exception e) {
                // Events are best effort; losing a batch during an outage must not hurt the app.
                dropped.addAndGet(drained.size());
                log.debug("FlagShip: could not send {} events: {}", drained.size(), e.getMessage());
                return;
            }
        }
    }
}
