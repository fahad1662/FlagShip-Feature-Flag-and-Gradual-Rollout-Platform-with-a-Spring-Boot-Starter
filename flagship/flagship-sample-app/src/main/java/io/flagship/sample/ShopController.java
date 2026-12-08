package io.flagship.sample;

import io.flagship.client.FlagClient;
import io.flagship.core.eval.EvaluationContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Shows both styles: the {@code @FeatureFlag} annotation and direct {@link FlagClient} calls. */
@RestController
public class ShopController {
    private final CheckoutService checkout;
    private final FlagClient flags;

    public ShopController(CheckoutService checkout, FlagClient flags) {
        this.checkout = checkout;
        this.flags = flags;
    }

    @GetMapping("/checkout")
    public Map<String, String> checkout(@RequestParam String user) {
        return Map.of("result", checkout.checkout(user));
    }

    @GetMapping("/home")
    public Map<String, Object> home(@RequestParam String user, @RequestParam(defaultValue = "BD") String country) {
        EvaluationContext ctx = EvaluationContext.builder(user).attribute("country", country).build();
        return Map.of(
                "banner", flags.stringValue("banner-text", ctx, "Welcome!"),
                "maxCartItems", flags.numberValue("max-cart-items", ctx, 20),
                "pricing", flags.jsonValue("pricing-config", ctx, null) == null ? "default" : flags.jsonValue("pricing-config", ctx, null));
    }

    /** Goal event for experiments: conversion is measured per variation of flags the user was exposed to. */
    @PostMapping("/purchase")
    public Map<String, String> purchase(@RequestParam String user, @RequestParam(defaultValue = "0") double amount) {
        flags.track("purchase", EvaluationContext.of(user), amount);
        return Map.of("status", "thanks");
    }
}
