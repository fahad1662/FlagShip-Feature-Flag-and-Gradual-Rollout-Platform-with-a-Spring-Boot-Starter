package io.flagship.server;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** FR10 admin web app: pages render per role and forms go through change control. */
@AutoConfigureMockMvc
class AdminWebTest extends ServerTestBase {
    @Autowired
    MockMvc mvc;

    @Test
    void anonymousUsersAreSentToLogin() throws Exception {
        mvc.perform(get("/p/demo").accept(org.springframework.http.MediaType.TEXT_HTML)).andExpect(status().is3xxRedirection());
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(content().string(containsString("Sign in")));
    }

    @Test
    void pagesRender() throws Exception {
        for (String page : new String[]{"/", "/p/demo", "/p/demo/flags/new-checkout", "/p/demo/flags/new-checkout?env=staging",
                "/p/demo/changes", "/p/demo/stale", "/p/demo/segments/beta-testers",
                "/p/demo/flags/new-checkout/env/production/experiment"}) {
            mvc.perform(get(page).with(user("alice"))).andExpect(status().isOk());
        }
        mvc.perform(get("/p/demo/flags/new-checkout").with(user("alice")))
                .andExpect(content().string(containsString("Kill this feature now")));
        // viewers see no edit buttons and no SDK keys
        mvc.perform(get("/p/demo").with(user("victor")))
                .andExpect(content().string(containsString("editors and above")));
    }

    @Test
    void outsidersCannotSeeAProject() throws Exception {
        mvc.perform(get("/p/demo").with(user("mallory"))).andExpect(status().isForbidden());
    }

    @Test
    void killFormAppliesImmediately() throws Exception {
        String flag = newFlag();
        mvc.perform(post("/p/demo/flags/" + flag + "/env/production/kill").with(user("alice")).with(csrf())
                        .param("killed", "true").param("reason", "errors"))
                .andExpect(redirectedUrlPattern("/p/demo/flags/" + flag + "?env=production"))
                .andExpect(flash().attribute("message", containsString("Applied")));
    }

    @Test
    void targetingFormValidatesRolloutTotal() throws Exception {
        String flag = newFlag();
        mvc.perform(post("/p/demo/flags/" + flag + "/env/development/config").with(user("alice")).with(csrf())
                        .param("defaultVariation", "off").param("offVariation", "off").param("rolloutEnabled", "on")
                        .param("weight_on", "30").param("weight_off", "30").param("rulesJson", "[]").param("reason", "x"))
                .andExpect(flash().attribute("errors", org.hamcrest.Matchers.hasItem(containsString("not 100%"))));
        mvc.perform(post("/p/demo/flags/" + flag + "/env/development/config").with(user("alice")).with(csrf())
                        .param("defaultVariation", "off").param("offVariation", "off").param("rolloutEnabled", "on")
                        .param("weight_on", "30").param("weight_off", "70").param("target_on", "qa-1, qa-2")
                        .param("rulesJson", "[{\"id\":\"bd\",\"condition\":{\"type\":\"attribute\",\"attribute\":\"country\",\"operator\":\"in\",\"values\":[\"BD\"]},\"variation\":\"on\"}]")
                        .param("reason", "ramp"))
                .andExpect(flash().attribute("message", containsString("Applied")));
    }
}
