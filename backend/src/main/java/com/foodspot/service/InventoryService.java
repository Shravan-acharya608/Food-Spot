package com.foodspot.service;

import com.foodspot.dto.IngredientRequest;
import com.foodspot.dto.InventoryTransactionRequest;
import com.foodspot.dto.RecipeRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.InventoryRepository;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final MenuRepository menuRepository;
    private final OrderRepository orderRepository;
    private final PermissionGuard permissionGuard;

    public InventoryService(
            InventoryRepository inventoryRepository,
            MenuRepository menuRepository,
            OrderRepository orderRepository,
            PermissionGuard permissionGuard) {
        this.inventoryRepository = inventoryRepository;
        this.menuRepository = menuRepository;
        this.orderRepository = orderRepository;
        this.permissionGuard = permissionGuard;
    }

    public List<Ingredient> listIngredients(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_INVENTORY);
        return inventoryRepository.findIngredientsByRestaurant(restaurantId);
    }

    public List<Ingredient> listLowStock(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_INVENTORY);
        return inventoryRepository.findIngredientsByRestaurant(restaurantId).stream()
                .filter(i -> i.getCurrentStock() <= i.getMinimumStock())
                .toList();
    }

    public Ingredient createIngredient(AuthenticatedUser user, IngredientRequest req) {
        permissionGuard.requireRestaurantAccess(user, req.getRestaurantId(), StaffPermission.MANAGE_INVENTORY);
        Ingredient ing = new Ingredient();
        ing.setId(IdGenerator.shortId("ing"));
        ing.setRestaurantId(req.getRestaurantId());
        applyIngredient(ing, req);
        ing.setUpdatedAt(System.currentTimeMillis());
        inventoryRepository.saveIngredient(ing);

        if (ing.getCurrentStock() > 0) {
            recordManualTx(req.getRestaurantId(), ing, InventoryTransactionType.PURCHASE,
                    ing.getCurrentStock(), "Initial stock entry", user.getUid());
        }
        return ing;
    }

    public Ingredient updateIngredient(AuthenticatedUser user, String ingredientId, IngredientRequest req) {
        permissionGuard.requireRestaurantAccess(user, req.getRestaurantId(), StaffPermission.MANAGE_INVENTORY);
        Ingredient ing = inventoryRepository.findIngredientById(ingredientId)
                .filter(i -> req.getRestaurantId().equals(i.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Ingredient not found"));
        applyIngredient(ing, req);
        ing.setUpdatedAt(System.currentTimeMillis());
        return inventoryRepository.saveIngredient(ing);
    }

    public InventoryTransaction recordTransaction(AuthenticatedUser user, InventoryTransactionRequest req) {
        permissionGuard.requireRestaurantAccess(user, req.getRestaurantId(), StaffPermission.MANAGE_INVENTORY);
        Ingredient ing = inventoryRepository.findIngredientById(req.getIngredientId())
                .filter(i -> req.getRestaurantId().equals(i.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Ingredient not found"));

        double delta = req.getQuantityDelta();
        if (req.getTransactionType() == InventoryTransactionType.WASTAGE && delta > 0) {
            delta = -delta;
        }
        double nextStock = MoneyUtils.round(ing.getCurrentStock() + delta);
        if (nextStock < 0) {
            throw new BadRequestException("NEGATIVE_STOCK", "Stock cannot become negative for " + ing.getName());
        }
        ing.setCurrentStock(nextStock);
        ing.setUpdatedAt(System.currentTimeMillis());
        inventoryRepository.saveIngredient(ing);
        return recordManualTx(req.getRestaurantId(), ing, req.getTransactionType(), delta, req.getNote(), user.getUid());
    }

    public List<InventoryTransaction> listTransactions(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_INVENTORY);
        return inventoryRepository.findTransactionsByRestaurant(restaurantId);
    }

    public List<Recipe> listRecipes(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_INVENTORY);
        return inventoryRepository.findRecipesByRestaurant(restaurantId);
    }

    public Recipe saveRecipe(AuthenticatedUser user, RecipeRequest req) {
        permissionGuard.requireRestaurantAccess(user, req.getRestaurantId(), StaffPermission.MANAGE_INVENTORY);
        MenuItem item = menuRepository.findItemById(req.getRestaurantId(), req.getMenuItemId())
                .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));

        Recipe recipe = inventoryRepository.findRecipeByMenuItemId(req.getRestaurantId(), req.getMenuItemId())
                .orElseGet(() -> {
                    Recipe r = new Recipe();
                    r.setId(IdGenerator.shortId("rcp"));
                    r.setRestaurantId(req.getRestaurantId());
                    r.setMenuItemId(req.getMenuItemId());
                    return r;
                });
        recipe.setMenuItemName(item.getName());
        recipe.setIngredients(req.getIngredients());
        recipe.setUpdatedAt(System.currentTimeMillis());
        return inventoryRepository.saveRecipe(recipe);
    }

    /**
     * Idempotent inventory deduction inside a Firestore transaction when an order is confirmed.
     * Ensures stock is deducted at most once per order and never goes negative.
     */
    public void deductForConfirmedOrder(Order order, String actorUid) {
        if (order == null || order.isInventoryDeducted()) {
            return;
        }
        List<Recipe> restaurantRecipes = inventoryRepository.findRecipesByRestaurant(order.getRestaurantId());
        if (restaurantRecipes.isEmpty()) {
            return;
        }
        Map<String, Double> totalDeductions = new LinkedHashMap<>();
        for (OrderItemSnapshot snap : order.getItemsSnapshot()) {
            restaurantRecipes.stream()
                    .filter(r -> snap.getMenuItemId().equals(r.getMenuItemId()))
                    .findFirst()
                    .ifPresent(recipe -> {
                        for (Recipe.RecipeIngredient ri : recipe.getIngredients()) {
                            double qty = MoneyUtils.round(ri.getQuantityPerUnit() * snap.getQuantity());
                            totalDeductions.merge(ri.getIngredientId(), qty, Double::sum);
                        }
                    });
        }
        if (totalDeductions.isEmpty()) {
            return;
        }

        inventoryRepository.runInTransaction(tx -> {
            DocumentReference orderRef = inventoryRepository.db().collection(OrderRepository.COLLECTION).document(order.getId());
            DocumentSnapshot orderSnap = tx.get(orderRef).get();
            if (orderSnap.exists()) {
                Order latestOrder = orderSnap.toObject(Order.class);
                if (latestOrder != null && latestOrder.isInventoryDeducted()) {
                    return null;
                }
            }

            Map<String, Ingredient> loadedIngredients = new LinkedHashMap<>();
            for (Map.Entry<String, Double> entry : totalDeductions.entrySet()) {
                DocumentReference ingRef = inventoryRepository.db()
                        .collection(InventoryRepository.INGREDIENTS).document(entry.getKey());
                DocumentSnapshot ingSnap = tx.get(ingRef).get();
                if (!ingSnap.exists()) continue;
                Ingredient ing = ingSnap.toObject(Ingredient.class);
                if (ing == null) continue;
                double remaining = MoneyUtils.round(ing.getCurrentStock() - entry.getValue());
                if (remaining < 0) {
                    throw new BadRequestException("INSUFFICIENT_STOCK",
                            "Insufficient ingredient stock for " + ing.getName());
                }
                ing.setCurrentStock(remaining);
                ing.setUpdatedAt(System.currentTimeMillis());
                loadedIngredients.put(entry.getKey(), ing);
            }

            for (Map.Entry<String, Ingredient> entry : loadedIngredients.entrySet()) {
                DocumentReference ingRef = inventoryRepository.db()
                        .collection(InventoryRepository.INGREDIENTS).document(entry.getKey());
                tx.set(ingRef, entry.getValue());

                InventoryTransaction logTx = new InventoryTransaction();
                logTx.setId(IdGenerator.shortId("itx"));
                logTx.setRestaurantId(order.getRestaurantId());
                logTx.setIngredientId(entry.getKey());
                logTx.setIngredientName(entry.getValue().getName());
                logTx.setTransactionType(InventoryTransactionType.ORDER_DEDUCTION);
                logTx.setQuantityDelta(-totalDeductions.get(entry.getKey()));
                logTx.setStockAfter(entry.getValue().getCurrentStock());
                logTx.setReferenceOrderId(order.getId());
                logTx.setNote("Order " + order.getOrderNumber());
                logTx.setCreatedBy(actorUid);
                logTx.setCreatedAt(System.currentTimeMillis());
                DocumentReference txRef = inventoryRepository.db()
                        .collection(InventoryRepository.TRANSACTIONS).document(logTx.getId());
                tx.set(txRef, logTx);
            }

            tx.update(orderRef, "inventoryDeducted", true, "updatedAt", System.currentTimeMillis());
            return null;
        });
        order.setInventoryDeducted(true);
    }

    private InventoryTransaction recordManualTx(
            String restaurantId,
            Ingredient ing,
            InventoryTransactionType type,
            double delta,
            String note,
            String actorUid) {
        InventoryTransaction tx = new InventoryTransaction();
        tx.setId(IdGenerator.shortId("itx"));
        tx.setRestaurantId(restaurantId);
        tx.setIngredientId(ing.getId());
        tx.setIngredientName(ing.getName());
        tx.setTransactionType(type);
        tx.setQuantityDelta(MoneyUtils.round(delta));
        tx.setStockAfter(ing.getCurrentStock());
        tx.setNote(note);
        tx.setCreatedBy(actorUid);
        tx.setCreatedAt(System.currentTimeMillis());
        return inventoryRepository.saveTransaction(tx);
    }

    private void applyIngredient(Ingredient ing, IngredientRequest req) {
        ing.setName(req.getName().trim());
        ing.setUnit(req.getUnit().trim());
        ing.setCurrentStock(MoneyUtils.nonNegative(req.getCurrentStock()));
        ing.setMinimumStock(MoneyUtils.nonNegative(req.getMinimumStock()));
        ing.setPurchasePrice(MoneyUtils.nonNegative(req.getPurchasePrice()));
        ing.setSupplierName(req.getSupplierName());
        ing.setSupplierContact(req.getSupplierContact());
        ing.setExpiryDate(req.getExpiryDate());
    }
}
