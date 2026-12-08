package io.flagship.spring;

import io.flagship.client.FlagClient;

/**
 * Decorator hook: beans of this type wrap the client before it is exposed. The metrics
 * auto-configuration contributes one; applications may add their own (for example, logging).
 * The resilience decorator is always applied last, outermost.
 */
@FunctionalInterface
public interface FlagClientDecorator {
    FlagClient decorate(FlagClient client);
}
