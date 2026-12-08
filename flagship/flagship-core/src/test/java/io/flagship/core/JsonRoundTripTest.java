package io.flagship.core;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Snapshot;
import io.flagship.core.rules.Condition;
import io.flagship.core.rules.DescribingVisitor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JsonRoundTripTest {
    @Test
    void snapshotSurvivesJsonAndEvaluatesTheSame() throws Exception {
        Flag flag = TestFlags.tenRuleFlag();
        Snapshot s = new Snapshot("demo", "production", 7, Instant.now(), Map.of(flag.key(), flag), Map.of());
        String json = FlagShipJson.mapper().writeValueAsString(s);
        Snapshot back = FlagShipJson.mapper().readValue(json, Snapshot.class);
        assertThat(back.flag("checkout-v2")).isEqualTo(flag);
        FlagEvaluator e = new FlagEvaluator();
        for (int i = 0; i < 1000; i++) {
            var ctx = EvaluationContext.builder("u" + i).attribute("country", i % 3 == 0 ? "US" : "BD").build();
            assertThat(e.evaluate(back, "checkout-v2", ctx)).isEqualTo(e.evaluate(s, "checkout-v2", ctx));
        }
    }

    @Test
    void ruleJsonFormatIsReadable() throws Exception {
        String json = """
                {"type":"and","conditions":[
                  {"type":"attribute","attribute":"country","operator":"in","values":["BD","IN"]},
                  {"type":"or","conditions":[
                    {"type":"attribute","attribute":"appVersion","operator":"semver_gte","values":["2.0.0"]},
                    {"type":"segment","segment":"beta"}]}]}""";
        Condition c = FlagShipJson.mapper().readValue(json, Condition.class);
        assertThat(DescribingVisitor.describe(c))
                .isEqualTo("country in [BD, IN] AND (appVersion ≥ version 2.0.0 OR in segment 'beta')");
    }
}
