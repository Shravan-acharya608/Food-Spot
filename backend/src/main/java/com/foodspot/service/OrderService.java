package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.dto.GuestTableOrderRequest;
import com.foodspot.dto.OrderArrivalRequest;
import com.foodspot.dto.OrderCancelRequest;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.dto.OrderScheduleAdjustRequest;
import com.foodspot.dto.OrderStatusUpdateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.CartRepository;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PlatformConfigRepository;
import com.foodspot.repository.PreparationScheduleRepository;
import com.foodspot.repository.ReservationRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import com.foodspot.utility.PaymentModePolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {

    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a");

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

    private PreparationSchedulerService preparationSchedulerService;
    private KitchenAssistantService kitchenAssistantService;
    private ReservationRepository reservationRepository;
    private PreparationScheduleRepository scheduleRepository;
    private PlatformConfigRepository platformConfigRepository;

    // Constructor preserved for unit-test backwards compatibility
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

    @Autowired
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
            AppProperties properties,
            PreparationSchedulerService preparationSchedulerService,
            KitchenAssistantService kitchenAssistantService,
            ReservationRepository reservationRepository,
            PreparationScheduleRepository scheduleRepository) {
        this(orderRepository, cartRepository, menuRepository, userRepository, restaurantService,
                cartService, couponService, qrService, inventoryService, deliveryService,
                notificationService, permissionGuard, auditService, properties);
        this.preparationSchedulerService = preparationSchedulerService;
        this.kitchenAssistantService = kitchenAssistantService;
        this.reservationRepository = reservationRepository;
        this.scheduleRepository = scheduleRepository;
    }

    @Autowired(required = false)
    public void setPlatformConfigRepository(PlatformConfigRepository platformConfigRepository) {
        this.platformConfigRepository = platformConfigRepository;
    }

    public Order placeOrder(AuthenticatedUser user, OrderCreateRequest req) {
        if (!user.isPureCustomer()) {
            throw new com.foodspot.exception.ForbiddenException(
                    "Owner, Kitchen Staff, and Admin accounts cannot place customer orders. Use guest Table QR checkout or a separate Customer account.");
        }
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
        int maxDishPrep = -1;

        for (CartItem ci : cartItems) {
            MenuItem liveItem = menuRepository.findItemById(restaurant.getId(), ci.getMenuItemId())
                    .orElseThrow(() -> new BadRequestException("ITEM_MISSING", "Menu item '" + ci.getMenuItemName() + "' is no longer available"));
            if (liveItem.getAvailability() != MenuItemAvailability.AVAILABLE) {
                throw new BadRequestException("ITEM_UNAVAILABLE", "Menu item '" + liveItem.getName() + "' is currently " + liveItem.getAvailability().name());
            }

            double unitPrice = cartService.calculateUnitPrice(liveItem, ci.getSelectedCustomizationIds(), ci.getSelectedAddOnIds());
            double lineTotal = MoneyUtils.round(unitPrice * ci.getQuantity());
            subtotal += lineTotal;
            int itemPrep = Math.max(0, liveItem.getPreparationTimeMinutes());
            maxDishPrep = Math.max(maxDishPrep, itemPrep);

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
            snap.setPreparationTimeMinutes(itemPrep);
            snapshots.add(snap);
        }

        subtotal = MoneyUtils.round(subtotal);
        int maxPrep = maxDishPrep >= 0
                ? maxDishPrep
                : Math.max(0, restaurant.getDeliverySettings().getEstimatedPreparationMinutes());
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
        boolean isDineInLike = req.getOrderType() == OrderType.DINE_IN || req.getOrderType() == OrderType.ADVANCE_DINE_IN;
        double packagingFee = isDineInLike ? 0.0 : restaurant.getDeliverySettings().getPackagingFee();
        double total = MoneyUtils.nonNegative(taxableAmount + tax + deliveryFee + packagingFee);

        UserProfile profile = user.getProfile();
        long now = System.currentTimeMillis();

        boolean isAdvance = Boolean.TRUE.equals(req.getAdvanceOrder()) || req.getOrderType() == OrderType.ADVANCE_DINE_IN;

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
        order.setStatus(OrderStatus.AWAITING_PAYMENT);
        order.setPaymentMethod(req.getPaymentMethod());
        order.setPaymentChannel(req.getPaymentChannel());
        order.setPayOnArrivalNotice(false);
        order.setPaymentStatus(PaymentStatus.PENDING);
        if (req.getCustomerArrivalMessage() != null && !req.getCustomerArrivalMessage().isBlank()) {
            order.setCustomerArrivalMessage(req.getCustomerArrivalMessage().trim());
        }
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
        order.setAdvanceOrder(isAdvance);
        order.setSource(req.getSource() != null ? req.getSource() : (isAdvance ? OrderSource.ADVANCE_ORDER : OrderSource.DIRECT));
        order.setEstimatedPreparationTimeMinutes(maxPrep);
        order.setIdempotencyKey(req.getIdempotencyKey());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        if (isAdvance) {
            if (req.getExpectedArrivalTime() == null || req.getExpectedArrivalTime().isBlank()) {
                throw new BadRequestException("ARRIVAL_TIME_REQUIRED", "Please select your expected arrival time for an advance order");
            }
            ZoneId displayZone = restaurantService.resolveZone(restaurant);
            long arrivalMs = parseArrivalTimeMs(req.getExpectedArrivalTime(), now, displayZone);
            restaurantService.validateArrivalTimestamp(restaurant, arrivalMs, now);
            order.setExpectedArrivalAt(arrivalMs);
            order.setExpectedArrivalDisplay(Instant.ofEpochMilli(arrivalMs).atZone(displayZone).toLocalDateTime().format(DISPLAY_FMT));
        }

        if (req.getLinkedReservationId() != null && !req.getLinkedReservationId().isBlank() && reservationRepository != null) {
            Reservation res = reservationRepository.findById(req.getLinkedReservationId().trim())
                    .orElseThrow(() -> new BadRequestException("INVALID_RESERVATION", "Linked reservation not found"));
            if (!user.getUid().equals(res.getCustomerUid()) && !user.isAdmin()) {
                throw new ForbiddenException("Cannot link another customer's reservation");
            }
            if (!restaurant.getId().equals(res.getRestaurantId())) {
                throw new BadRequestException("RESERVATION_MISMATCH", "Reservation is for a different restaurant");
            }
            if (res.getStatus() == ReservationStatus.CANCELLED || res.getStatus() == ReservationStatus.REJECTED) {
                throw new BadRequestException("RESERVATION_INACTIVE", "Cannot link an inactive or cancelled reservation");
            }
            order.setLinkedReservationId(res.getId());
            order.setLinkedReservationCode(res.getReservationCode());
            if (res.getTableId() != null && !res.getTableId().isBlank()) {
                order.setTableId(res.getTableId());
                order.setTableReference(res.getTableNumber());
            }
        }

        if (req.getOrderType() == OrderType.DELIVERY) {
            UserAddress address = userRepository.findAddressById(user.getUid(), req.getAddressId())
                    .orElseThrow(() -> new BadRequestException("ADDRESS_REQUIRED", "Please select a valid saved delivery address"));
            order.setAddressSnapshot(address);
        } else if (req.getOrderType() == OrderType.DINE_IN) {
            DineInSession session;
            if (req.getDineInSessionId() != null && !req.getDineInSessionId().isBlank()) {
                session = qrService.validateActiveSession(req.getDineInSessionId());
                if (!restaurant.getId().equals(session.getRestaurantId())) {
                    throw new BadRequestException("SESSION_MISMATCH", "Dine-in session does not match this restaurant");
                }
                if (session.getCustomerUid() != null && !session.getCustomerUid().equals(user.getUid())
                        && !permissionGuard.hasRestaurantAccess(user, restaurant.getId(), StaffPermission.MANAGE_TABLES)) {
                    throw new ForbiddenException("This dine-in table session belongs to another customer");
                }
            } else {
                DineInSessionRequest sReq = new DineInSessionRequest();
                sReq.setRestaurantId(restaurant.getId());
                sReq.setTableId(req.getTableId());
                sReq.setTableNumber(req.getTableNumber());
                sReq.setReservationId(req.getLinkedReservationId());
                session = qrService.openOrResumeDineInSession(sReq, user);
            }
            order.setDineInSessionId(session.getId());
            order.setTableId(session.getTableId());
            order.setTableReference(session.getTableNumber());
            if (order.getSource() == OrderSource.DIRECT) {
                order.setSource(session.getQrToken() != null ? OrderSource.TABLE_QR : OrderSource.RESTAURANT_QR);
            }
        } else if (req.getOrderType() == OrderType.ADVANCE_DINE_IN) {
            if ((req.getTableId() != null && !req.getTableId().isBlank()) || (req.getTableNumber() != null && !req.getTableNumber().isBlank())) {
                order.setTableId(req.getTableId());
                order.setTableReference(req.getTableNumber());
            }
        }

        // Preview prep timings without activating kitchen preparation schedule until payment succeeds
        if (isAdvance) {
            order.setScheduledPrepStartAt(Math.max(now, order.getExpectedArrivalAt() - maxPrep * 60_000L));
            order.setEstimatedReadyAt(Math.max(order.getExpectedArrivalAt(), now + maxPrep * 60_000L));
        } else {
            order.setScheduledPrepStartAt(now);
            order.setEstimatedReadyAt(now + maxPrep * 60_000L);
        }

        orderRepository.save(order);
        recordHistory(order.getId(), null, OrderStatus.AWAITING_PAYMENT, user.getUid(),
                "Order created; awaiting verified online payment");

        return order;
    }

    public Order placeGuestTableOrder(DineInSession session, GuestTableOrderRequest req, AuthenticatedUser optionalUser) {
        if (session == null) {
            throw new BadRequestException("SESSION_REQUIRED", "Select a table or scan the Table QR first");
        }
        if (req.getIdempotencyKey() != null && !req.getIdempotencyKey().isBlank()) {
            Optional<Order> existing = orderRepository.findByIdempotencyKey(req.getIdempotencyKey().trim());
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        PaymentMethod method = req.getPaymentMethod() != null ? req.getPaymentMethod() : PaymentMethod.ONLINE_RAZORPAY;
        validatePaymentMethodOnlineOnly(method);

        Restaurant restaurant = restaurantService.getPublicById(session.getRestaurantId());
        if (!restaurantService.isAcceptingOrdersNow(restaurant)) {
            throw new BadRequestException("RESTAURANT_CLOSED", "Restaurant is not accepting orders currently");
        }
        if (!restaurant.getOrderingOptions().isDineInAvailable()) {
            throw new BadRequestException("DINE_IN_UNAVAILABLE", "Dine-in ordering is not enabled for this restaurant");
        }

        List<OrderItemSnapshot> snapshots = new ArrayList<>();
        double subtotal = 0.0;
        int maxDishPrep = -1;

        for (GuestTableOrderRequest.ItemLine line : req.getItems()) {
            MenuItem liveItem = menuRepository.findItemById(restaurant.getId(), line.getMenuItemId())
                    .orElseThrow(() -> new BadRequestException("ITEM_MISSING", "Menu item is no longer available"));
            if (liveItem.getAvailability() != MenuItemAvailability.AVAILABLE) {
                throw new BadRequestException("ITEM_UNAVAILABLE", "Menu item '" + liveItem.getName() + "' is currently " + liveItem.getAvailability().name());
            }
            double unitPrice = cartService.calculateUnitPrice(liveItem, line.getSelectedCustomizationIds(), line.getSelectedAddOnIds());
            double lineTotal = MoneyUtils.round(unitPrice * line.getQuantity());
            subtotal += lineTotal;
            int itemPrep = Math.max(0, liveItem.getPreparationTimeMinutes());
            maxDishPrep = Math.max(maxDishPrep, itemPrep);

            OrderItemSnapshot snap = new OrderItemSnapshot();
            snap.setMenuItemId(liveItem.getId());
            snap.setItemName(liveItem.getName());
            snap.setFoodType(liveItem.getFoodType().name());
            snap.setQuantity(line.getQuantity());
            snap.setBaseUnitPrice(liveItem.getPrice());
            snap.setEffectiveUnitPrice(unitPrice);
            snap.setLineTotal(lineTotal);
            snap.setCustomizationsSummary(describeCustomizations(liveItem, line.getSelectedCustomizationIds()));
            snap.setAddOnsSummary(describeAddOns(liveItem, line.getSelectedAddOnIds()));
            snap.setSpiceLevel(line.getSpiceLevel());
            snap.setInstructions(line.getInstructions());
            snap.setPreparationTimeMinutes(itemPrep);
            snapshots.add(snap);
        }

        subtotal = MoneyUtils.round(subtotal);
        int maxPrep = maxDishPrep >= 0
                ? maxDishPrep
                : Math.max(0, restaurant.getDeliverySettings().getEstimatedPreparationMinutes());
        double tax = MoneyUtils.round(subtotal * (properties.getTaxRatePercent() / 100.0));
        double total = MoneyUtils.nonNegative(subtotal + tax);

        long now = System.currentTimeMillis();
        String actorUid = optionalUser != null ? optionalUser.getUid() : ("guest_" + session.getId());
        String actorName = (req.getGuestName() != null && !req.getGuestName().isBlank())
                ? req.getGuestName().trim()
                : (optionalUser != null ? optionalUser.getProfile().getFullName() : "Table " + session.getTableNumber() + " Guest");
        String actorPhone = (req.getGuestPhone() != null && !req.getGuestPhone().isBlank())
                ? req.getGuestPhone().trim()
                : (optionalUser != null ? optionalUser.getProfile().getPhone() : null);

        Order order = new Order();
        order.setId(IdGenerator.shortId("ord"));
        order.setOrderNumber(IdGenerator.orderNumber());
        order.setInvoiceNumber(IdGenerator.invoiceNumber());
        order.setCustomerUid(actorUid);
        order.setCustomerName(actorName);
        order.setCustomerEmail(optionalUser != null ? optionalUser.getEmail() : null);
        order.setCustomerPhone(actorPhone);
        order.setRestaurantId(restaurant.getId());
        order.setRestaurantName(restaurant.getName());
        order.setRestaurantAddress(restaurant.getAddress().getFullAddress());
        order.setRestaurantPhone(restaurant.getContact().getPhone());
        order.setOrderType(OrderType.DINE_IN);
        order.setStatus(OrderStatus.AWAITING_PAYMENT);
        order.setPaymentMethod(method);
        order.setPaymentChannel(req.getPaymentChannel());
        order.setPayOnArrivalNotice(false);
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setItemsSnapshot(snapshots);
        order.setSubtotal(subtotal);
        order.setDiscount(0.0);
        order.setTax(tax);
        order.setDeliveryFee(0.0);
        order.setPackagingFee(0.0);
        order.setTotal(total);
        order.setDeliveryInstructions(req.getInstructions());
        order.setAdvanceOrder(false);
        order.setSource(session.getQrToken() != null ? OrderSource.TABLE_QR : OrderSource.RESTAURANT_QR);
        order.setDineInSessionId(session.getId());
        order.setTableId(session.getTableId());
        order.setTableReference(session.getTableNumber());
        order.setEstimatedPreparationTimeMinutes(maxPrep);
        order.setScheduledPrepStartAt(now);
        order.setEstimatedReadyAt(now + maxPrep * 60_000L);
        order.setIdempotencyKey(req.getIdempotencyKey());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        orderRepository.save(order);
        recordHistory(order.getId(), null, OrderStatus.AWAITING_PAYMENT, actorUid,
                "Table QR order created; awaiting verified online payment");
        return order;
    }

    public Order confirmOrderAfterVerifiedPayment(Order order, PaymentRecord payment, long verifiedAt) {
        if (order == null || payment == null || payment.getStatus() != PaymentStatus.SUCCESS) {
            return order;
        }
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            if (order.getPaymentStatus() != PaymentStatus.SUCCESS) {
                order.setPaymentStatus(PaymentStatus.SUCCESS);
                order.setUpdatedAt(verifiedAt);
                orderRepository.save(order);
            }
            return order;
        }

        Restaurant restaurant = restaurantService.getPublicByIdOptional(order.getRestaurantId()).orElse(null);
        boolean isAdvance = order.isAdvanceOrder();
        order.setPaymentStatus(PaymentStatus.SUCCESS);
        order.setPayOnArrivalNotice(false);

        if (preparationSchedulerService != null) {
            PreparationSchedule schedule = preparationSchedulerService.scheduleOrder(restaurant, order, verifiedAt);
            OrderStatus nextStatus = (isAdvance && order.getScheduledPrepStartAt() > verifiedAt + 120_000L)
                    ? OrderStatus.SCHEDULED
                    : OrderStatus.PLACED;
            order.setStatus(nextStatus);
            if (schedule != null) {
                schedule.setStatus("SCHEDULED");
                preparationSchedulerService.updateScheduleStatus(order);
            }
        } else if (isAdvance) {
            long prepMins = Math.max(0, order.getEstimatedPreparationTimeMinutes());
            order.setScheduledPrepStartAt(Math.max(verifiedAt, order.getExpectedArrivalAt() - prepMins * 60_000L));
            order.setEstimatedReadyAt(Math.max(order.getExpectedArrivalAt(), verifiedAt + prepMins * 60_000L));
            order.setStatus(order.getScheduledPrepStartAt() > verifiedAt + 120_000L ? OrderStatus.SCHEDULED : OrderStatus.PLACED);
        } else {
            order.setStatus(OrderStatus.PLACED);
            order.setScheduledPrepStartAt(verifiedAt);
            order.setEstimatedReadyAt(verifiedAt + order.getEstimatedPreparationTimeMinutes() * 60_000L);
        }

        order.setUpdatedAt(verifiedAt);
        orderRepository.save(order);

        recordHistory(order.getId(), OrderStatus.AWAITING_PAYMENT, order.getStatus(), order.getCustomerUid(),
                "Verified payment confirmed (" + payment.getGateway() + ")");

        if (order.getCouponCode() != null && !order.getCouponCode().isBlank() && order.getDiscount() > 0) {
            try {
                CouponService.CouponValidationResult res =
                        couponService.validateAndComputeDiscount(order.getRestaurantId(), order.getCouponCode(), order.getCustomerUid(), order.getSubtotal());
                if (res.coupon() != null) {
                    couponService.recordRedemption(res.coupon(), order.getCustomerUid(), order.getId(), order.getDiscount());
                }
            } catch (Exception ignored) {}
        }

        if (order.getSource() == OrderSource.TABLE_QR || order.getSource() == OrderSource.RESTAURANT_QR) {
            qrService.recordEvent(order.getRestaurantId(), order.getTableId(), null, "QR_ORDER_CREATED", order.getSource(), order.getId());
        }

        if (order.getCustomerUid() != null && !order.getCustomerUid().startsWith("guest_")) {
            cartRepository.clearCart(order.getCustomerUid());
        }

        notificationService.notifyUser(order.getCustomerUid(), "Order Confirmed: " + order.getOrderNumber(),
                "Payment verified for " + order.getRestaurantName() + ". Your order is confirmed!", "ORDER_CONFIRMED", order.getId());

        if (kitchenAssistantService != null) {
            kitchenAssistantService.announceNewOrder(order, restaurant);
        } else if (restaurant != null) {
            notificationService.notifyUser(restaurant.getOwnerUid(), "New Paid Order: " + order.getOrderNumber(),
                    "Verified online order worth INR " + order.getTotal(), "NEW_ORDER", order.getId());
        }
        return order;
    }

    public Map<String, Object> confirmArrivalAndAssignTable(AuthenticatedUser user, String orderId, OrderArrivalRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        boolean isCustomer = user.getUid().equals(order.getCustomerUid());
        boolean isStaff = permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_ORDERS)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_KITCHEN)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_TABLES);
        if (!isCustomer && !isStaff && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to confirm arrival for this order");
        }
        if (order.getStatus().isTerminal()) {
            throw new BadRequestException("ORDER_TERMINAL", "This order is already " + order.getStatus().name());
        }
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT || order.getPaymentStatus() != PaymentStatus.SUCCESS) {
            throw new BadRequestException("PAYMENT_REQUIRED", "Complete verified online payment before assigning a table for this order");
        }

        if (req.getQrToken() != null && !req.getQrToken().isBlank()) {
            Map<String, Object> qrInfo = qrService.validatePublicQrToken(req.getQrToken().trim());
            if (!order.getRestaurantId().equals(qrInfo.get("restaurantId"))) {
                throw new BadRequestException("QR_MISMATCH", "Scanned QR belongs to a different restaurant");
            }
        }

        String effectiveReservationId = (req.getReservationId() != null && !req.getReservationId().isBlank())
                ? req.getReservationId().trim()
                : order.getLinkedReservationId();

        DineInSessionRequest sessionReq = new DineInSessionRequest();
        sessionReq.setRestaurantId(order.getRestaurantId());
        sessionReq.setQrToken(req.getQrToken());
        sessionReq.setTableId(req.getTableId());
        sessionReq.setTableNumber(req.getTableNumber());
        sessionReq.setReservationId(effectiveReservationId);

        DineInSession session = qrService.openOrResumeDineInSession(sessionReq, user);

        long now = System.currentTimeMillis();
        order.setTableId(session.getTableId());
        order.setTableReference(session.getTableNumber());
        order.setDineInSessionId(session.getId());
        order.setArrivalConfirmed(true);
        order.setArrivalConfirmedAt(now);
        order.setServingRequested(req.isRequestServing());
        order.setUpdatedAt(now);
        orderRepository.save(order);

        if (effectiveReservationId != null && reservationRepository != null) {
            reservationRepository.findById(effectiveReservationId).ifPresent(res -> {
                if (order.getRestaurantId().equals(res.getRestaurantId())
                        && (res.getStatus() == ReservationStatus.PENDING || res.getStatus() == ReservationStatus.CONFIRMED)) {
                    res.setStatus(ReservationStatus.CHECKED_IN);
                    res.setTableId(session.getTableId());
                    res.setTableNumber(session.getTableNumber());
                    res.setUpdatedAt(now);
                    reservationRepository.save(res);
                }
            });
        }

        if (preparationSchedulerService != null) {
            preparationSchedulerService.updateScheduleStatus(order);
        }

        recordHistory(order.getId(), order.getStatus(), order.getStatus(), user.getUid(),
                "Customer arrived at Table " + session.getTableNumber() + (req.isRequestServing() ? " and requested serving" : ""));

        restaurantService.getPublicByIdOptional(order.getRestaurantId()).ifPresent(r ->
                notificationService.notifyUser(r.getOwnerUid(),
                        "Guest Arrived: " + order.getOrderNumber(),
                        "Customer confirmed arrival at Table " + session.getTableNumber(),
                        "ORDER_ARRIVAL", order.getId()));

        if (kitchenAssistantService != null) {
            kitchenAssistantService.announceCustomerArrival(order);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("order", order);
        result.put("session", session);
        return result;
    }

    public Order adjustOrderSchedule(AuthenticatedUser user, String orderId, OrderScheduleAdjustRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        boolean allowed = permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_KITCHEN)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!allowed && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to adjust preparation schedule");
        }
        if (order.getStatus().isTerminal()) {
            throw new BadRequestException("ORDER_TERMINAL", "Cannot adjust schedule for completed or cancelled orders");
        }

        long now = System.currentTimeMillis();
        OrderStatus oldStatus = order.getStatus();
        int delayMins = req.getDelayMinutes() != null ? req.getDelayMinutes() : order.getDelayMinutes();

        if (req.getEstimatedPreparationTimeMinutes() != null) {
            order.setEstimatedPreparationTimeMinutes(req.getEstimatedPreparationTimeMinutes());
        }
        if (req.getDelayMinutes() != null) {
            order.setDelayMinutes(req.getDelayMinutes());
        }
        if (req.getKitchenDelayNote() != null && !req.getKitchenDelayNote().isBlank()) {
            order.setKitchenDelayNote(req.getKitchenDelayNote().trim());
        }

        if (Boolean.TRUE.equals(req.getMarkDelayed()) && order.getStatus().canTransitionTo(OrderStatus.DELAYED)) {
            order.setStatus(OrderStatus.DELAYED);
        }

        long baseReady = order.getEstimatedReadyAt() > now ? order.getEstimatedReadyAt() : now + order.getEstimatedPreparationTimeMinutes() * 60_000L;
        if (req.getDelayMinutes() != null && req.getDelayMinutes() > 0) {
            order.setEstimatedReadyAt(baseReady + req.getDelayMinutes() * 60_000L);
        } else if (req.getEstimatedPreparationTimeMinutes() != null) {
            order.setEstimatedReadyAt(now + req.getEstimatedPreparationTimeMinutes() * 60_000L);
        }

        order.setUpdatedAt(now);
        orderRepository.save(order);

        if (preparationSchedulerService != null) {
            preparationSchedulerService.updateScheduleStatus(order);
        }

        if (oldStatus != order.getStatus() || delayMins > 0) {
            recordHistory(order.getId(), oldStatus, order.getStatus(), user.getUid(),
                    order.getKitchenDelayNote() != null ? order.getKitchenDelayNote() : "Preparation schedule updated");
            notificationService.notifyUser(order.getCustomerUid(),
                    "Kitchen Update: " + order.getOrderNumber(),
                    "Your order preparation time was updated"
                            + (delayMins > 0 ? " (+" + delayMins + " mins)" : "")
                            + (order.getKitchenDelayNote() != null ? ": " + order.getKitchenDelayNote() : "."),
                    "ORDER_DELAYED", order.getId());
            if (kitchenAssistantService != null) {
                kitchenAssistantService.announceDelay(order, delayMins, order.getKitchenDelayNote());
            }
        }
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
        if (scheduleRepository != null) {
            scheduleRepository.findByOrderId(orderId).ifPresent(sched -> res.put("preparationSchedule", sched));
        }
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

    public List<Order> listClaimableAdvanceOrders(String customerUid, String restaurantId) {
        return orderRepository.findByCustomerUid(customerUid).stream()
                .filter(o -> restaurantId == null || restaurantId.isBlank() || restaurantId.equals(o.getRestaurantId()))
                .filter(Order::isAdvanceOrder)
                .filter(o -> !o.isArrivalConfirmed())
                .filter(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT && !o.getStatus().isTerminal())
                .filter(o -> o.getPaymentStatus() == PaymentStatus.SUCCESS || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED)
                .toList();
    }

    public List<Order> listRestaurantOrders(AuthenticatedUser user, String restaurantId) {
        boolean canManageOrders = permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_ORDERS);
        boolean canKitchen = permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_KITCHEN);
        if (!canManageOrders && !canKitchen && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to view orders for this restaurant");
        }
        return orderRepository.findByRestaurantId(restaurantId).stream()
                .filter(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT
                        && (o.getPaymentStatus() == PaymentStatus.SUCCESS
                            || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED
                            || o.getPaymentStatus() == PaymentStatus.REFUNDED))
                .toList();
    }

    public Order updateOrderStatus(AuthenticatedUser user, String orderId, OrderStatusUpdateRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        boolean kitchenTransition = req.getStatus() == OrderStatus.PREPARING
                || req.getStatus() == OrderStatus.DELAYED
                || req.getStatus() == OrderStatus.READY
                || req.getStatus() == OrderStatus.SERVED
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

        if (next == OrderStatus.CONFIRMED || next == OrderStatus.PREPARING) {
            inventoryService.deductForConfirmedOrder(order, user.getUid());
        }

        if (req.getEstimatedPreparationTimeMinutes() != null) {
            order.setEstimatedPreparationTimeMinutes(req.getEstimatedPreparationTimeMinutes());
        }
        if (req.getDelayMinutes() != null && req.getDelayMinutes() > 0) {
            order.setDelayMinutes(order.getDelayMinutes() + req.getDelayMinutes());
            long base = Math.max(System.currentTimeMillis(), order.getEstimatedReadyAt());
            order.setEstimatedReadyAt(base + req.getDelayMinutes() * 60_000L);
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
        if (next == OrderStatus.CANCELLED && req.getReason() != null) {
            order.setCancellationReason(req.getReason());
        }

        order.setStatus(next);
        order.setUpdatedAt(System.currentTimeMillis());
        orderRepository.save(order);
        recordHistory(orderId, current, next, user.getUid(), req.getReason() != null ? req.getReason() : req.getKitchenDelayNote());

        if (preparationSchedulerService != null) {
            preparationSchedulerService.updateScheduleStatus(order);
        }

        if (kitchenAssistantService != null) {
            if (next == OrderStatus.DELAYED) {
                kitchenAssistantService.announceDelay(order, req.getDelayMinutes() != null ? req.getDelayMinutes() : order.getDelayMinutes(),
                        req.getKitchenDelayNote() != null ? req.getKitchenDelayNote() : req.getReason());
            } else if (next == OrderStatus.CANCELLED || next == OrderStatus.REJECTED) {
                kitchenAssistantService.announceCancellation(order, req.getReason());
            }
        }

        if (next == OrderStatus.READY_FOR_DELIVERY) {
            deliveryService.createAssignmentForOrder(order);
        }
        if (next == OrderStatus.COMPLETED && (order.getSource() == OrderSource.TABLE_QR || order.getSource() == OrderSource.RESTAURANT_QR)) {
            qrService.recordEvent(order.getRestaurantId(), order.getTableId(), null, "QR_ORDER_COMPLETED", order.getSource(), order.getId());
        }

        notificationService.notifyUser(order.getCustomerUid(),
                "Order " + order.getOrderNumber() + ": " + next.getDisplayLabel(),
                "Your order from " + order.getRestaurantName() + " is now " + next.getDisplayLabel().toLowerCase() + ".",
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

        if (preparationSchedulerService != null) {
            preparationSchedulerService.updateScheduleStatus(order);
        }
        if (kitchenAssistantService != null && prev != OrderStatus.AWAITING_PAYMENT) {
            kitchenAssistantService.announceCancellation(order, req.getReason());
        }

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

    private void validatePaymentMethodOnlineOnly(PaymentMethod method) {
        boolean demoEnabled = PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository);
        if (method == PaymentMethod.DEMO_SANDBOX && !demoEnabled) {
            throw new BadRequestException("DEMO_DISABLED", "Demo sandbox payments are disabled in production");
        }
        boolean allowedOnlineMethod = method == PaymentMethod.ONLINE_RAZORPAY
                || (method == PaymentMethod.DEMO_SANDBOX && demoEnabled);
        if (!allowedOnlineMethod) {
            throw new BadRequestException("ONLINE_PAYMENT_REQUIRED",
                    "Online payment through the FoodSpot Razorpay gateway is mandatory before an order can be confirmed.");
        }
        if (method == PaymentMethod.ONLINE_RAZORPAY && !properties.isRazorpayConfigured() && !demoEnabled) {
            throw new BadRequestException("GATEWAY_UNCONFIGURED",
                    "Online payment gateway (Razorpay) is not configured on this server yet.");
        }
    }

    private void validateOrderTypeOptions(Restaurant r, OrderCreateRequest req, String uid) {
        validatePaymentMethodOnlineOnly(req.getPaymentMethod());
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
                boolean hasSession = req.getDineInSessionId() != null && !req.getDineInSessionId().isBlank();
                boolean hasTable = (req.getTableId() != null && !req.getTableId().isBlank())
                        || (req.getTableNumber() != null && !req.getTableNumber().isBlank());
                if (!hasSession && !hasTable) {
                    throw new BadRequestException("SESSION_REQUIRED", "Please select a table number or scan the restaurant QR to dine in");
                }
            }
            case ADVANCE_DINE_IN -> {
                if (!r.getOrderingOptions().isDineInAvailable() && !r.getOrderingOptions().isTakeawayAvailable()) {
                    throw new BadRequestException("ADVANCE_ORDER_UNAVAILABLE", "Advance ordering is not enabled for this restaurant");
                }
                if (req.getExpectedArrivalTime() == null || req.getExpectedArrivalTime().isBlank()) {
                    throw new BadRequestException("ARRIVAL_TIME_REQUIRED", "Expected arrival time is required for advance ordering");
                }
            }
        }
    }

    private long parseArrivalTimeMs(String raw, long nowMs, ZoneId zone) {
        String val = raw.trim();
        ZoneId effectiveZone = zone != null ? zone : ZoneId.of("Asia/Kolkata");
        try {
            if (val.matches("^\\d{10,15}$")) {
                long ms = Long.parseLong(val);
                if (ms < nowMs - 2 * 60_000L) {
                    throw new BadRequestException("INVALID_ARRIVAL_TIME", "Selected arrival time has already passed. Choose an upcoming time today.");
                }
                return ms;
            }
            if (val.contains("T") && (val.endsWith("Z") || val.matches(".*[+-]\\d{2}:\\d{2}$"))) {
                long ms = OffsetDateTime.parse(val).toInstant().toEpochMilli();
                if (ms < nowMs - 2 * 60_000L) {
                    throw new BadRequestException("INVALID_ARRIVAL_TIME", "Selected arrival time has already passed. Choose an upcoming time today.");
                }
                return ms;
            }
            LocalDateTime dt;
            LocalDate todayInZone = Instant.ofEpochMilli(nowMs).atZone(effectiveZone).toLocalDate();
            if (val.contains("T")) {
                dt = LocalDateTime.parse(val);
            } else if (val.matches("^\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}(:\\d{2})?$")) {
                dt = LocalDateTime.parse(val.replace(' ', 'T'));
            } else if (val.matches("(?i)^\\d{1,2}:\\d{2}\\s*(am|pm)$")) {
                LocalTime t = LocalTime.parse(val.toUpperCase(Locale.ROOT), DateTimeFormatter.ofPattern("h:mm a", Locale.ROOT));
                dt = LocalDateTime.of(todayInZone, t);
            } else {
                LocalTime t = LocalTime.parse(val);
                dt = LocalDateTime.of(todayInZone, t);
            }
            long ms = dt.atZone(effectiveZone).toInstant().toEpochMilli();
            if (ms < nowMs - 2 * 60_000L) {
                throw new BadRequestException("INVALID_ARRIVAL_TIME", "Selected arrival time has already passed. Choose an upcoming time today.");
            }
            return ms;
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_ARRIVAL_TIME", "Invalid arrival time format. Use today's time like 13:00 or 1:00 PM");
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
