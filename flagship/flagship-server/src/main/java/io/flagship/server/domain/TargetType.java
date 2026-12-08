package io.flagship.server.domain;

/** What a change modifies. */
public enum TargetType {
    /** A flag's targeting in one environment. */
    FLAG_CONFIG,
    /** A project-wide segment. */
    SEGMENT
}
