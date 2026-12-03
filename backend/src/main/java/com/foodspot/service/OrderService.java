package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.OrderCancelRequest;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.dto.OrderStatusUpdateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.CartRepository;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final MenuRepository menuRepository;
    private final UserRepository userRepository;
    private final RestaurantService restaurantService;
    private final CartService cartService;
    private final CouponService couponService;
    private final QrService qrService;
    private final InventoryService inventoryService;
    private final DeliveryService deliveryService;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;
    private final AuditService auditService;
    private final AppProperties properties;

    public OrderService(
            OrderRepository orderRepository,
            CartRepository cartRepository,
            MenuRepository menuRepository,
            UserRepository userRepository,
            RestaurantService restaurantService,
            CartService cartService,
            CouponService couponService,
            QrService qrService,
            InventoryService inventoryService,
            DeliveryService deliveryService,
            NotificationService notificationService,
            PermissionGuard permissionGuard,
            AuditService auditService,
            AppProperties properties) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
        this.menuRepository = menuRepository;
        this.userRepository = userRepository;
        this.restaurantService = restaurantService;
        this.cartService = cartService;
        this.couponService = couponService;
        this.qrService = qrService;
        this.inventoryService = inventoryService;
        this.deliveryService = deliveryService;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
        this.auditService = auditService;
        this.properties = properties;
    }

    public Order placeOrder(AuthenticatedUser user, OrderCreateRequest req) {
        if (req.getIdempotencyKey() != null && !req.getIdempotencyKey().isBlank()) {
            Optional<Order> existing = orderRepository.findByIdempotencyKey(req.getIdempotencyKey().trim());
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        Cart header = cartRepository.findCartHeader(user.getUid())
                .orElseThrow(() -> new BadRequestException("EMPTY_CART", "Your cart is empty"));
        List<CartItem> cartItems = cartRepository.findCartItems(user.getUid());
        if (cartItems.isEmpty()) {
            throw new BadRequestException("EMPTY_CART", "Your cart is empty");
        }

        Restaurant restaurant = restaurantService.getPublicById(header.getRestaurantId());
        if (!restaurantService.isAcceptingOrdersNow(restaurant)) {
            throw new BadRequestException("RESTAURANT_CLOSED", "Restaurant is not accepting orders currently");
        }

        validateOrderTypeOptions(restaurant, req, user.getUid());

        // Recalculate every single line item from authoritative Firestore menu
        List<OrderItemSnapshot> snapshots = new ArrayList<>();
        double subtotal = 0.0;
        int maxPrep = restaurant.getDeliverySettings().getEstimatedPreparationMinutes();

        for (CartItem ci : cartItems) {
            MenuItem liveItem = menuRepository.findItemById(restaurant.getId(), ci.getMenuItemId())
                    .orElseThrow(() -> new BadRequestException("ITEM_MISSING", "Menu item '" + ci.getMenuItemName() + "' is no longer available"));
            if (liveItem.getAvailability() != MenuItemAvailability.AVAILABLE) {
                throw new BadRequestException("ITEM_UNAVAILABLE", "Menu item '" + liveItem.getName() + "' is currently " + liveItem.getAvailability().name());
            }

            double unitPrice = cartService.calculateUnitPrice(liveItem, ci.getSelectedCustomizationIds(), ci.getSelectedAddOnIds());
            double lineTotal = MoneyUtils.round(unitPrice * ci.getQuantity());
            subtotal += lineTotal;
            maxPrep = Math.max(maxPrep, liveItem.getPreparationTimeMinutes());

            OrderItemSnapshot snap = new OrderItemSnapshot();
            snap.setMenuItemId(liveItem.getId());
            snap.setItemName(liveItem.getName());
            snap.setFoodType(liveItem.getFoodType().name());
            snap.setQuantity(ci.getQuantity());
            snap.setBaseUnitPrice(liveItem.getPrice());
            snap.setEffectiveUnitPrice(unitPrice);
            snap.setLineTotal(lineTotal);
            snap.setCustomizationsSummary(describeCustomizations(liveItem, ci.getSelectedCustomizationIds()));
            snap.setAddOnsSummary(describeAddOns(liveItem, ci.getSelectedAddOnIds()));
            snap.setSpiceLevel(ci.getSpiceLevel());
            snap.setInstructions(ci.getInstructions());
            snapshots.add(snap);
        }

        subtotal = MoneyUtils.round(subtotal);
        if (req.getOrderType() == OrderType.DELIVERY && subtotal < restaurant.getDeliverySettings().getMinimumOrder()) {
            throw new BadRequestException("MIN_ORDER_NOT_MET",
                    "Minimum delivery order is INR " + MoneyUtils.round(restaurant.getDeliverySettings().getMinimumOrder()));
        }

        CouponService.CouponValidationResult couponRes =
                couponService.validateAndComputeDiscount(restaurant.getId(), req.getCouponCode(), user.getUid(), subtotal);
        double discount = couponRes.discountAmount();
        double taxableAmount = MoneyUtils.nonNegative(subtotal - discount);
        double tax = MoneyUtils.round(taxableAmount * (properties.getTaxRatePercent() / 100.0));
        double deliveryFee = req.getOrderType() == OrderType.DELIVERY ? restaurant.getDeliverySettings().getDeliveryFee() : 0.0;
        double packagingFee = req.getOrderType() == OrderType.DINE_IN ? 0.0 : restaurant.getDeliverySettings().getPackagingFee();
        double total = MoneyUtils.nonNegative(taxableAmount + tax + deliveryFee + packagingFee);

        UserProfile profile = user.getProfile();
        long now = System.currentTimeMillis();

        Order order = new Order();
        order.setId(IdGenerator.shortId("ord"));
        order.setOrderNumber(IdGenerator.orderNumber());
        order.setInvoiceNumber(IdGenerator.invoiceNumber());
        order.setCustomerUid(user.getUid());
        order.setCustomerName(profile.getFullName());
        order.setCustomerEmail(profile.getEmail());
        order.setCustomerPhone(profile.getPhone());
        order.setRestaurantId(restaurant.getId());
        order.setRestaurantName(restaurant.getName());
        order.setRestaurantAddress(restaurant.getAddress().getFullAddress());
        order.setRestaurantPhone(restaurant.getContact().getPhone());
        order.setOrderType(req.getOrderType());
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentMethod(req.getPaymentMethod());
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setItemsSnapshot(snapshots);
        order.setSubtotal(subtotal);
        order.setDiscount(discount);
        order.setCouponCode(couponRes.coupon() != null ? couponRes.coupon().getCode() : null);
        order.setTax(tax);
        order.setDeliveryFee(deliveryFee);
        order.setPackagingFee(packagingFee);
        order.setTotal(total);
        order.setDeliveryInstructions(req.getDeliveryInstructions());
        order.setPickupTime(req.getPickupTime());
        order.setSource(req.getSource() != null ? req.getSource() : OrderSource.DIRECT);
        order.setEstimatedPreparationTimeMinutes(maxPrep);
        order.setIdempotencyKey(req.getIdempotencyKey());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        if (req.getOrderType() == OrderType.DELIVERY) {
            UserAddress address = userRepository.findAddressById(user.getUid(), req.getAddressId())
                    .orElseThrow(() -> new BadRequestException("ADDRESS_REQUIRED", "Please select a valid saved delivery address"));
            order.setAddressSnapshot(address);
        } else if (req.getOrderType() == OrderType.DINE_IN) {
            DineInSession session = qrService.validateActiveSession(req.getDineInSessionId());
            if (!restaurant.getId().equals(session.getRestaurantId())) {
                throw new BadRequestException("SESSION_MISMATCH", "Dine-in session does not match this restaurant");
            }
            order.setDineInSessionId(session.getId());
            order.setTableId(session.getTableId());
            order.setTableReference(session.getTableNumber());
            order.setSource(OrderSource.TABLE_QR);
        }

        orderRepository.save(order);
        recordHistory(order.getId(), null, OrderStatus.PLACED, user.getUid(), "Order placed");

        if (couponRes.coupon() != null) {
            couponService.recordRedemption(couponRes.coupon(), user.getUid(), order.getId(), discount);
        }
        if (order.getSource() == OrderSource.TABLE_QR || order.getSource() == OrderSource.RESTAURANT_QR) {
            qrService.recordEvent(restaurant.getId(), order.getTableId(), null, "QR_ORDER_CREATED", order.getSource(), order.getId());
        }

        cartRepository.clearCart(user.getUid());

        notificationService.notifyUser(user.getUid(), "Order Placed: " + order.getOrderNumber(),
                "Your order at " + restaurant.getName() + " has been placed.", "ORDER_PLACED", order.getId());
        notificationService.notifyUser(restaurant.getOwnerUid(), "New Order: " + order.getOrderNumber(),
                "New " + order.getOrderType() + " order worth INR " + total, "NEW_ORDER", order.getId());

        return order;
    }

    public Map<String, Object> getOrderDetails(AuthenticatedUser user, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        boolean isCustomer = user.getUid().equals(order.getCustomerUid());
        boolean isRestaurantStaff = permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_ORDERS)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_KITCHEN);
        boolean isAssignedDelivery = deliveryService.isAssignedDeliveryPartner(user.getUid(), orderId);

        if (!isCustomer && !isRestaurantStaff && !isAssignedDelivery && !user.isAdmin()) {
            throw new ForbiddenException("You do not have access to this order");
        }

        List<OrderStatusHistory> history = orderRepository.findStatusHistory(orderId);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("order", order);
        res.put("statusHistory", history);
        res.put("cancellable", isCustomer && order.getStatus().isCancellableByCustomer());
        deliveryService.findByOrderId(orderId).ifPresent(da -> {
            if (isCustomer) {
                res.put("deliveryOtpHint", da.getDeliveryOtpHintForCustomer());
            }
            res.put("deliveryStatus", da.getStatus());
            res.put("deliveryPartnerName", da.getDeliveryPartnerName());
        });
        return res;
    }

    public List<Order> listCustomerOrders(String customerUid) {
        return orderRepository.findByCustomerUid(customerUid);
    }

    public List<Order> listRestaurantOrders(AuthenticatedUser user, String restaurantId) {
        boolean canManageOrders = permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_ORDERS);
        boolean canKitchen = permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_KITCHEN);
        if (!canManageOrders && !canKitchen && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to view orders for this restaurant");
        }
        return orderRepository.findByRestaurantId(restaurantId);
    }

    public Order updateOrderStatus(AuthenticatedUser user, String orderId, OrderStatusUpdateRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        boolean kitchenTransition = req.getStatus() == OrderStatus.PREPARING
                || req.getStatus() == OrderStatus.READY_FOR_PICKUP
                || req.getStatus() == OrderStatus.READY_FOR_DELIVERY;

        StaffPermission needed = kitchenTransition ? StaffPermission.MANAGE_KITCHEN : StaffPermission.MANAGE_ORDERS;
        boolean allowed = permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), needed)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!allowed && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to update this order");
        }

        OrderStatus current = order.getStatus();
        OrderStatus next = req.getStatus();
        if (!current.canTransitionTo(next)) {
            throw new BadRequestException("INVALID_TRANSITION",
                    "Cannot transition order from " + current + " to " + next);
        }
        if (next == OrderStatus.REJECTED && (req.getReason() == null || req.getReason().isBlank())) {
            throw new BadRequestException("Rejection reason is required");
        }
        if (next == OrderStatus.READY_FOR_PICKUP && order.getOrderType() == OrderType.DELIVERY) {
            throw new BadRequestException("Delivery orders must transition to READY_FOR_DELIVERY");
        }
        if (next == OrderStatus.READY_FOR_DELIVERY && order.getOrderType() != OrderType.DELIVERY) {
            throw new BadRequestException("Non-delivery orders cannot transition to READY_FOR_DELIVERY");
        }

        if (next == OrderStatus.CONFIRMED) {
            inventoryService.deductForConfirmedOrder(order, user.getUid());
        }

        if (req.getEstimatedPreparationTimeMinutes() != null) {
            order.setEstimatedPreparationTimeMinutes(req.getEstimatedPreparationTimeMinutes());
        }
        if (req.getKitchenDelayNote() != null) {
            order.setKitchenDelayNote(req.getKitchenDelayNote());
        }
        if (req.getUnavailableIngredientNote() != null) {
            order.setUnavailableIngredientNote(req.getUnavailableIngredientNote());
        }
        if (next == OrderStatus.REJECTED) {
            order.setRejectionReason(req.getReason());
        }

        order.setStatus(next);
        order.setUpdatedAt(System.currentTimeMillis());
        orderRepository.save(order);
        recordHistory(orderId, current, next, user.getUid(), req.getReason());

        if (next == OrderStatus.READY_FOR_DELIVERY) {
            deliveryService.createAssignmentForOrder(order);
        }
        if (next == OrderStatus.COMPLETED && (order.getSource() == OrderSource.TABLE_QR || order.getSource() == OrderSource.RESTAURANT_QR)) {
            qrService.recordEvent(order.getRestaurantId(), order.getTableId(), null, "QR_ORDER_COMPLETED", order.getSource(), order.getId());
        }

        notificationService.notifyUser(order.getCustomerUid(),
                "Order " + order.getOrderNumber() + ": " + next.name().replace('_', ' '),
                "Your order from " + order.getRestaurantName() + " is now " + next.name().replace('_', ' ').toLowerCase() + ".",
                "ORDER_" + next.name(), orderId);
        auditService.record(user.getUid(), user.getEmail(), "ORDER_STATUS_CHANGE", "ORDER", orderId,
                Map.of("oldStatus", current.name(), "newStatus", next.name()));

        return order;
    }

    public Order cancelByCustomer(AuthenticatedUser user, String orderId, OrderCancelRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!user.getUid().equals(order.getCustomerUid())) {
            throw new ForbiddenException("Cannot cancel another customer's order");
        }
        if (!order.getStatus().isCancellableByCustomer()) {
            throw new BadRequestException("CANCELLATION_NOT_ALLOWED",
                    "Orders can only be cancelled before preparation starts");
        }
        OrderStatus prev = order.getStatus();
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancellationReason(req.getReason());
        order.setUpdatedAt(System.currentTimeMillis());
        orderRepository.save(order);
        recordHistory(orderId, prev, OrderStatus.CANCELLED, user.getUid(), req.getReason());

        notificationService.notifyUser(order.getCustomerUid(), "Order Cancelled",
                "Order " + order.getOrderNumber() + " has been cancelled.", "ORDER_CANCELLED", orderId);
        return order;
    }

    public Map<String, Object> reorderToCart(AuthenticatedUser user, String orderId) {
        Order oldOrder = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!user.getUid().equals(oldOrder.getCustomerUid())) {
            throw new ForbiddenException("Cannot reorder another user's order");
        }
        cartRepository.clearCart(user.getUid());
        for (OrderItemSnapshot snap : oldOrder.getItemsSnapshot()) {
            com.foodspot.dto.CartItemAddRequest add = new com.foodspot.dto.CartItemAddRequest();
            add.setRestaurantId(oldOrder.getRestaurantId());
            add.setMenuItemId(snap.getMenuItemId());
            add.setQuantity(snap.getQuantity());
            add.setSpiceLevel(snap.getSpiceLevel());
            add.setInstructions(snap.getInstructions());
            add.setReplaceExisting(true);
            try {
                cartService.addItem(user.getUid(), add);
            } catch (RuntimeException ignored) {
                // Skip items that became unavailable; remaining items populate cart
            }
        }
        return cartService.getCartSummary(user.getUid(), oldOrder.getOrderType());
    }

    private void validateOrderTypeOptions(Restaurant r, OrderCreateRequest req, String uid) {
        switch (req.getOrderType()) {
            case DELIVERY -> {
                if (!r.getOrderingOptions().isDeliveryAvailable()) {
                    throw new BadRequestException("DELIVERY_UNAVAILABLE", "Delivery is not enabled for this restaurant");
                }
                if (req.getAddressId() == null || req.getAddressId().isBlank()) {
                    throw new BadRequestException("ADDRESS_REQUIRED", "Delivery address is required");
                }
            }
            case TAKEAWAY -> {
                if (!r.getOrderingOptions().isTakeawayAvailable()) {
                    throw new BadRequestException("TAKEAWAY_UNAVAILABLE", "Takeaway is not enabled for this restaurant");
                }
            }
            case DINE_IN -> {
                if (!r.getOrderingOptions().isDineInAvailable()) {
                    throw new BadRequestException("DINE_IN_UNAVAILABLE", "Dine-in ordering is not enabled for this restaurant");
                }
                if (req.getDineInSessionId() == null || req.getDineInSessionId().isBlank()) {
                    throw new BadRequestException("SESSION_REQUIRED", "Active table QR dine-in session is required");
                }
            }
        }
    }

    private List<String> describeCustomizations(MenuItem item, List<String> selectedIds) {
        if (selectedIds == null || selectedIds.isEmpty()) return List.of();
        Set<String> set = new HashSet<>(selectedIds);
        List<String> out = new ArrayList<>();
        for (MenuItem.CustomizationGroup g : item.getCustomizationGroups()) {
            for (MenuItem.CustomizationOption o : g.getOptions()) {
                if (set.contains(o.getId())) {
                    out.add(g.getName() + ": " + o.getName());
                }
            }
        }
        return out;
    }

    private List<String> describeAddOns(MenuItem item, List<String> selectedIds) {
        if (selectedIds == null || selectedIds.isEmpty()) return List.of();
        Set<String> set = new HashSet<>(selectedIds);
        List<String> out = new ArrayList<>();
        for (MenuItem.AddOnItem a : item.getAddOns()) {
            if (set.contains(a.getId())) {
                out.add(a.getName());
            }
        }
        return out;
    }

    private void recordHistory(String orderId, OrderStatus oldStatus, OrderStatus newStatus, String changedBy, String reason) {
        OrderStatusHistory entry = new OrderStatusHistory();
        entry.setId(IdGenerator.shortId("osh"));
        entry.setOldStatus(oldStatus);
        entry.setNewStatus(newStatus);
        entry.setChangedBy(changedBy);
        entry.setReason(reason);
        entry.setTimestamp(System.currentTimeMillis());
        orderRepository.addStatusHistory(orderId, entry);
    }
}
