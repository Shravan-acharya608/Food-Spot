package com.foodspot.repository;

import com.foodspot.model.Ingredient;
import com.foodspot.model.InventoryTransaction;
import com.foodspot.model.Recipe;
import com.google.cloud.firestore.Transaction;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class InventoryRepository {

    public static final String INGREDIENTS = "ingredients";
    public static final String RECIPES = "recipes";
    public static final String TRANSACTIONS = "inventoryTransactions";

    private final FirestoreRepositorySupport support;

    public InventoryRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Ingredient saveIngredient(Ingredient ingredient) {
        support.setDoc(INGREDIENTS, ingredient.getId(), ingredient);
        return ingredient;
    }

    public Optional<Ingredient> findIngredientById(String ingredientId) {
        return support.getById(INGREDIENTS, ingredientId, Ingredient.class);
    }

    public List<Ingredient> findIngredientsByRestaurant(String restaurantId) {
        return support.getWhereEqual(INGREDIENTS, "restaurantId", restaurantId, Ingredient.class);
    }

    public void deleteIngredient(String ingredientId) {
        support.deleteDoc(INGREDIENTS, ingredientId);
    }

    public Recipe saveRecipe(Recipe recipe) {
        support.setDoc(RECIPES, recipe.getId(), recipe);
        return recipe;
    }

    public List<Recipe> findRecipesByRestaurant(String restaurantId) {
        return support.getWhereEqual(RECIPES, "restaurantId", restaurantId, Recipe.class);
    }

    public Optional<Recipe> findRecipeByMenuItemId(String restaurantId, String menuItemId) {
        return findRecipesByRestaurant(restaurantId).stream()
                .filter(r -> menuItemId.equals(r.getMenuItemId()))
                .findFirst();
    }

    public InventoryTransaction saveTransaction(InventoryTransaction tx) {
        support.setDoc(TRANSACTIONS, tx.getId(), tx);
        return tx;
    }

    public List<InventoryTransaction> findTransactionsByRestaurant(String restaurantId) {
        List<InventoryTransaction> list = support.getWhereEqual(TRANSACTIONS, "restaurantId", restaurantId, InventoryTransaction.class);
        list.sort(Comparator.comparingLong(InventoryTransaction::getCreatedAt).reversed());
        return list;
    }

    public <T> T runInTransaction(Transaction.Function<T> fn) {
        return support.runTransaction(fn);
    }

    public com.google.cloud.firestore.Firestore db() {
        return support.db();
    }
}
