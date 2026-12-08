package io.flagship.spring;

import io.flagship.core.eval.EvaluationContext;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

/** Default provider when Spring Security is present: user key = principal name, attribute {@code roles}. */
public class SecurityEvaluationContextProvider implements EvaluationContextProvider {
    @Override
    public EvaluationContext currentContext() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return EvaluationContext.anonymous();
        }
        List<String> roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        return EvaluationContext.builder(auth.getName()).attribute("roles", roles).build();
    }
}
