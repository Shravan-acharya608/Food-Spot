package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.CartItemAddRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.model.*;
import com.foodspot.repository.CartRepository;
import com.foodspot.repository.CouponRepository;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.CartService;
import com.foodspot.service.CouponService;
import com.foodspot.service.RestaurantService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartAndCouponServiceTest {

    @Mock private CartRepository cartRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private RestaurantService restaurantService;
    @Mock private CouponRepository couponRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private PermissionGuard permissionGuard;

    @Test
    void cartRejectsDifferentRestaurantUnlessReplaceConfirmedAndRecalculatesPrice() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);

        Restaurant restB = new Restaurant();
        restB.setId("rest_B");
        restB.setName("Bistro B");
        restB.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        restB.setActive(true);

        MenuItem burger = new MenuItem();
        burger.setId("item_1");
        burger.setName("Veg Burger");
        burger.setPrice(180.0);
        burger.setAvailability(MenuItemAvailability.AVAILABLE);

        MenuItem.AddOnItem cheese = new MenuItem.AddOnItem();
        cheese.setId("add_cheese");
        cheese.setName("Extra Cheese");
        cheese.setPrice(40.0);
        cheese.setAvailable(true);
        burger.setAddOns(List.of(cheese));

        Cart existingHeader = new Cart();
        existingHeader.setUid("u1");
        existingHeader.setRestaurantId("rest_A");
        existingHeader.setRestaurantName("Cafe A");

        CartItem existingItem = new CartItem();
        existingItem.setId("ci_old");

        when(restaurantService.getPublicById("rest_B")).thenReturn(restB);
        when(restaurantService.isAcceptingOrdersNow(restB)).thenReturn(true);
        when(menuRepository.findItemById("rest_B", "item_1")).thenReturn(Optional.of(burger));
        when(cartRepository.findCartHeader("u1")).thenReturn(Optional.of(existingHeader));
        when(cartRepository.findCartItems("u1")).thenReturn(List.of(existingItem));

        CartItemAddRequest req = new CartItemAddRequest();
        req.setRestaurantId("rest_B");
        req.setMenuItemId("item_1");
        req.setQuantity(2);
        req.setSelectedAddOnIds(List.of("add_cheese"));
        req.setReplaceExisting(false);

        assertThrows(ConflictException.class, () -> cartService.addItem("u1", req));

        double calculated = cartService.calculateUnitPrice(burger, List.of(), List.of("add_cheese"));
        assertEquals(220.0, calculated);
    }

    @Test
    void couponValidationEnforcesExpiryMinOrderAndCapsDiscount() {
        CouponService couponService = new CouponService(couponRepository, orderRepository, permissionGuard);

        Coupon c = new Coupon();
        c.setId("cpn_1");
        c.setRestaurantId("rest_1");
        c.setCode("SAVE20");
        c.setDiscountType(DiscountType.PERCENTAGE);
        c.setDiscountValue(20.0);
        c.setMinimumOrder(200.0);
        c.setMaximumDiscount(100.0);
        c.setUsageLimit(50);
        c.setPerCustomerLimit(1);
        c.setActive(true);
        c.setExpiryDate(System.currentTimeMillis() + 86_400_000L);

        when(couponRepository.findByRestaurantId("rest_1")).thenReturn(List.of(c));
        when(couponRepository.findRedemptionsByCouponId("cpn_1")).thenReturn(List.of());

        // Below minimum order fails
        assertThrows(BadRequestException.class,
                () -> couponService.validateAndComputeDiscount("rest_1", "save20", "cust_1", 150.0));

        // Capped at maximumDiscount (20% of 1000 = 200, capped at 100)
        CouponService.CouponValidationResult res =
                couponService.validateAndComputeDiscount("rest_1", "save20", "cust_1", 1000.0);
        assertEquals(100.0, res.discountAmount());

        // Expired coupon rejected
        c.setExpiryDate(System.currentTimeMillis() - 10_000L);
        assertThrows(BadRequestException.class,
                () -> couponService.validateAndComputeDiscount("rest_1", "save20", "cust_1", 500.0));
    }
}
