package com.foodspot.repository;

import com.foodspot.model.Coupon;
import com.foodspot.model.CouponRedemption;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class CouponRepository {

    public static final String COUPONS = "coupons";
    public static final String REDEMPTIONS = "couponRedemptions";

    private final FirestoreRepositorySupport support;

    public CouponRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Coupon save(Coupon coupon) {
        support.setDoc(COUPONS, coupon.getId(), coupon);
        return coupon;
    }

    public Optional<Coupon> findById(String couponId) {
        return support.getById(COUPONS, couponId, Coupon.class);
    }

    public List<Coupon> findByRestaurantId(String restaurantId) {
        return support.getWhereEqual(COUPONS, "restaurantId", restaurantId, Coupon.class);
    }

    public List<Coupon> findAll() {
        return support.getAll(COUPONS, Coupon.class);
    }

    public void delete(String couponId) {
        support.deleteDoc(COUPONS, couponId);
    }

    public CouponRedemption saveRedemption(CouponRedemption redemption) {
        support.setDoc(REDEMPTIONS, redemption.getId(), redemption);
        return redemption;
    }

    public List<CouponRedemption> findRedemptionsByCouponId(String couponId) {
        return support.getWhereEqual(REDEMPTIONS, "couponId", couponId, CouponRedemption.class);
    }
}
