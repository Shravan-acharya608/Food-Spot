package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.PaymentCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.dto.RefundRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PaymentRepository;
import com.foodspot.repository.PlatformConfigRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import com.foodspot.utility.PaymentModePolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;
    private final AuditService auditService;
    private final AppProperties properties;
    private RestaurantRepository restaurantRepository;
    private KitchenAssistantService kitchenAssistantService;
    private OrderService orderService;
    private RazorpayGatewayClient razorpayGatewayClient;
    private PlatformConfigRepository platformConfigRepository;

    public PaymentService(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            NotificationService notificationService,
            PermissionGuard permissionGuard,
            AuditService auditService,
            AppProperties properties) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Autowired(required = false)
    public void setVendorAlertDependencies(
            RestaurantRepository restaurantRepository,
            KitchenAssistantService kitchenAssistantService) {
        this.restaurantRepository = restaurantRepository;
        this.kitchenAssistantService = kitchenAssistantService;
    }

    @Autowired(required = false)
    public void setOrderService(OrderService orderService) {
        this.orderService = orderService;
    }

    @Autowired(required = false)
    public void setRazorpayGatewayClient(RazorpayGatewayClient razorpayGatewayClient) {
        this.razorpayGatewayClient = razorpayGatewayClient;
    }

    @Autowired(required = false)
    public void setPlatformConfigRepository(PlatformConfigRepository platformConfigRepository) {
        this.platformConfigRepository = platformConfigRepository;
    }

    private RazorpayGatewayClient getRazorpayClient() {
        if (razorpayGatewayClient == null) {
            razorpayGatewayClient = new RazorpayGatewayClient(properties, new ObjectMapper());
        }
        return razorpayGatewayClient;
    }

    public Map<String, Object> createPaymentIntent(AuthenticatedUser user, PaymentCreateRequest req) {
        Order order = orderRepository.findById(req.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!user.getUid().equals(order.getCustomerUid()) && !user.isAdmin()) {
            throw new ForbiddenException("Cannot initiate payment for another user's order");
        }
        return createPaymentIntentForOrder(order, req);
    }

    public Map<String, Object> createGuestSessionPaymentIntent(DineInSession session, PaymentCreateRequest req) {
        Order order = orderRepository.findById(req.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (session == null
                || !session.getId().equals(order.getDineInSessionId())
                || !session.getRestaurantId().equals(order.getRestaurantId())) {
            throw new ForbiddenException("This order does not belong to your table session");
        }
        return createPaymentIntentForOrder(order, req);
    }

    private Map<String, Object> createPaymentIntentForOrder(Order order, PaymentCreateRequest req) {
        if (order.getPaymentStatus() == PaymentStatus.SUCCESS) {
            throw new BadRequestException("ALREADY_PAID", "This order is already paid");
        }
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.REJECTED) {
            throw new BadRequestException("ORDER_CLOSED", "Cannot initiate payment for a cancelled or rejected order");
        }

        if (req.getPaymentMethod() != null) {
            order.setPaymentMethod(req.getPaymentMethod());
        }
        if (req.getPaymentChannel() != null && !req.getPaymentChannel().isBlank()) {
            order.setPaymentChannel(req.getPaymentChannel().trim());
        }
        PaymentMethod effectiveMethod = order.getPaymentMethod() != null
                ? order.getPaymentMethod() : PaymentMethod.ONLINE_RAZORPAY;

        Restaurant restaurant = (restaurantRepository != null && order.getRestaurantId() != null)
                ? restaurantRepository.findById(order.getRestaurantId()).orElse(null)
                : null;

        String targetGateway = resolveTargetGateway(effectiveMethod);
        String paymentChannel = resolveChannel(effectiveMethod, order.getPaymentChannel());
        double authoritativeAmount = MoneyUtils.round(order.getTotal());

        Optional<PaymentRecord> existingOpt = paymentRepository.findPaymentByOrderId(order.getId());
        if (existingOpt.isPresent()
                && existingOpt.get().getStatus() == PaymentStatus.INITIATED
                && targetGateway.equals(existingOpt.get().getGateway())
                && Math.abs(existingOpt.get().getAmount() - authoritativeAmount) < 0.01
                && existingOpt.get().getGatewayOrderId() != null
                && !existingOpt.get().getGatewayOrderId().isBlank()) {
            return buildClientResponse(existingOpt.get(), order);
        }

        long now = System.currentTimeMillis();
        PaymentRecord record = existingOpt.orElseGet(PaymentRecord::new);
        if (record.getId() == null) {
            record.setId(IdGenerator.shortId("pay"));
            record.setCreatedAt(now);
        }
        record.setOrderId(order.getId());
        record.setCustomerUid(order.getCustomerUid());
        record.setRestaurantId(order.getRestaurantId());
        record.setPaymentChannel(paymentChannel);
        record.setAmount(authoritativeAmount);
        record.setIdempotencyKey(req.getIdempotencyKey());
        record.setFailureReason(null);
        record.setUpdatedAt(now);

        Optional<RestaurantPayoutConfig> payoutOpt = (restaurantRepository != null && order.getRestaurantId() != null)
                ? restaurantRepository.findPayoutConfig(order.getRestaurantId())
                : Optional.empty();
        RestaurantPayoutConfig payoutCfg = payoutOpt.orElse(null);
        double feePct = (payoutCfg != null && payoutCfg.getPlatformFeePercent() >= 0) ? payoutCfg.getPlatformFeePercent() : 0.0;
        double commissionAmt = MoneyUtils.round(authoritativeAmount * (feePct / 100.0));
        double ownerShare = MoneyUtils.nonNegative(authoritativeAmount - commissionAmt);
        String routeAcc = (payoutCfg != null && payoutCfg.isDirectSettlementEnabled()
                && payoutCfg.getRazorpayAccountId() != null
                && payoutCfg.getRazorpayAccountId().startsWith("acc_"))
                ? payoutCfg.getRazorpayAccountId()
                : null;

        record.setOwnerShareAmount(ownerShare);
        record.setPlatformCommissionAmount(commissionAmt);
        record.setSettledToAccountId(routeAcc);

        if ("RAZORPAY".equals(targetGateway)) {
            long transferPaise = routeAcc != null ? Math.round(ownerShare * 100.0) : 0L;
            String rzpOrderId = routeAcc != null && transferPaise >= 100L
                    ? getRazorpayClient().createOrder(
                            order.getOrderNumber(), order.getId(), order.getRestaurantId(),
                            authoritativeAmount, routeAcc, transferPaise)
                    : getRazorpayClient().createOrder(
                            order.getOrderNumber(), order.getId(), order.getRestaurantId(), authoritativeAmount);
            record.setGateway("RAZORPAY");
            record.setGatewayOrderId(rzpOrderId);
            record.setStatus(PaymentStatus.INITIATED);
            record.setDemoTransaction(false);
        } else {
            record.setGateway("DEMO_SANDBOX");
            record.setGatewayOrderId("demo_" + IdGenerator.secureToken(8));
            record.setStatus(PaymentStatus.INITIATED);
            record.setDemoTransaction(true);
        }

        paymentRepository.savePayment(record);
        order.setPaymentMethod(effectiveMethod);
        order.setPaymentChannel(paymentChannel);
        order.setPaymentStatus(record.getStatus());
        order.setPayOnArrivalNotice(false);
        order.setUpdatedAt(now);
        orderRepository.save(order);

        return buildClientResponse(record, order);
    }

    private String resolveChannel(PaymentMethod method, String existingChannel) {
        if (method == PaymentMethod.DEMO_SANDBOX) return "SANDBOX";
        return existingChannel != null && !existingChannel.isBlank() ? existingChannel : "RAZORPAY";
    }

    private String resolveTargetGateway(PaymentMethod method) {
        boolean demoEnabled = PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository);
        if (method == PaymentMethod.DEMO_SANDBOX) {
            if (!demoEnabled) {
                throw new BadRequestException("DEMO_DISABLED", "Demo sandbox payments are disabled in production");
            }
            return "DEMO_SANDBOX";
        }
        if (method != PaymentMethod.ONLINE_RAZORPAY) {
            throw new BadRequestException("ONLINE_PAYMENT_REQUIRED",
                    "Online payment through the Razorpay payment gateway is required.");
        }
        if (properties.isRazorpayConfigured() && !demoEnabled) {
            return "RAZORPAY";
        }
        if (demoEnabled) {
            return "DEMO_SANDBOX";
        }
        throw new BadRequestException("GATEWAY_UNCONFIGURED",
                "Online payment gateway (Razorpay) is not configured on this server yet.");
    }

    public PaymentRecord verifyPayment(AuthenticatedUser user, PaymentVerifyRequest req) {
        PaymentRecord record = paymentRepository.findPaymentById(req.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));
        Order order = orderRepository.findById(record.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (!user.getUid().equals(order.getCustomerUid()) && !user.isAdmin()) {
            throw new ForbiddenException("Cannot verify payment for another user's order");
        }
        return verifyPaymentForOrder(record, order, req);
    }

    public PaymentRecord verifyGuestSessionPayment(DineInSession session, PaymentVerifyRequest req) {
        PaymentRecord record = paymentRepository.findPaymentById(req.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));
        Order order = orderRepository.findById(record.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (session == null
                || !session.getId().equals(order.getDineInSessionId())
                || !session.getRestaurantId().equals(order.getRestaurantId())) {
            throw new ForbiddenException("This payment does not belong to your table session");
        }
        return verifyPaymentForOrder(record, order, req);
    }

    private PaymentRecord verifyPaymentForOrder(PaymentRecord record, Order order, PaymentVerifyRequest req) {
        if (record.getStatus() == PaymentStatus.SUCCESS) {
            if (order.getStatus() == OrderStatus.AWAITING_PAYMENT && orderService != null) {
                orderService.confirmOrderAfterVerifiedPayment(order, record, System.currentTimeMillis());
            }
            return record;
        }
        if (Math.abs(MoneyUtils.round(order.getTotal()) - MoneyUtils.round(record.getAmount())) >= 0.01) {
            throw new BadRequestException("AMOUNT_MISMATCH", "Payment amount does not match authoritative order total");
        }

        boolean verified = false;
        if ("RAZORPAY".equals(record.getGateway())) {
            if (!properties.isRazorpayConfigured()) {
                throw new BadRequestException("GATEWAY_UNCONFIGURED", "Razorpay secret not configured");
            }
            if (req.getGatewayOrderId() == null || req.getGatewayPaymentId() == null || req.getGatewaySignature() == null) {
                throw new BadRequestException("MISSING_SIGNATURE", "Gateway payment signature fields are required");
            }
            String payload = req.getGatewayOrderId() + "|" + req.getGatewayPaymentId();
            String expectedSig = CryptoUtils.hmacSha256Hex(properties.getRazorpayKeySecret(), payload);
            verified = CryptoUtils.constantTimeEquals(expectedSig, req.getGatewaySignature())
                    && req.getGatewayOrderId().equals(record.getGatewayOrderId());
            record.setGatewayReference(req.getGatewayPaymentId());
        } else if ("DEMO_SANDBOX".equals(record.getGateway())) {
            if (!PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository)) {
                throw new BadRequestException("DEMO_DISABLED", "Demo sandbox payments are disabled in production");
            }
            verified = Boolean.TRUE.equals(req.getDemoSuccess());
            record.setGatewayReference("DEMO-TXN-" + IdGenerator.numericOtp(6));
            record.setDemoTransaction(true);
        }

        long now = System.currentTimeMillis();
        if (verified) {
            record.setStatus(PaymentStatus.SUCCESS);
            record.setFailureReason(null);
            record.setUpdatedAt(now);
            paymentRepository.savePayment(record);

            if (orderService != null) {
                orderService.confirmOrderAfterVerifiedPayment(order, record, now);
            } else {
                order.setPaymentStatus(PaymentStatus.SUCCESS);
                if (order.getStatus() == OrderStatus.AWAITING_PAYMENT) {
                    order.setStatus(OrderStatus.PLACED);
                }
                order.setUpdatedAt(now);
                orderRepository.save(order);
            }

            notificationService.notifyUser(order.getCustomerUid(),
                    "Payment Successful (" + (record.isDemoTransaction() ? "Sandbox Mode" : record.getGateway()) + ")",
                    "Payment of INR " + record.getAmount() + " verified for order " + order.getOrderNumber(),
                    "PAYMENT_SUCCESS", order.getId());
            notifyVendorPaymentVerified(order, record);
        } else {
            record.setStatus(PaymentStatus.FAILED);
            record.setFailureReason("Signature verification failed or payment declined");
            record.setUpdatedAt(now);
            paymentRepository.savePayment(record);
            order.setPaymentStatus(PaymentStatus.FAILED);
            order.setUpdatedAt(now);
            orderRepository.save(order);
            notificationService.notifyUser(order.getCustomerUid(),
                    "Payment Failed",
                    "Payment for order " + order.getOrderNumber() + " failed. Please retry.",
                    "PAYMENT_FAILED", order.getId());
        }
        return record;
    }

    @SuppressWarnings("unchecked")
    public void processWebhook(String rawBody, String signatureHeader, Map<String, Object> parsedPayload) {
        String webhookSecret = properties.getRazorpayWebhookSecret();
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new BadRequestException("WEBHOOK_UNCONFIGURED", "Webhook secret is not configured");
        }
        String expected = CryptoUtils.hmacSha256Hex(webhookSecret, rawBody);
        String normalizedSig = signatureHeader != null ? signatureHeader.trim().toLowerCase(java.util.Locale.ROOT) : null;
        if (!CryptoUtils.constantTimeEquals(expected, normalizedSig)) {
            throw new ForbiddenException("Invalid webhook signature");
        }

        String event = String.valueOf(parsedPayload.getOrDefault("event", ""));
        String gatewayOrderId = extractString(parsedPayload.get("gatewayOrderId"));
        String gatewayPaymentId = extractString(parsedPayload.get("gatewayPaymentId"));
        String paymentLinkRefOrderId = null;
        Long webhookAmountPaise = null;
        String webhookCurrency = null;

        Object payloadObj = parsedPayload.get("payload");
        if (payloadObj instanceof Map<?, ?> payloadMap) {
            if (payloadMap.get("payment") instanceof Map<?, ?> payWrap
                    && payWrap.get("entity") instanceof Map<?, ?> payEntity) {
                if (gatewayOrderId == null) gatewayOrderId = extractString(payEntity.get("order_id"));
                if (gatewayPaymentId == null) gatewayPaymentId = extractString(payEntity.get("id"));
                webhookAmountPaise = extractLong(payEntity.get("amount"));
                if (webhookCurrency == null) webhookCurrency = extractString(payEntity.get("currency"));
            }
            if (payloadMap.get("order") instanceof Map<?, ?> ordWrap
                    && ordWrap.get("entity") instanceof Map<?, ?> ordEntity) {
                if (gatewayOrderId == null) gatewayOrderId = extractString(ordEntity.get("id"));
                if (webhookAmountPaise == null) webhookAmountPaise = extractLong(ordEntity.get("amount"));
                if (webhookCurrency == null) webhookCurrency = extractString(ordEntity.get("currency"));
            }
            if (payloadMap.get("payment_link") instanceof Map<?, ?> plWrap
                    && plWrap.get("entity") instanceof Map<?, ?> plEntity) {
                paymentLinkRefOrderId = extractString(plEntity.get("reference_id"));
                if (gatewayOrderId == null) gatewayOrderId = extractString(plEntity.get("order_id"));
                if (webhookAmountPaise == null) webhookAmountPaise = extractLong(plEntity.get("amount"));
            }
        }

        Optional<PaymentRecord> recOpt = gatewayOrderId != null
                ? paymentRepository.findPaymentByGatewayOrderId(gatewayOrderId)
                : Optional.empty();
        if (recOpt.isEmpty() && paymentLinkRefOrderId != null) {
            recOpt = paymentRepository.findPaymentByOrderId(paymentLinkRefOrderId);
        }
        if (recOpt.isEmpty() || recOpt.get().getStatus() == PaymentStatus.SUCCESS) {
            return; // Idempotent ignore
        }

        PaymentRecord rec = recOpt.get();
        long now = System.currentTimeMillis();
        if ("payment.captured".equalsIgnoreCase(event)
                || "order.paid".equalsIgnoreCase(event)
                || "payment_link.paid".equalsIgnoreCase(event)) {
            if (webhookAmountPaise != null && webhookAmountPaise < Math.round(rec.getAmount() * 100.0)) {
                throw new BadRequestException("AMOUNT_MISMATCH", "Captured webhook amount is less than order total");
            }
            if (webhookCurrency != null && !"INR".equalsIgnoreCase(webhookCurrency)) {
                throw new BadRequestException("CURRENCY_MISMATCH", "Unexpected payment currency: " + webhookCurrency);
            }
            rec.setStatus(PaymentStatus.SUCCESS);
            if (gatewayPaymentId != null) rec.setGatewayReference(gatewayPaymentId);
            rec.setFailureReason(null);
            rec.setUpdatedAt(now);
            paymentRepository.savePayment(rec);
            orderRepository.findById(rec.getOrderId()).ifPresent(o -> {
                if (orderService != null) {
                    orderService.confirmOrderAfterVerifiedPayment(o, rec, now);
                } else {
                    o.setPaymentStatus(PaymentStatus.SUCCESS);
                    if (o.getStatus() == OrderStatus.AWAITING_PAYMENT) {
                        o.setStatus(OrderStatus.PLACED);
                    }
                    o.setUpdatedAt(now);
                    orderRepository.save(o);
                }
                notifyVendorPaymentVerified(o, rec);
            });
        } else if ("payment.failed".equalsIgnoreCase(event)) {
            rec.setStatus(PaymentStatus.FAILED);
            if (gatewayPaymentId != null) rec.setGatewayReference(gatewayPaymentId);
            rec.setFailureReason("Payment failed at gateway webhook");
            rec.setUpdatedAt(now);
            paymentRepository.savePayment(rec);
            orderRepository.findById(rec.getOrderId()).ifPresent(o -> {
                o.setPaymentStatus(PaymentStatus.FAILED);
                o.setUpdatedAt(now);
                orderRepository.save(o);
            });
        }
    }

    private Long extractLong(Object obj) {
        if (obj instanceof Number num) {
            return num.longValue();
        }
        if (obj != null) {
            try {
                return Long.parseLong(String.valueOf(obj).trim());
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private String extractString(Object obj) {
        if (obj == null) return null;
        String s = String.valueOf(obj).trim();
        return s.isEmpty() || "null".equals(s) ? null : s;
    }

    private void notifyVendorPaymentVerified(Order order, PaymentRecord record) {
        if (restaurantRepository != null && order.getRestaurantId() != null) {
            restaurantRepository.findById(order.getRestaurantId()).ifPresent(r ->
                    notificationService.notifyUser(r.getOwnerUid(),
                            "Payment Confirmed: " + order.getOrderNumber(),
                            "Verified payment of INR " + record.getAmount() + " for order " + order.getOrderNumber(),
                            "VENDOR_PAYMENT_CONFIRMED", order.getId()));
        }
        if (kitchenAssistantService != null) {
            kitchenAssistantService.announceVerifiedPayment(order, record);
        }
    }

    public PaymentRecord getPayment(AuthenticatedUser user, String paymentId) {
        PaymentRecord rec = paymentRepository.findPaymentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        boolean isOwner = permissionGuard.hasRestaurantAccess(user, rec.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!user.getUid().equals(rec.getCustomerUid()) && !isOwner && !user.isAdmin()) {
            throw new ForbiddenException("Access denied to payment record");
        }
        return rec;
    }

    public List<PaymentRecord> listCustomerPayments(String uid) {
        return paymentRepository.findPaymentsByCustomerUid(uid);
    }

    public List<PaymentRecord> listRestaurantPayments(AuthenticatedUser user, String restaurantId) {
        boolean allowed = permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.VIEW_REPORTS)
                || permissionGuard.hasRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_ORDERS);
        if (!allowed && !user.isAdmin()) {
            throw new ForbiddenException("Access denied to restaurant payment records");
        }
        return paymentRepository.findPaymentsByRestaurantId(restaurantId);
    }

    public RefundRecord initiateRefund(AuthenticatedUser user, RefundRequest req) {
        PaymentRecord payment = paymentRepository.findPaymentById(req.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        boolean isOwner = permissionGuard.hasRestaurantAccess(user, payment.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!isOwner && !user.isAdmin()) {
            throw new ForbiddenException("Only authorized restaurant owners or platform admins can issue refunds");
        }
        if (payment.getStatus() != PaymentStatus.SUCCESS && payment.getStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new BadRequestException("REFUND_INELIGIBLE", "Only successful payments can be refunded");
        }

        double alreadyRefunded = paymentRepository.findRefundsByOrderId(payment.getOrderId()).stream()
                .mapToDouble(RefundRecord::getAmount)
                .sum();
        double requested = MoneyUtils.round(req.getAmount());
        if (alreadyRefunded + requested > payment.getAmount()) {
            throw new BadRequestException("REFUND_EXCEEDS_PAID", "Refund exceeds remaining paid amount");
        }

        String gatewayRefundRef;
        if (payment.isDemoTransaction() && PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository)) {
            gatewayRefundRef = "DEMO-REF-" + IdGenerator.numericOtp(6);
        } else if ("RAZORPAY".equals(payment.getGateway()) && properties.isRazorpayConfigured()) {
            gatewayRefundRef = getRazorpayClient().createRefund(
                    payment.getGatewayReference(), requested, req.getReason().trim());
        } else {
            throw new BadRequestException("REFUND_GATEWAY_UNAVAILABLE", "Live payment gateway credentials are required to process gateway refunds");
        }

        long now = System.currentTimeMillis();
        RefundRecord refund = new RefundRecord();
        refund.setId(IdGenerator.shortId("ref"));
        refund.setPaymentId(payment.getId());
        refund.setOrderId(payment.getOrderId());
        refund.setRestaurantId(payment.getRestaurantId());
        refund.setAmount(requested);
        refund.setReason(req.getReason().trim());
        refund.setStatus("REFUNDED");
        refund.setGatewayRefundReference(gatewayRefundRef);
        refund.setInitiatedBy(user.getUid());
        refund.setCreatedAt(now);
        paymentRepository.saveRefund(refund);

        boolean fullRefund = Math.abs((alreadyRefunded + requested) - payment.getAmount()) < 0.01;
        PaymentStatus newStatus = fullRefund ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED;
        payment.setStatus(newStatus);
        payment.setUpdatedAt(now);
        paymentRepository.savePayment(payment);

        orderRepository.findById(payment.getOrderId()).ifPresent(o -> {
            o.setPaymentStatus(newStatus);
            o.setUpdatedAt(now);
            orderRepository.save(o);
        });

        notificationService.notifyUser(payment.getCustomerUid(), "Refund Processed",
                "Refund of INR " + requested + " initiated for your order.", "REFUND_UPDATE", payment.getOrderId());
        auditService.record(user.getUid(), user.getEmail(), "REFUND_ISSUED", "PAYMENT", payment.getId(),
                Map.of("amount", requested, "reason", req.getReason()));
        return refund;
    }

    private Map<String, Object> buildClientResponse(PaymentRecord record, Order order) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("payment", record);
        map.put("demoMode", record.isDemoTransaction());
        map.put("orderNumber", order.getOrderNumber());
        map.put("customerName", order.getCustomerName());
        map.put("customerEmail", order.getCustomerEmail());
        map.put("customerPhone", order.getCustomerPhone());
        if (record.getPaymentUrl() != null && !record.getPaymentUrl().isBlank()) {
            map.put("paymentUrl", record.getPaymentUrl());
        }
        if ("RAZORPAY".equals(record.getGateway())) {
            // Expose ONLY public keyId, NEVER keySecret!
            map.put("razorpayKeyId", properties.getRazorpayKeyId());
        }
        return map;
    }
}
