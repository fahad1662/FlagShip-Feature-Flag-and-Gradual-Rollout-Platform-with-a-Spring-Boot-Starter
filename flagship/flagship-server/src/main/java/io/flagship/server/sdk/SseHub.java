package io.flagship.server.sdk;

import io.flagship.server.service.FlagsChangedEvent;
import io.flagship.server.service.SnapshotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * FR5: Server-Sent Events fan-out. Each connected client holds one {@link SseEmitter}; when a change
 * commits, the new snapshot is serialized once and written to every subscriber of the environment,
 * each write on its own virtual thread so one slow client cannot delay the others.
 */
@Component
public class SseHub {
    private static final Logger log = LoggerFactory.getLogger(SseHub.class);

    private final SnapshotService snapshots;
    private final Map<Long, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final ExecutorService fanOut = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicLong pushes = new AtomicLong();

    public SseHub(SnapshotService snapshots) {
        this.snapshots = snapshots;
    }

    public SseEmitter subscribe(Long environmentId) {
        SseEmitter emitter = new SseEmitter(0L); // no timeout; heartbeats keep proxies from closing it
        Set<SseEmitter> set = subscribers.computeIfAbsent(environmentId, k -> ConcurrentHashMap.newKeySet());
        set.add(emitter);
        Runnable remove = () -> set.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        // Send the current snapshot straight away so a (re)connecting client is never behind.
        SnapshotService.Cached current = snapshots.get(environmentId);
        send(emitter, set, current, "snapshot");
        return emitter;
    }

    /** Observer: runs after the change's transaction commits, so the snapshot read sees the change. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFlagsChanged(FlagsChangedEvent event) {
        for (Long envId : event.environmentIds()) {
            SnapshotService.Cached fresh = snapshots.rebuild(envId);
            Set<SseEmitter> set = subscribers.getOrDefault(envId, Set.of());
            log.debug("Pushing snapshot v{} of env {} to {} subscribers", fresh.snapshot().version(), envId, set.size());
            for (SseEmitter emitter : set) {
                fanOut.execute(() -> send(emitter, set, fresh, "snapshot"));
            }
        }
    }

    @Scheduled(fixedDelayString = "${flagship.sse.heartbeat:15s}")
    public void heartbeat() {
        subscribers.forEach((envId, set) -> {
            for (SseEmitter emitter : set) {
                fanOut.execute(() -> {
                    try {
                        synchronized (emitter) {
                            emitter.send(SseEmitter.event().comment("ping"));
                        }
                    } catch (IOException | IllegalStateException e) {
                        set.remove(emitter);
                    }
                });
            }
        });
    }

    private void send(SseEmitter emitter, Set<SseEmitter> set, SnapshotService.Cached snapshot, String name) {
        try {
            // emitters are not thread-safe; a heartbeat and a push may race
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(name).id(Long.toString(snapshot.snapshot().version()))
                        .data(snapshot.json(), MediaType.TEXT_PLAIN));
            }
            pushes.incrementAndGet();
        } catch (IOException | IllegalStateException e) {
            set.remove(emitter);
            emitter.completeWithError(e);
        }
    }

    public int subscriberCount(Long environmentId) {
        return subscribers.getOrDefault(environmentId, Set.of()).size();
    }

    public int totalSubscribers() {
        return subscribers.values().stream().mapToInt(Set::size).sum();
    }

    public long pushCount() {
        return pushes.get();
    }
}
