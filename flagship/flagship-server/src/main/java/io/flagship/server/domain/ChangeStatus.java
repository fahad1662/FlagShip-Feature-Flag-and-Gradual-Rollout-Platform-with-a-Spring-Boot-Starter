package io.flagship.server.domain;

public enum ChangeStatus {
    /** Waiting for a second person (FR7). */
    PENDING_APPROVAL,
    /** Approved or not needing approval, waiting for its scheduled time (FR7). */
    SCHEDULED,
    APPLIED,
    REJECTED,
    CANCELLED,
    /** The target changed after this request was made; it must be re-submitted. */
    CONFLICT
}
