package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.CartItemAddRequest;
import com.foodspot.dto.CartItemUpdateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.CartRepository;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CartService {

    private final CartRepository cartRepository;
    private final MenuRepository menuRepository;
    private final RestaurantService restaurantService;
    private final AppProperties properties;
    private UserRepository userRepository;

    public CartService(
            CartRepository cartRepository,
            MenuRepository menuRepository,
            RestaurantService restaurantService,
            AppProperties properties) {
        this.cartRepository = cartRepository;
        this.menuRepository = menuRepository;
        this.restaurantService = restaurantService;
        this.properties = properties;
    }

    @Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    private void ensurePureCustomerIfLoaded(String uid) {
        if (userRepository == null) return;
        userRepository.findByUid(uid).ifPresent(profile -> {
            boolean hasNonCustomer = profile.getRoles() != null
                    && profile.getRoles().stream().anyMatch(r -> r != UserRole.CUSTOMER);
            if (hasNonCustomer) {
                throw new ForbiddenException(
                        "Owner, Kitchen Staff, and Admin accounts cannot add items to a customer cart. Use a separate Customer account or guest Table QR checkout.");
            }
        });
    }

    public Map<String, Object> getCartSummary(String uid, OrderType orderType) {
        Optional<Cart> headerOpt = cartRepository.findCartHeader(uid);
        if (headerOpt.isEmpty() || headerOpt.get().getRestaurantId() == null) {
            return Map.of(
                    "restaurantId", "",
                    "restaurantName", "",
                    "items", List.of(),
                    "subtotal", 0.0,
                    "tax", 0.0,
                    "deliveryFee", 0.0,
                    "packagingFee", 0.0,
                    "total", 0.0
            );
        }
        Cart cart = headerOpt.get();
        List<CartItem> items = cartRepository.findCartItems(uid);
        double subtotal = 0.0;
        for (CartItem ci : items) {
            // Recompute from authoritative Firestore menu item price if still present
            Optional<MenuItem> liveItem = menuRepository.findItemById(cart.getRestaurantId(), ci.getMenuItemId());
            if (liveItem.isPresent()) {
                double unitPrice = calculateUnitPrice(liveItem.get(), ci.getSelectedCustomizationIds(), ci.getSelectedAddOnIds());
                ci.setComputedUnitPrice(unitPrice);
                ci.setComputedLineTotal(MoneyUtils.round(unitPrice * ci.getQuantity()));
            }
            subtotal += ci.getComputedLineTotal();
        }
        subtotal = MoneyUtils.round(subtotal);

        Restaurant restaurant = restaurantService.getPublicById(cart.getRestaurantId());
        OrderType type = orderType != null ? orderType : OrderType.DELIVERY;
        Restaurant.DeliverySettings ds = restaurant.getDeliverySettings() != null
                ? restaurant.getDeliverySettings()
                : new Restaurant.DeliverySettings();
        double deliveryFee = type == OrderType.DELIVERY ? ds.getDeliveryFee() : 0.0;
        double packagingFee = (type == OrderType.DINE_IN || type == OrderType.ADVANCE_DINE_IN) ? 0.0 : ds.getPackagingFee();
        double tax = MoneyUtils.round(subtotal * (properties.getTaxRatePercent() / 100.0));
        double total = MoneyUtils.round(subtotal + tax + deliveryFee + packagingFee);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("restaurantId", cart.getRestaurantId());
        summary.put("restaurantName", cart.getRestaurantName());
        summary.put("items", items);
        summary.put("subtotal", subtotal);
        summary.put("tax", tax);
        summary.put("deliveryFee", deliveryFee);
        summary.put("packagingFee", packagingFee);
        summary.put("total", total);
        return summary;
    }

    public Map<String, Object> addItem(String uid, CartItemAddRequest req) {
        ensurePureCustomerIfLoaded(uid);
        Restaurant restaurant = restaurantService.getPublicById(req.getRestaurantId());
        if (!restaurantService.isAcceptingOrdersNow(restaurant)) {
            throw new BadRequestException("RESTAURANT_CLOSED", "This restaurant is not accepting orders right now");
        }
        MenuItem menuItem = menuRepository.findItemById(req.getRestaurantId(), req.getMenuItemId())
                .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        if (menuItem.getAvailability() != MenuItemAvailability.AVAILABLE) {
            throw new BadRequestException("ITEM_UNAVAILABLE", "This food item is currently unavailable");
        }

        Optional<Cart> headerOpt = cartRepository.findCartHeader(uid);
        List<CartItem> existingItems = cartRepository.findCartItems(uid);
        if (headerOpt.isPresent()
                && headerOpt.get().getRestaurantId() != null
                && !headerOpt.get().getRestaurantId().equals(req.getRestaurantId())
                && !existingItems.isEmpty()) {
            if (!req.isReplaceExisting()) {
                throw new ConflictException("CART_RESTAURANT_CONFLICT",
                        "Your cart already contains items from " + headerOpt.get().getRestaurantName()
                                + ". Clear cart and add items from " + restaurant.getName() + "?");
            }
            cartRepository.clearCart(uid);
        }

        Cart header = new Cart();
        header.setUid(uid);
        header.setRestaurantId(restaurant.getId());
        header.setRestaurantName(restaurant.getName());
        header.setUpdatedAt(System.currentTimeMillis());
        cartRepository.saveCartHeader(header);

        double unitPrice = calculateUnitPrice(menuItem, req.getSelectedCustomizationIds(), req.getSelectedAddOnIds());
        CartItem cartItem = new CartItem();
        cartItem.setId(IdGenerator.shortId("ci"));
        cartItem.setMenuItemId(menuItem.getId());
        cartItem.setMenuItemName(menuItem.getName());
        cartItem.setImageUrl(menuItem.getImageUrl());
        cartItem.setQuantity(req.getQuantity());
        cartItem.setSelectedCustomizationIds(req.getSelectedCustomizationIds());
        cartItem.setSelectedAddOnIds(req.getSelectedAddOnIds());
        cartItem.setSpiceLevel(req.getSpiceLevel());
        cartItem.setInstructions(req.getInstructions());
        cartItem.setComputedUnitPrice(unitPrice);
        cartItem.setComputedLineTotal(MoneyUtils.round(unitPrice * req.getQuantity()));
        cartRepository.saveCartItem(uid, cartItem);

        return getCartSummary(uid, OrderType.DELIVERY);
    }

    public Map<String, Object> updateItem(String uid, String cartItemId, CartItemUpdateRequest req) {
        Cart header = cartRepository.findCartHeader(uid)
                .orElseThrow(() -> new ResourceNotFoundException("Cart is empty"));
        CartItem item = cartRepository.findCartItem(uid, cartItemId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found"));
        MenuItem menuItem = menuRepository.findItemById(header.getRestaurantId(), item.getMenuItemId())
                .orElseThrow(() -> new ResourceNotFoundException("Menu item no longer exists"));

        item.setQuantity(req.getQuantity());
        if (req.getSelectedCustomizationIds() != null) {
            item.setSelectedCustomizationIds(req.getSelectedCustomizationIds());
        }
        if (req.getSelectedAddOnIds() != null) {
            item.setSelectedAddOnIds(req.getSelectedAddOnIds());
        }
        if (req.getSpiceLevel() != null) {
            item.setSpiceLevel(req.getSpiceLevel());
        }
        if (req.getInstructions() != null) {
            item.setInstructions(req.getInstructions());
        }
        double unitPrice = calculateUnitPrice(menuItem, item.getSelectedCustomizationIds(), item.getSelectedAddOnIds());
        item.setComputedUnitPrice(unitPrice);
        item.setComputedLineTotal(MoneyUtils.round(unitPrice * item.getQuantity()));
        cartRepository.saveCartItem(uid, item);

        return getCartSummary(uid, OrderType.DELIVERY);
    }

    public Map<String, Object> removeItem(String uid, String cartItemId) {
        cartRepository.deleteCartItem(uid, cartItemId);
        if (cartRepository.findCartItems(uid).isEmpty()) {
            cartRepository.clearCart(uid);
        }
        return getCartSummary(uid, OrderType.DELIVERY);
    }

    public void clearCart(String uid) {
        cartRepository.clearCart(uid);
    }

    public double calculateUnitPrice(MenuItem menuItem, List<String> customizationIds, List<String> addOnIds) {
        double unit = menuItem.getPrice();
        Set<String> custSet = customizationIds == null ? Set.of() : new HashSet<>(customizationIds);
        for (MenuItem.CustomizationGroup group : menuItem.getCustomizationGroups()) {
            List<MenuItem.CustomizationOption> selectedInGroup = group.getOptions().stream()
                    .filter(opt -> custSet.contains(opt.getId()))
                    .toList();
            if (group.isRequired() && selectedInGroup.isEmpty()) {
                throw new BadRequestException("MISSING_CUSTOMIZATION", "Please select an option for " + group.getName());
            }
            if (!group.isMultiSelect() && selectedInGroup.size() > 1) {
                throw new BadRequestException("INVALID_CUSTOMIZATION", "Only one option allowed for " + group.getName());
            }
            for (MenuItem.CustomizationOption opt : selectedInGroup) {
                unit += opt.getPriceDelta();
            }
        }
        Set<String> addOnSet = addOnIds == null ? Set.of() : new HashSet<>(addOnIds);
        for (MenuItem.AddOnItem addOn : menuItem.getAddOns()) {
            if (addOnSet.contains(addOn.getId())) {
                if (!addOn.isAvailable()) {
                    throw new BadRequestException("ADDON_UNAVAILABLE", "Add-on '" + addOn.getName() + "' is unavailable");
                }
                unit += addOn.getPrice();
            }
        }
        return MoneyUtils.nonNegative(unit);
    }
}
