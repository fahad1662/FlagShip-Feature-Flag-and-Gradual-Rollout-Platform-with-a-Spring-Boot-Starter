package io.flagship.spring.aop;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * FR4: guards a method with a boolean flag. When the flag is on for the current user the method
 * runs; when it is off, the {@link #fallback()} method runs instead, or {@link #onDisabled()} decides.
 *
 * <pre>{@code
 * @FeatureFlag(value = "new-checkout", fallback = "legacyCheckout", userKey = "#customerId")
 * public Receipt checkout(String customerId, Cart cart) { ... }
 *
 * Receipt legacyCheckout(String customerId, Cart cart) { ... }
 * }</pre>
 *
 * Works on public methods of Spring beans called from another bean (standard Spring AOP proxy rules).
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface FeatureFlag {

    /** Flag key. */
    String value();

    /**
     * Name of a method on the same bean, with the same parameters, to call when the flag is off.
     * Takes precedence over {@link #onDisabled()}.
     */
    String fallback() default "";

    /**
     * Optional SpEL expression over the method arguments giving the user key, e.g. {@code #userId}
     * or {@code #order.customerId}. When empty, the {@code EvaluationContextProvider} bean decides.
     */
    String userKey() default "";

    /** What to do when the flag is off and there is no fallback. */
    OnDisabled onDisabled() default OnDisabled.SKIP;

    enum OnDisabled {
        /** Don't run the method; return null, 0, false or {@code Optional.empty()}. */
        SKIP,
        /** Throw {@link FeatureDisabledException}, e.g. to turn into HTTP 404 in a controller. */
        THROW
    }
}
