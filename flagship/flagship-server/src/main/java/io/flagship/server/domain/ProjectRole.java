package io.flagship.server.domain;

/** FR10: per-project roles, each including the rights of the ones before it. */
public enum ProjectRole {
    /** Read flags, history and reports. */
    VIEWER,
    /** Create flags and segments, propose and (outside approval environments) apply changes. */
    EDITOR,
    /** Everything an editor can do, plus approve other people's changes. */
    APPROVER,
    /** Everything, plus manage members and environments. */
    ADMIN;

    public boolean includes(ProjectRole other) {
        return ordinal() >= other.ordinal();
    }
}
