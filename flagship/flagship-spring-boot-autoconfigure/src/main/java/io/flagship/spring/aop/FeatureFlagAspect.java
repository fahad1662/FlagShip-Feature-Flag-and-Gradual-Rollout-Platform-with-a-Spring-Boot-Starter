package io.flagship.spring.aop;

import io.flagship.client.FlagClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.spring.EvaluationContextProvider;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Implements {@link FeatureFlag}: evaluates the flag before the method and routes the call. */
@Aspect
@Order(0)
public class FeatureFlagAspect {
    private static final Logger log = LoggerFactory.getLogger(FeatureFlagAspect.class);

    private final FlagClient client;
    private final EvaluationContextProvider contextProvider;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNames = new DefaultParameterNameDiscoverer();
    private final Map<String, Expression> expressions = new ConcurrentHashMap<>();
    private final Map<Method, Optional<Method>> fallbacks = new ConcurrentHashMap<>();

    public FeatureFlagAspect(FlagClient client, EvaluationContextProvider contextProvider) {
        this.client = client;
        this.contextProvider = contextProvider;
    }

    @Around("@annotation(io.flagship.spring.aop.FeatureFlag) || @within(io.flagship.spring.aop.FeatureFlag)")
    public Object guard(ProceedingJoinPoint pjp) throws Throwable {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Object target = pjp.getTarget();
        FeatureFlag ff = findAnnotation(method, target);
        if (ff == null) {
            return pjp.proceed();
        }
        EvaluationContext ctx = resolveContext(ff, method, pjp.getArgs(), target);
        if (client.boolValue(ff.value(), ctx, false)) {
            return pjp.proceed();
        }
        if (!ff.fallback().isEmpty()) {
            Method fb = fallbackFor(method, target, ff.fallback());
            try {
                return fb.invoke(target, pjp.getArgs());
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
        if (ff.onDisabled() == FeatureFlag.OnDisabled.THROW) {
            throw new FeatureDisabledException(ff.value());
        }
        return emptyValue(method.getReturnType());
    }

    private static FeatureFlag findAnnotation(Method method, Object target) {
        FeatureFlag ff = AnnotatedElementUtils.findMergedAnnotation(method, FeatureFlag.class);
        if (ff == null && target != null) {
            try {
                Method impl = target.getClass().getMethod(method.getName(), method.getParameterTypes());
                ff = AnnotatedElementUtils.findMergedAnnotation(impl, FeatureFlag.class);
            } catch (NoSuchMethodException ignored) {
                // not public on the target class
            }
            if (ff == null) {
                ff = AnnotatedElementUtils.findMergedAnnotation(target.getClass(), FeatureFlag.class);
            }
        }
        return ff;
    }

    private EvaluationContext resolveContext(FeatureFlag ff, Method method, Object[] args, Object target) {
        EvaluationContext base;
        try {
            base = contextProvider.currentContext();
        } catch (RuntimeException e) {
            log.warn("FlagShip: EvaluationContextProvider failed, using anonymous context", e);
            base = EvaluationContext.anonymous();
        }
        if (ff.userKey().isEmpty()) {
            return base;
        }
        try {
            Expression expr = expressions.computeIfAbsent(ff.userKey(), parser::parseExpression);
            Object key = expr.getValue(new MethodBasedEvaluationContext(target, method, args, parameterNames));
            return key == null ? base : base.toBuilder().key(String.valueOf(key)).build();
        } catch (RuntimeException e) {
            log.warn("FlagShip: could not evaluate userKey expression '{}' on {}: {}", ff.userKey(), method, e.getMessage());
            return base;
        }
    }

    private Method fallbackFor(Method method, Object target, String name) {
        return fallbacks.computeIfAbsent(method, m -> {
            Method fb = ReflectionUtils.findMethod(target.getClass(), name, m.getParameterTypes());
            if (fb != null) {
                ReflectionUtils.makeAccessible(fb);
            }
            return Optional.ofNullable(fb);
        }).orElseThrow(() -> new IllegalStateException("@FeatureFlag fallback method '" + name + "' with parameters of "
                + method + " not found on " + target.getClass().getName()));
    }

    static Object emptyValue(Class<?> type) {
        if (type == Optional.class) {
            return Optional.empty();
        }
        if (!type.isPrimitive() || type == void.class) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        return 0;
    }
}
