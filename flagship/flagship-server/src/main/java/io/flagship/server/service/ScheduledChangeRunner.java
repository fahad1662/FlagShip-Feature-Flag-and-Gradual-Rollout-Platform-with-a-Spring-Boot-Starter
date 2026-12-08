package io.flagship.server.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** FR7: applies scheduled changes when their time comes (checked every few seconds). */
@Component
public class ScheduledChangeRunner {
    private static final Logger log = LoggerFactory.getLogger(ScheduledChangeRunner.class);
    private final ChangeService changes;

    public ScheduledChangeRunner(ChangeService changes) {
        this.changes = changes;
    }

    @Scheduled(fixedDelayString = "${flagship.scheduler.interval:5s}")
    public void run() {
        try {
            changes.applyDue();
        } catch (RuntimeException e) {
            log.error("Applying scheduled changes failed", e);
        }
    }
}
