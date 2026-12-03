package com.foodspot.service;

import com.foodspot.dto.CouponRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.CouponRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class CouponService {

    private final CouponRepository couponRepository;
    private final OrderRepository orderRepository;
    private final PermissionGuard permissionGuard;

    public CouponService(CouponRepository couponRepository, OrderRepository orderRepository, PermissionGuard permissionGuard) {
        this.couponRepository = couponRepository;
        this.orderRepository = orderRepository;
        this.permissionGuard = permissionGuard;
    }

    public List<Coupon> listPublicOffers(String restaurantId) {
        long now = System.currentTimeMillis();
        return couponRepository.findByRestaurantId(restaurantId).stream()
                .filter(Coupon::isActive)
                .filter(c -> c.getStartDate() <= 0 || c.getStartDate() <= now)
                .filter(c -> c.getExpiryDate() <= 0 || c.getExpiryDate() >= now)
                .filter(c -> c.getUsageLimit() <= 0 || c.getUsedCount() < c.getUsageLimit())
                .toList();
    }

    public List<Coupon> listAllActiveOffers() {
        long now = System.currentTimeMillis();
        return couponRepository.findAll().stream()
                .filter(Coupon::isActive)
                .filter(c -> c.getExpiryDate() <= 0 || c.getExpiryDate() >= now)
                .toList();
    }

    public List<Coupon> listForRestaurantManage(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_COUPONS);
        return couponRepository.findByRestaurantId(restaurantId);
    }

    public Coupon createCoupon(AuthenticatedUser user, String restaurantId, CouponRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_COUPONS);
        String code = req.getCode().trim().toUpperCase(Locale.ROOT);
        boolean exists = couponRepository.findByRestaurantId(restaurantId).stream()
                .anyMatch(c -> c.getCode().equalsIgnoreCase(code));
        if (exists) {
            throw new BadRequestException("COUPON_EXISTS", "Coupon code already exists for this restaurant");
        }
        Coupon coupon = new Coupon();
        coupon.setId(IdGenerator.shortId("cpn"));
        coupon.setRestaurantId(restaurantId);
        applyRequest(coupon, req, code);
        return couponRepository.save(coupon);
    }

    public Coupon updateCoupon(AuthenticatedUser user, String restaurantId, String couponId, CouponRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_COUPONS);
        Coupon coupon = couponRepository.findById(couponId)
                .filter(c -> restaurantId.equals(c.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        applyRequest(coupon, req, req.getCode().trim().toUpperCase(Locale.ROOT));
        return couponRepository.save(coupon);
    }

    public void deleteCoupon(AuthenticatedUser user, String restaurantId, String couponId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_COUPONS);
        couponRepository.findById(couponId)
                .filter(c -> restaurantId.equals(c.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        couponRepository.delete(couponId);
    }

    public CouponValidationResult validateAndComputeDiscount(String restaurantId, String rawCode, String customerUid, double subtotal) {
        if (rawCode == null || rawCode.isBlank()) {
            return new CouponValidationResult(null, 0.0);
        }
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        Coupon coupon = couponRepository.findByRestaurantId(restaurantId).stream()
                .filter(c -> c.getCode().equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("INVALID_COUPON", "Coupon code is invalid for this restaurant"));

        long now = System.currentTimeMillis();
        if (!coupon.isActive()) {
            throw new BadRequestException("COUPON_INACTIVE", "This coupon is inactive");
        }
        if (coupon.getStartDate() > 0 && now < coupon.getStartDate()) {
            throw new BadRequestException("COUPON_NOT_STARTED", "This coupon is not active yet");
        }
        if (coupon.getExpiryDate() > 0 && now > coupon.getExpiryDate()) {
            throw new BadRequestException("COUPON_EXPIRED", "This coupon has expired");
        }
        if (subtotal < coupon.getMinimumOrder()) {
            throw new BadRequestException("MIN_ORDER_NOT_MET",
                    "Minimum order of INR " + MoneyUtils.round(coupon.getMinimumOrder()) + " required for this coupon");
        }
        if (coupon.getUsageLimit() > 0 && coupon.getUsedCount() >= coupon.getUsageLimit()) {
            throw new BadRequestException("COUPON_LIMIT_REACHED", "Coupon usage limit reached");
        }

        List<CouponRedemption> redemptions = couponRepository.findRedemptionsByCouponId(coupon.getId());
        long userCount = redemptions.stream().filter(r -> customerUid.equals(r.getCustomerUid())).count();
        if (coupon.getPerCustomerLimit() > 0 && userCount >= coupon.getPerCustomerLimit()) {
            throw new BadRequestException("CUSTOMER_COUPON_LIMIT", "You have already used this coupon the maximum number of times");
        }

        if (coupon.isFirstOrderOnly()) {
            boolean hasPriorValidOrder = orderRepository.findByCustomerUid(customerUid).stream()
                    .anyMatch(o -> o.getStatus() != OrderStatus.CANCELLED && o.getStatus() != OrderStatus.REJECTED);
            if (hasPriorValidOrder) {
                throw new BadRequestException("FIRST_ORDER_ONLY", "This coupon is valid for first orders only");
            }
        }

        double discount;
        if (coupon.getDiscountType() == DiscountType.PERCENTAGE) {
            discount = subtotal * (coupon.getDiscountValue() / 100.0);
            if (coupon.getMaximumDiscount() > 0) {
                discount = Math.min(discount, coupon.getMaximumDiscount());
            }
        } else {
            discount = coupon.getDiscountValue();
        }
        discount = MoneyUtils.nonNegative(Math.min(discount, subtotal));
        return new CouponValidationResult(coupon, discount);
    }

    public void recordRedemption(Coupon coupon, String customerUid, String orderId, double discountAmount) {
        if (coupon == null) return;
        coupon.setUsedCount(coupon.getUsedCount() + 1);
        couponRepository.save(coupon);

        CouponRedemption redemption = new CouponRedemption();
        redemption.setId(IdGenerator.shortId("red"));
        redemption.setCouponId(coupon.getId());
        redemption.setCouponCode(coupon.getCode());
        redemption.setRestaurantId(coupon.getRestaurantId());
        redemption.setCustomerUid(customerUid);
        redemption.setOrderId(orderId);
        redemption.setDiscountAmount(discountAmount);
        redemption.setCreatedAt(System.currentTimeMillis());
        couponRepository.saveRedemption(redemption);
    }

    private void applyRequest(Coupon coupon, CouponRequest req, String code) {
        if (req.getDiscountType() == DiscountType.PERCENTAGE && req.getDiscountValue() > 100.0) {
            throw new BadRequestException("Percentage discount cannot exceed 100%");
        }
        coupon.setCode(code);
        coupon.setDescription(req.getDescription());
        coupon.setDiscountType(req.getDiscountType());
        coupon.setDiscountValue(MoneyUtils.round(req.getDiscountValue()));
        coupon.setMinimumOrder(MoneyUtils.nonNegative(req.getMinimumOrder()));
        coupon.setMaximumDiscount(MoneyUtils.nonNegative(req.getMaximumDiscount()));
        coupon.setUsageLimit(req.getUsageLimit());
        coupon.setPerCustomerLimit(req.getPerCustomerLimit());
        coupon.setFirstOrderOnly(req.isFirstOrderOnly());
        coupon.setStartDate(req.getStartDate());
        coupon.setExpiryDate(req.getExpiryDate());
        coupon.setActive(req.isActive());
    }

    public record CouponValidationResult(Coupon coupon, double discountAmount) {}
}
