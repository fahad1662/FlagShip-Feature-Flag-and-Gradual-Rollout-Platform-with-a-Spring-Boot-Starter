package io.flagship.core.eval;

/** Why a flag returned the variation it did. The order mirrors the FR2 evaluation order. */
public enum Reason {
    KILL_SWITCH,
    TARGET_MATCH,
    RULE_MATCH,
    ROLLOUT,
    DEFAULT,
    FLAG_NOT_FOUND,
    ERROR
}
