package com.simongig.recipesapp.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.simongig.recipesapp.api.MealPlannerController.MealPlanJobPatch;
import com.simongig.recipesapp.service.MealPlanGenerationService;

import lombok.extern.slf4j.Slf4j;

/**
 * Callback for ml-service to report generation results. Not user-authenticated (SecurityConfig
 * permits the route) because ml-service has no user JWT; a shared secret takes its place.
 *
 * <p>Only registered with {@code ml-service.enabled=true}. While ml-service is on hold the route does
 * not exist, so no deployment can be left with an open callback guarded by an empty key.
 */
@ConditionalOnProperty(name = "ml-service.enabled", havingValue = "true")
@RequestMapping("api/v1/mealplans")
@RestController
@Slf4j
public class MlServiceCallbackController {

    static final int MIN_API_KEY_LENGTH = 32;

    private final MealPlanGenerationService mealPlanGenerationService;
    private final byte[] apiKey;

    public MlServiceCallbackController(MealPlanGenerationService mealPlanGenerationService,
            @Value("${ml-service.api-key:}") String apiKey) {
        if (apiKey.length() < MIN_API_KEY_LENGTH) {
            throw new IllegalStateException("ml-service.api-key (ML_SERVICE_API_KEY) must be at least "
                    + MIN_API_KEY_LENGTH + " characters when ml-service.enabled is true,"
                    + " e.g. generated with: openssl rand -base64 32");
        }
        this.mealPlanGenerationService = mealPlanGenerationService;
        this.apiKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @PatchMapping("/jobs/{jobId}")
    public ResponseEntity<Void> updateMealPlanGenerationJob(
            @PathVariable String jobId,
            @RequestHeader(value = "X-ML-Service-API-Key", required = false) String providedKey,
            @RequestBody MealPlanJobPatch patch) {
        if (providedKey == null
                || !MessageDigest.isEqual(providedKey.getBytes(StandardCharsets.UTF_8), apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid ml-service API key");
        }
        log.info("Received meal plan generation job update for job {}: {}", jobId, patch);
        mealPlanGenerationService.updateJob(jobId, patch);
        return ResponseEntity.ok().build();
    }
}
