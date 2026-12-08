package io.flagship.server.service.command;

import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.TargetType;

import java.util.List;

/**
 * Command pattern (FR7): a change to one target, captured as before/after content so it can be
 * queued for approval, scheduled, applied later, and undone with {@link #inverse()}.
 */
public interface ChangeCommand {
    Project project();

    /** Null for project-wide targets. */
    Environment environment();

    TargetType targetType();

    String targetKey();

    /** Content of the target right now (compact JSON). */
    String currentContent();

    /** Content after the change (compact JSON). */
    String newContent();

    String summary();

    /** Problems that would make clients receive a broken configuration. */
    List<String> validate();

    /** Writes {@link #newContent()} to the target and returns its new version. */
    long execute(String actor);

    /** The command that undoes this one. */
    ChangeCommand inverse();

    /** Environments whose snapshot changes when this command runs. */
    List<Environment> affectedEnvironments();
}
