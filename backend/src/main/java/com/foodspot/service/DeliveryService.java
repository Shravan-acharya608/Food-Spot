package com.foodspot.service;

import com.foodspot.dto.DeliveryStatusRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.DeliveryRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.IdGenerator;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;

    public DeliveryService(
            DeliveryRepository deliveryRepository,
            UserRepository userRepository,
            OrderRepository orderRepository,
            NotificationService notificationService,
            PermissionGuard permissionGuard) {
        this.deliveryRepository = deliveryRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
    }

    public Optional<DeliveryAssignment> findByOrderId(String orderId) {
        return deliveryRepository.findByOrderId(orderId);
    }

    public boolean isAssignedDeliveryPartner(String uid, String orderId) {
        return deliveryRepository.findByOrderId(orderId)
                .map(a -> uid.equals(a.getDeliveryPartnerUid()))
                .orElse(false);
    }

    public DeliveryAssignment createAssignmentForOrder(Order order) {
        Optional<DeliveryAssignment> existing = deliveryRepository.findByOrderId(order.getId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Optional<UserProfile> partnerOpt = userRepository.findAll().stream()
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE
                        && u.getRoles().contains(UserRole.DELIVERY_PARTNER)
                        && u.isDeliveryAvailable())
                .findFirst();

        String otp = IdGenerator.numericOtp(4);
        long now = System.currentTimeMillis();
        DeliveryAssignment da = new DeliveryAssignment();
        da.setId(IdGenerator.shortId("del"));
        da.setOrderId(order.getId());
        da.setOrderNumber(order.getOrderNumber());
        da.setRestaurantId(order.getRestaurantId());
        da.setRestaurantName(order.getRestaurantName());
        da.setRestaurantPickupAddress(order.getRestaurantAddress());
        da.setRestaurantPhone(order.getRestaurantPhone());
        da.setCustomerUid(order.getCustomerUid());
        da.setCustomerName(order.getCustomerName());
        da.setCustomerPhone(order.getCustomerPhone());
        da.setDeliveryAddress(order.getAddressSnapshot());
        da.setDeliveryInstructions(order.getDeliveryInstructions());
        da.setStatus(DeliveryAssignmentStatus.ASSIGNED);
        da.setDeliveryOtpHash(CryptoUtils.sha256Hex(otp));
        da.setDeliveryOtpHintForCustomer(otp);
        da.setPartnerEarning(Math.max(30.0, order.getDeliveryFee()));
        da.setCreatedAt(now);
        da.setUpdatedAt(now);

        if (partnerOpt.isPresent()) {
            da.setDeliveryPartnerUid(partnerOpt.get().getUid());
            da.setDeliveryPartnerName(partnerOpt.get().getFullName());
            notificationService.notifyUser(partnerOpt.get().getUid(),
                    "New Delivery Assigned: " + order.getOrderNumber(),
                    "Pickup from " + order.getRestaurantName(), "DELIVERY_ASSIGNED", da.getId());
        }

        deliveryRepository.save(da);
        notificationService.notifyUser(order.getCustomerUid(),
                "Delivery OTP for Order " + order.getOrderNumber(),
                "Share delivery OTP " + otp + " only when you receive your order.",
                "DELIVERY_OTP", order.getId());
        return da;
    }

    public List<DeliveryAssignment> listMyAssignments(AuthenticatedUser user) {
        permissionGuard.requireDeliveryPartner(user);
        return deliveryRepository.findByDeliveryPartnerUid(user.getUid());
    }

    public Map<String, Object> getPartnerSummary(AuthenticatedUser user) {
        permissionGuard.requireDeliveryPartner(user);
        List<DeliveryAssignment> all = deliveryRepository.findByDeliveryPartnerUid(user.getUid());
        List<DeliveryAssignment> active = all.stream()
                .filter(d -> d.getStatus() != DeliveryAssignmentStatus.DELIVERED && d.getStatus() != DeliveryAssignmentStatus.DECLINED)
                .toList();
        List<DeliveryAssignment> completed = all.stream()
                .filter(d -> d.getStatus() == DeliveryAssignmentStatus.DELIVERED)
                .toList();
        double earnings = completed.stream().mapToDouble(DeliveryAssignment::getPartnerEarning).sum();
        return Map.of(
                "activeAssignments", active,
                "completedDeliveries", completed,
                "totalCompletedCount", completed.size(),
                "totalEarnings", earnings
        );
    }

    public DeliveryAssignment updateAssignmentStatus(AuthenticatedUser user, String assignmentId, DeliveryStatusRequest req) {
        permissionGuard.requireDeliveryPartner(user);
        DeliveryAssignment da = deliveryRepository.findById(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery assignment not found"));

        if (!user.getUid().equals(da.getDeliveryPartnerUid()) && !user.isAdmin()) {
            throw new ForbiddenException("You cannot access a delivery assigned to another partner");
        }

        long now = System.currentTimeMillis();
        DeliveryAssignmentStatus next = req.getStatus();
        Order order = orderRepository.findById(da.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Associated order not found"));

        switch (next) {
            case ACCEPTED -> da.setStatus(DeliveryAssignmentStatus.ACCEPTED);
            case DECLINED -> {
                if (req.getReason() == null || req.getReason().isBlank()) {
                    throw new BadRequestException("Decline reason is required");
                }
                da.setStatus(DeliveryAssignmentStatus.DECLINED);
                da.setDeclineReason(req.getReason().trim());
                da.setDeliveryPartnerUid(null);
            }
            case PICKED_UP -> {
                da.setStatus(DeliveryAssignmentStatus.PICKED_UP);
                da.setPickupTime(now);
                order.setStatus(OrderStatus.PICKED_UP);
                order.setUpdatedAt(now);
                orderRepository.save(order);
            }
            case OUT_FOR_DELIVERY -> {
                da.setStatus(DeliveryAssignmentStatus.OUT_FOR_DELIVERY);
                order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
                order.setUpdatedAt(now);
                orderRepository.save(order);
                notificationService.notifyUser(order.getCustomerUid(),
                        "Out for Delivery", "Order " + order.getOrderNumber() + " is out for delivery.",
                        "OUT_FOR_DELIVERY", order.getId());
            }
            case DELIVERED -> {
                if (req.getOtp() == null || req.getOtp().isBlank()) {
                    throw new BadRequestException("OTP_REQUIRED", "Customer delivery OTP is required to confirm delivery");
                }
                String providedHash = CryptoUtils.sha256Hex(req.getOtp().trim());
                if (!CryptoUtils.constantTimeEquals(providedHash, da.getDeliveryOtpHash())) {
                    throw new BadRequestException("INVALID_OTP", "Delivery OTP does not match");
                }
                da.setStatus(DeliveryAssignmentStatus.DELIVERED);
                da.setDeliveryTime(now);
                order.setStatus(OrderStatus.COMPLETED);
                if (order.getPaymentMethod() == PaymentMethod.CASH_ON_DELIVERY) {
                    order.setPaymentStatus(PaymentStatus.SUCCESS);
                }
                order.setUpdatedAt(now);
                orderRepository.save(order);
                notificationService.notifyUser(order.getCustomerUid(),
                        "Order Delivered", "Order " + order.getOrderNumber() + " has been delivered. Enjoy your meal!",
                        "ORDER_DELIVERED", order.getId());
            }
            default -> throw new BadRequestException("Unsupported delivery status");
        }

        da.setUpdatedAt(now);
        return deliveryRepository.save(da);
    }
}
