package io.flagship.spring.aop;

/** Thrown by {@code @FeatureFlag(onDisabled = THROW)} methods whose flag is off. */
public class FeatureDisabledException extends RuntimeException {
    private final String flagKey;

    public FeatureDisabledException(String flagKey) {
        super("feature '" + flagKey + "' is disabled");
        this.flagKey = flagKey;
    }

    public String getFlagKey() {
        return flagKey;
    }
}
