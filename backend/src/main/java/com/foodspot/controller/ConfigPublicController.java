package com.foodspot.controller;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.dto.ApiResponse;
import com.foodspot.model.Coupon;
import com.foodspot.model.PlatformCategory;
import com.foodspot.service.AdminService;
import com.foodspot.service.CouponService;
import com.foodspot.service.SeoService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class ConfigPublicController {

    private final AppProperties properties;
    private final FirebaseConfig firebaseConfig;
    private final AdminService adminService;
    private final CouponService couponService;
    private final SeoService seoService;

    public ConfigPublicController(
            AppProperties properties,
            FirebaseConfig firebaseConfig,
            AdminService adminService,
            CouponService couponService,
            SeoService seoService) {
        this.properties = properties;
        this.firebaseConfig = firebaseConfig;
        this.adminService = adminService;
        this.couponService = couponService;
        this.seoService = seoService;
    }

    @GetMapping({"/", "/api/public/health"})
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of(
                "status", "UP",
                "service", "FoodSpot Backend",
                "firebaseConfigured", firebaseConfig.isConfigured()
        ));
    }

    @GetMapping("/api/public/config")
    public ApiResponse<Map<String, Object>> publicConfig() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("appName", "FoodSpot");
        cfg.put("firebaseConfigured", firebaseConfig.isConfigured());
        cfg.put("paymentProvider", properties.isRazorpayConfigured() ? "RAZORPAY" : "DEMO_SANDBOX");
        cfg.put("demoPaymentEnabled", properties.isDemoPaymentEnabled());
        cfg.put("razorpayKeyId", properties.isRazorpayConfigured() ? properties.getRazorpayKeyId() : "");
        cfg.put("mapsConfigured", properties.isMapsConfigured());
        cfg.put("phoneOtpEnabled", properties.isPhoneOtpEnabled());
        cfg.put("emailNotificationsConfigured", properties.isEmailProviderConfigured());
        cfg.put("taxRatePercent", properties.getTaxRatePercent());
        return ApiResponse.ok(cfg);
    }

    @GetMapping("/api/public/categories")
    public ApiResponse<List<PlatformCategory>> categories() {
        return ApiResponse.ok(adminService.listCategories());
    }

    @GetMapping("/api/public/offers")
    public ApiResponse<List<Coupon>> offers() {
        return ApiResponse.ok(couponService.listAllActiveOffers());
    }

    @GetMapping(value = "/restaurant/{slug}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> restaurantSeoPage(@PathVariable String slug) {
        return ResponseEntity.ok(seoService.renderRestaurantSeoHtml(slug));
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemapXml() {
        return ResponseEntity.ok(seoService.renderSitemapXml());
    }

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> robotsTxt() {
        return ResponseEntity.ok(seoService.renderRobotsTxt());
    }
}
