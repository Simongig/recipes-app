package com.simongig.recipesapp.security;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.mongodb.client.MongoClient;
import com.simongig.recipesapp.api.MlServiceCallbackController;
import com.simongig.recipesapp.service.MealPlanGenerationService;

/**
 * The ml-service callback is unauthenticated apart from a shared API key. While ml-service is
 * disabled (the default) the callback must not exist at all; when enabled, only the right key works.
 * Runs the real security filter chain, with the database mocked away.
 */
class MlServiceCallbackAccessTest {

    private static final String API_KEY = "test-ml-service-key-0123456789abcdef";
    private static final String PATCH_BODY = """
            {"status":"COMPLETED","mealPlanEntries":[]}""";

    private static MockHttpServletRequestBuilder callback(String key) {
        MockHttpServletRequestBuilder request = patch("/api/v1/mealplans/jobs/job-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(PATCH_BODY);
        return key == null ? request : request.header("X-ML-Service-API-Key", key);
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class Disabled {

        @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
        private MongoClient mongoClient;
        @MockitoBean
        private MealPlanGenerationService mealPlanGenerationService;

        @Autowired
        private MockMvc mockMvc;
        @Autowired
        private JwtTokenService tokenService;

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = { "", API_KEY })
        void callbackIsNotRegistered(String key) throws Exception {
            // No handler: GET /jobs/{id} still exists, so MockMvc sees 405. A real server answers 401,
            // because the 405 is forwarded to /error, which anonymous callers may not access.
            mockMvc.perform(callback(key)).andExpect(status().isMethodNotAllowed());

            verifyNoInteractions(mealPlanGenerationService);
        }

        @Test
        void generationIsUnavailable() throws Exception {
            String bearer = "Bearer " + tokenService.issueTokens("caller", List.of("ROLE_USER")).get("access_token");

            mockMvc.perform(post("/api/v1/mealplans")
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"query":"vegetarisch","startDate":"2026-12-14","endDate":"2026-12-20"}"""))
                    .andExpect(status().isServiceUnavailable());

            verifyNoInteractions(mealPlanGenerationService);
        }
    }

    @Nested
    @SpringBootTest(properties = { "ml-service.enabled=true", "ml-service.api-key=" + API_KEY })
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class Enabled {

        @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
        private MongoClient mongoClient;
        @MockitoBean
        private MealPlanGenerationService mealPlanGenerationService;

        @Autowired
        private MockMvc mockMvc;

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = { "", "wrong-key", API_KEY + "x" })
        void wrongOrMissingKeyIsUnauthorized(String key) throws Exception {
            mockMvc.perform(callback(key)).andExpect(status().isUnauthorized());

            verifyNoInteractions(mealPlanGenerationService);
        }

        @Test
        void rightKeyUpdatesTheJob() throws Exception {
            mockMvc.perform(callback(API_KEY)).andExpect(status().isOk());

            verify(mealPlanGenerationService).updateJob(eq("job-1"), any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "too-short-key" })
    void enabledWithoutStrongKeyRefusesToStart(String key) {
        assertThrows(IllegalStateException.class, () -> new MlServiceCallbackController(null, key));
    }
}
