package com.simongig.recipesapp.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.simongig.recipesapp.model.Recipe;
import com.simongig.recipesapp.model.Recipe.RecipeVisibility;
import com.simongig.recipesapp.service.RecipeService;
import com.simongig.recipesapp.service.SpaShellClient;

/** Link previews follow the same rule as anonymous visitors (RecipeViewer.ANONYMOUS). */
@ExtendWith(MockitoExtension.class)
class RecipeSocialPreviewControllerTest {

    private static final String SHELL = "<html><head><title>kochbuch.io</title></head><body></body></html>";

    @Mock
    private RecipeService recipeService;
    @Mock
    private SpaShellClient spaShellClient;

    private RecipeSocialPreviewController controller;

    @BeforeEach
    void setUp() {
        controller = new RecipeSocialPreviewController(recipeService, spaShellClient, "https://kochbuch.test");
        when(spaShellClient.fetchIndexHtml()).thenReturn(SHELL);
    }

    private String previewOf(String ownerId, RecipeVisibility visibility) {
        Recipe recipe = new Recipe("Pasta", 20, List.of(), List.of(), 2, List.of());
        recipe.setOwnerId(ownerId);
        recipe.setVisibility(visibility);
        when(recipeService.getRecipeById("r1")).thenReturn(Optional.of(recipe));
        return controller.recipeDetail("r1").getBody();
    }

    @Test
    void curatedRecipeGetsAPreview() {
        // Curated platform recipes have no owner and are stored as PRIVATE, yet everyone may see them.
        assertTrue(previewOf(null, RecipeVisibility.PRIVATE).contains("og:title"));
    }

    @Test
    void publicUserRecipeGetsAPreview() {
        assertTrue(previewOf("alice", RecipeVisibility.PUBLIC).contains("og:title"));
    }

    @Test
    void privateUserRecipeGetsThePlainShell() {
        assertEquals(SHELL, previewOf("alice", RecipeVisibility.PRIVATE));
    }
}
