package io.flagship.sample;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.spring.EvaluationContextProvider;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Optional: tells the starter who the current user is. Here it reads two demo headers; a real app
 * would use its security principal and profile (country, plan...). The starter's default bean backs off.
 */
@Component
public class RequestContextProvider implements EvaluationContextProvider {
    @Override
    public EvaluationContext currentContext() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return EvaluationContext.anonymous();
        }
        HttpServletRequest req = attrs.getRequest();
        return EvaluationContext.builder(req.getHeader("X-User-Id"))
                .attribute("country", req.getHeader("X-Country"))
                .build();
    }
}
