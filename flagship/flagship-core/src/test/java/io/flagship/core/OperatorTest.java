package io.flagship.core;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.MatchingVisitor;
import io.flagship.core.model.Segment;
import io.flagship.core.operators.OperatorType;
import io.flagship.core.operators.SemVer;
import io.flagship.core.rules.Condition;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.flagship.core.operators.OperatorType.*;
import static io.flagship.core.rules.Conditions.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperatorTest {
    private static final Map<String, Segment> SEGMENTS = Map.of(
            "beta", new Segment("beta", "Beta", null, Set.of("vip"), Set.of("banned"),
                    attr("groups", CONTAINS, "beta")));

    private static boolean matches(Condition c, EvaluationContext ctx) {
        return MatchingVisitor.INSTANCE.matches(c, new MatchingVisitor.Scope(ctx, SEGMENTS));
    }

    private static EvaluationContext user(Object... kv) {
        var b = EvaluationContext.builder("u1");
        for (int i = 0; i < kv.length; i += 2) {
            b.attribute((String) kv[i], kv[i + 1]);
        }
        return b.build();
    }

    @Test
    void equalsAndIn() {
        assertThat(matches(attr("country", EQUALS, "BD"), user("country", "BD"))).isTrue();
        assertThat(matches(attr("country", IN, "IN", "BD"), user("country", "BD"))).isTrue();
        assertThat(matches(attr("country", NOT_IN, "IN", "BD"), user("country", "BD"))).isFalse();
        assertThat(matches(attr("seats", EQUALS, "5"), user("seats", 5.0))).isTrue();
        assertThat(matches(attr("key", EQUALS, "u1"), user())).isTrue();
    }

    @Test
    void missingAttributeNeverMatchesEvenWhenNegated() {
        assertThat(matches(attr("country", EQUALS, "BD"), user())).isFalse();
        assertThat(matches(attr("country", NOT_EQUALS, "BD"), user())).isFalse();
    }

    @Test
    void containsOnTextAndLists() {
        assertThat(matches(attr("email", CONTAINS, "@corp"), user("email", "a@corp.com"))).isTrue();
        assertThat(matches(attr("groups", CONTAINS, "beta"), user("groups", List.of("staff", "beta")))).isTrue();
        assertThat(matches(attr("groups", CONTAINS, "bet"), user("groups", List.of("beta")))).isFalse();
        assertThat(matches(attr("groups", NOT_CONTAINS, "admin"), user("groups", List.of("beta")))).isTrue();
    }

    @Test
    void semanticVersions() {
        assertThat(matches(attr("v", SEMVER_GTE, "2.4.0"), user("v", "2.10.0"))).isTrue();
        assertThat(matches(attr("v", SEMVER_GT, "2.4.0"), user("v", "2.4.0-rc.1"))).isFalse();
        assertThat(matches(attr("v", SEMVER_LT, "2.4.0"), user("v", "2.4.0-rc.1"))).isTrue();
        assertThat(matches(attr("v", SEMVER_EQ, "2.4"), user("v", "v2.4.0+build7"))).isTrue();
        assertThat(matches(attr("v", SEMVER_GT, "1.0.0"), user("v", "not-a-version"))).isFalse();
        assertThat(SemVer.parse("1.0.0-alpha").compareTo(SemVer.parse("1.0.0-alpha.1"))).isNegative();
        assertThat(SemVer.parse("1.0.0-alpha.beta").compareTo(SemVer.parse("1.0.0-beta"))).isNegative();
        assertThat(SemVer.parse("1.0.0-rc.1").compareTo(SemVer.parse("1.0.0"))).isNegative();
    }

    @Test
    void regexAndNumbers() {
        assertThat(matches(attr("email", MATCHES, "^qa-\\d+@"), user("email", "qa-12@x.io"))).isTrue();
        assertThat(matches(attr("age", GTE, "18"), user("age", 18))).isTrue();
        assertThat(matches(attr("age", LT, "18"), user("age", "17"))).isTrue();
        assertThatThrownBy(() -> MATCHES.strategy().compile(List.of("(")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void datesBeforeAndAfter() {
        assertThat(matches(attr("signup", BEFORE, "2026-01-01"), user("signup", "2025-12-31T23:59:59Z"))).isTrue();
        assertThat(matches(attr("signup", AFTER, "2026-01-01T00:00:00Z"), user("signup", Instant.parse("2026-03-01T00:00:00Z")))).isTrue();
        assertThat(matches(attr("signup", AFTER, "2026-01-01"), user("signup", 0L))).isFalse();
    }

    @Test
    void andOrNotAndSegments() {
        Condition rule = or(and(attr("country", EQUALS, "BD"), attr("plan", EQUALS, "pro")), inSegment("beta"));
        assertThat(matches(rule, user("country", "BD", "plan", "pro"))).isTrue();
        assertThat(matches(rule, user("country", "BD", "plan", "free"))).isFalse();
        assertThat(matches(rule, user("groups", List.of("beta")))).isTrue();
        assertThat(matches(inSegment("beta"), EvaluationContext.builder("vip").build())).isTrue();
        assertThat(matches(inSegment("beta"), EvaluationContext.builder("banned").attribute("groups", List.of("beta")).build())).isFalse();
        assertThat(matches(inSegment("unknown"), user())).isFalse();
        assertThat(matches(not(attr("country", EQUALS, "BD")), user("country", "IN"))).isTrue();
    }

    @Test
    void operatorCodesParseFromJsonNames() {
        assertThat(OperatorType.fromCode("semver_gte")).isEqualTo(SEMVER_GTE);
        assertThat(OperatorType.fromCode("NOT_IN")).isEqualTo(NOT_IN);
    }
}
