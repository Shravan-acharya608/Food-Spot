package com.foodspot.controller;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.dto.ApiResponse;
import com.foodspot.model.Coupon;
import com.foodspot.model.MenuItem;
import com.foodspot.model.MenuItemAvailability;
import com.foodspot.model.PlatformCategory;
import com.foodspot.model.Restaurant;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.PlatformConfigRepository;
import com.foodspot.service.AdminService;
import com.foodspot.service.CouponService;
import com.foodspot.service.RestaurantService;
import com.foodspot.service.SeoService;
import com.foodspot.utility.PaymentModePolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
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
    private final RestaurantService restaurantService;
    private final MenuRepository menuRepository;
    private PlatformConfigRepository platformConfigRepository;

    public ConfigPublicController(
            AppProperties properties,
            FirebaseConfig firebaseConfig,
            AdminService adminService,
            CouponService couponService,
            SeoService seoService,
            RestaurantService restaurantService,
            MenuRepository menuRepository) {
        this.properties = properties;
        this.firebaseConfig = firebaseConfig;
        this.adminService = adminService;
        this.couponService = couponService;
        this.seoService = seoService;
        this.restaurantService = restaurantService;
        this.menuRepository = menuRepository;
    }

    @Autowired(required = false)
    public void setPlatformConfigRepository(PlatformConfigRepository platformConfigRepository) {
        this.platformConfigRepository = platformConfigRepository;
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
        boolean demoEnabled = PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository);
        String resolvedProvider = PaymentModePolicy.resolvePublicProvider(properties, platformConfigRepository);
        cfg.put("appName", "FoodSpot");
        cfg.put("firebaseConfigured", firebaseConfig.isConfigured());
        cfg.put("paymentProvider", resolvedProvider);
        cfg.put("onlinePaymentConfigured", properties.isRazorpayConfigured() || demoEnabled);
        cfg.put("demoPaymentEnabled", demoEnabled);
        cfg.put("razorpayKeyId", !demoEnabled && properties.isRazorpayConfigured() ? properties.getRazorpayKeyId() : "");
        cfg.put("mapsConfigured", properties.isMapsConfigured());
        cfg.put("phoneOtpEnabled", properties.isPhoneOtpEnabled());
        cfg.put("emailNotificationsConfigured", properties.isEmailProviderConfigured());
        cfg.put("taxRatePercent", properties.getTaxRatePercent());
        cfg.put("whatsappBusinessNumber", properties.isWhatsappBusinessNumberConfigured() ? properties.getWhatsappBusinessNumber() : "");
        cfg.put("whatsappBusinessConfigured", properties.isWhatsappBusinessNumberConfigured());
        cfg.put("whatsappConfigured", properties.isWhatsappConfigured());
        cfg.put("homeBundleEndpoint", true);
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

    @GetMapping("/api/public/home")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> homeBundle() {
        List<PlatformCategory> categories = adminService.listCategories();
        Map<String, Object> discovery = restaurantService.discoverPublicRestaurants(
                null, null, null, null, null, null, null, null, null, "popularity", 0, 6);
        List<Map<String, Object>> restCards = (List<Map<String, Object>>) discovery.getOrDefault("items", List.of());

        List<Map<String, Object>> popularItems = new ArrayList<>();
        int scanned = 0;
        for (Map<String, Object> entry : restCards) {
            if (scanned >= 3 || popularItems.size() >= 6) {
                break;
            }
            Object restObj = entry.get("restaurant");
            if (restObj instanceof Restaurant rest) {
                scanned++;
                menuRepository.findItems(rest.getId()).stream()
                        .filter(i -> i.getAvailability() == MenuItemAvailability.AVAILABLE)
                        .limit(2)
                        .forEach(item -> popularItems.add(Map.of("restaurant", rest, "item", item)));
            }
        }

        List<Coupon> offers = couponService.listAllActiveOffers();
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("categories", categories);
        bundle.put("restaurants", restCards);
        bundle.put("popularItems", popularItems);
        bundle.put("offers", offers);
        return ApiResponse.ok(bundle);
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
