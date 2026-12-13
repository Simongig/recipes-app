package com.simongig.recipesapp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.simongig.recipesapp.dao.MealPlanDao;
import com.simongig.recipesapp.dao.RecipeDao;
import com.simongig.recipesapp.dao.RecipeRepository;
import com.simongig.recipesapp.dao.RecipeSummary;
import com.simongig.recipesapp.dao.RecipeViewer;
import com.simongig.recipesapp.dao.UserDao;
import com.simongig.recipesapp.model.MealPlan;
import com.simongig.recipesapp.model.MealPlanEntry;
import com.simongig.recipesapp.model.Recipe;
import com.simongig.recipesapp.model.Recipe.RecipeVisibility;
import com.simongig.recipesapp.model.User;
import com.simongig.recipesapp.service.UserService.UserDTO;
import com.simongig.recipesapp.util.UserMapper;

/**
 * Favorites and meal plans only expose recipes the caller may see (RecipeViewer), and only accept
 * those. Real RecipeService, UserService, UserMapper and MealPlanService; the recipe DAO is faked
 * with the real RecipeViewer rule, so the tests cover how the pieces fit together.
 *
 * Recipes: "public" (alice, PUBLIC), "curated" (no owner), "private" (alice, PRIVATE).
 * Callers: alice (owner), bob (someone else), admin, guest.
 */
@ExtendWith(MockitoExtension.class)
class RecipeVisibilityInFavoritesAndMealPlansTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);

    @Mock
    private RecipeDao recipeDao;
    @Mock
    private RecipeRepository recipeRepository;
    @Mock
    private ImageStorageService imageStorageService;
    @Mock
    private UserDao userDao;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private MealPlanDao mealPlanDao;

    private final Map<String, Recipe> recipes = Map.of(
            "public", recipe("public", "alice", RecipeVisibility.PUBLIC),
            "curated", recipe("curated", null, RecipeVisibility.PRIVATE),
            "private", recipe("private", "alice", RecipeVisibility.PRIVATE));

    private UserService userService;
    private MealPlanService mealPlanService;

    record Summary(String getId, String getTitle, List<String> getImagePaths, int getDuration, int getPortions)
            implements RecipeSummary {}

    private static Recipe recipe(String id, String ownerId, RecipeVisibility visibility) {
        Recipe recipe = new Recipe(id, 20, List.of(), List.of(), 2, List.of());
        recipe.setId(id);
        recipe.setOwnerId(ownerId);
        recipe.setVisibility(visibility);
        return recipe;
    }

    @BeforeEach
    void setUp() {
        lenient().when(recipeDao.findById(anyString()))
                .thenAnswer(call -> Optional.ofNullable(recipes.get(call.<String>getArgument(0))));
        lenient().when(recipeDao.findByIds(any(), any())).thenAnswer(call -> {
            Collection<String> ids = call.getArgument(0);
            RecipeViewer viewer = call.getArgument(1);
            return ids == null ? List.of() : ids.stream().map(recipes::get)
                    .filter(r -> r != null && viewer.canView(r)).toList();
        });
        lenient().when(recipeRepository.findByIdIn(anyCollection())).thenAnswer(call -> {
            Collection<String> ids = call.getArgument(0);
            return ids.stream().map(id -> (RecipeSummary) new Summary(id, id, List.of(), 20, 2)).toList();
        });

        RecipeService recipeService = new RecipeService(recipeDao, recipeRepository, imageStorageService);
        userService = new UserService(userDao, passwordEncoder, new UserMapper(recipeService), recipeService);
        mealPlanService = new MealPlanService(mealPlanDao, recipeService);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static void loginAs(String username, String... roles) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, AuthorityUtils.createAuthorityList(roles)));
    }

    private static void guest() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
    }

    private User userWithFavorites(String username, String... favorites) {
        User user = new User(username, username, "", "", "hash", null);
        for (String favorite : favorites) {
            user.addFavorite(favorite);
        }
        when(userDao.findById(username)).thenReturn(Optional.of(user));
        return user;
    }

    private MealPlan planOf(String owner, String... recipeIds) {
        List<MealPlanEntry> entries = new ArrayList<>();
        String[] slots = { "BREAKFAST", "LUNCH", "DINNER" };
        for (int i = 0; i < recipeIds.length; i++) {
            entries.add(new MealPlanEntry(MONDAY.plusDays(i), Map.of(slots[i % slots.length], recipeIds[i])));
        }
        MealPlan plan = new MealPlan(owner, "plan-" + owner, entries, MONDAY, MONDAY.plusDays(6), null);
        lenient().when(mealPlanDao.findById(plan.getId())).thenReturn(Optional.of(plan));
        lenient().when(mealPlanDao.findLastCreatedByOwnerId(owner)).thenReturn(Optional.of(plan));
        return plan;
    }

    private static Set<String> ids(List<RecipeSummary> summaries) {
        return summaries.stream().map(RecipeSummary::getId).collect(Collectors.toSet());
    }

    private static HttpStatus statusOf(Runnable call) {
        return HttpStatus.valueOf(assertThrows(ResponseStatusException.class, call::run).getStatusCode().value());
    }

    private static MealPlanEntry entryWith(String recipeId) {
        return new MealPlanEntry(MONDAY, Map.of("DINNER", recipeId));
    }

    // --- profile: favorites list ---

    @Test
    void someoneElseSeesNoSummaryOfAPrivateFavorite() {
        loginAs("bob", "ROLE_USER");
        userWithFavorites("bob", "public", "curated", "private");

        UserDTO profile = userService.getProfile().orElseThrow();

        assertEquals(Set.of("public", "curated"), ids(profile.favorites()));
    }

    @Test
    void ownerAndAdminSeeAllFavorites() {
        loginAs("alice", "ROLE_USER");
        userWithFavorites("alice", "public", "curated", "private");
        assertEquals(Set.of("public", "curated", "private"), ids(userService.getProfile().orElseThrow().favorites()));

        loginAs("admin", "ROLE_ADMIN");
        userWithFavorites("admin", "public", "curated", "private");
        assertEquals(Set.of("public", "curated", "private"), ids(userService.getProfile().orElseThrow().favorites()));
    }

    // --- adding favorites ---

    @Test
    void someoneElseCannotFavoriteAPrivateRecipe() {
        loginAs("bob", "ROLE_USER");
        userWithFavorites("bob");

        assertEquals(HttpStatus.NOT_FOUND, statusOf(() -> userService.updateFavoriteInUser("private", true)));
        assertEquals(HttpStatus.NOT_FOUND, statusOf(() -> userService.updateFavoriteInUser("does-not-exist", true)));
        verify(userDao, never()).update(any());
    }

    @Test
    void visibleRecipesCanBeFavorited() {
        loginAs("bob", "ROLE_USER");
        userWithFavorites("bob");
        userService.updateFavoriteInUser("public", true);
        userService.updateFavoriteInUser("curated", true);

        loginAs("alice", "ROLE_USER");
        userWithFavorites("alice");
        userService.updateFavoriteInUser("private", true);

        loginAs("admin", "ROLE_ADMIN");
        userWithFavorites("admin");
        userService.updateFavoriteInUser("private", true);
    }

    @Test
    void aFavoriteThatBecameInvisibleCanStillBeRemoved() {
        loginAs("bob", "ROLE_USER");
        User bob = userWithFavorites("bob", "private");

        userService.updateFavoriteInUser("private", false);

        assertEquals(List.of(), bob.getFavorites());
    }

    // --- meal plans ---

    @Test
    void mealPlanCarriesNoSummaryOfInvisibleRecipes() {
        loginAs("bob", "ROLE_USER");
        planOf("bob", "public", "curated", "private");

        assertEquals(Set.of("public", "curated"), mealPlanService.getMealPlan("plan-bob").recipes().keySet());
    }

    @Test
    void ownerAndAdminSeeSummariesOfTheirPrivateRecipes() {
        loginAs("alice", "ROLE_USER");
        planOf("alice", "public", "private");
        assertEquals(Set.of("public", "private"), mealPlanService.getMealPlan("plan-alice").recipes().keySet());

        loginAs("admin", "ROLE_ADMIN");
        planOf("admin", "private");
        assertEquals(Set.of("private"), mealPlanService.getMealPlan("plan-admin").recipes().keySet());
    }

    @Test
    void guestCannotReadSomeonesMealPlan() {
        planOf("bob", "public");
        guest();

        assertEquals(HttpStatus.FORBIDDEN, statusOf(() -> mealPlanService.getMealPlan("plan-bob")));
    }

    @Test
    void someoneElseCannotPlanAPrivateRecipe() {
        loginAs("bob", "ROLE_USER");
        planOf("bob");

        assertEquals(HttpStatus.NOT_FOUND, statusOf(() -> mealPlanService.upsertEntry(entryWith("private"))));
        assertEquals(HttpStatus.NOT_FOUND, statusOf(() -> mealPlanService.upsertEntry(entryWith("does-not-exist"))));
        verify(mealPlanDao, never()).save(any());
    }

    @Test
    void visibleRecipesCanBePlanned() {
        loginAs("bob", "ROLE_USER");
        planOf("bob");
        mealPlanService.upsertEntry(entryWith("public"));

        loginAs("alice", "ROLE_USER");
        planOf("alice");
        mealPlanService.upsertEntry(entryWith("private"));

        loginAs("admin", "ROLE_ADMIN");
        planOf("admin");
        mealPlanService.upsertEntry(entryWith("private"));

        verify(mealPlanDao, org.mockito.Mockito.times(3)).save(any());
    }
}
