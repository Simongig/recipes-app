package com.simongig.recipesapp.util;
import org.springframework.stereotype.Component;

import com.simongig.recipesapp.model.User;
import com.simongig.recipesapp.service.RecipeService;
import com.simongig.recipesapp.service.UserService.UserDTO;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class UserMapper {

    // Goes through RecipeService so the summaries respect RecipeViewer: a favorite that became
    // private (or never was visible) must not leak its title or images.
    private final RecipeService recipeService;

    public UserDTO toDto(User user) {
        return new UserDTO(
                user.getUsername(),
                user.getFullName(),
                user.getName(),
                user.getLastName(),
                user.getEmail(),
                recipeService.getRecipeSummaryByIds(user.getRecipes()),
                recipeService.getRecipeSummaryByIds(user.getFavorites())
        );
    }
}