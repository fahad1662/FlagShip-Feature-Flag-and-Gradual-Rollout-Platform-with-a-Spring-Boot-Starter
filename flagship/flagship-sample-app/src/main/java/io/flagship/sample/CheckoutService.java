package io.flagship.sample;

import io.flagship.spring.aop.FeatureFlag;
import org.springframework.stereotype.Service;

/** A method guarded by a flag: the new checkout runs only for users the flag is on for. */
@Service
public class CheckoutService {

    @FeatureFlag(value = "new-checkout", fallback = "legacyCheckout", userKey = "#userId")
    public String checkout(String userId) {
        return "new one-page checkout for " + userId;
    }

    public String legacyCheckout(String userId) {
        return "classic checkout for " + userId;
    }
}
