package com.foodspot.controller;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.ApiResponse;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.model.Restaurant;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.RestaurantService;
import com.foodspot.service.WhatsAppChatbotService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class WhatsAppController {

    private final WhatsAppChatbotService chatbotService;
    private final RestaurantService restaurantService;
    private final AppProperties properties;
    private final PermissionGuard permissionGuard;
    private final ObjectMapper objectMapper;

    public WhatsAppController(
            WhatsAppChatbotService chatbotService,
            RestaurantService restaurantService,
            AppProperties properties,
            PermissionGuard permissionGuard,
            ObjectMapper objectMapper) {
        this.chatbotService = chatbotService;
        this.restaurantService = restaurantService;
        this.properties = properties;
        this.permissionGuard = permissionGuard;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/api/public/restaurants/{restaurantId}/whatsapp-link")
    public ApiResponse<Map<String, String>> restaurantWhatsAppLink(@PathVariable String restaurantId) {
        Restaurant r = restaurantService.getPublicById(restaurantId);
        return ApiResponse.ok(Map.of(
                "restaurantId", r.getId(),
                "restaurantName", r.getName(),
                "whatsappBusinessNumber", properties.getWhatsappBusinessNumber(),
                "whatsappLink", chatbotService.buildRestaurantWhatsAppLink(r)
        ));
    }

    @GetMapping(value = "/api/whatsapp/webhook", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> verifyWebhook(
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String verifyToken,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        String expectedToken = properties.getWhatsappVerifyToken();
        if ("subscribe".equals(mode)
                && expectedToken != null && !expectedToken.isBlank()
                && verifyToken != null
                && com.foodspot.utility.CryptoUtils.constantTimeEquals(expectedToken, verifyToken)) {
            return ResponseEntity.ok(challenge != null ? challenge : "");
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
    }

    @PostMapping("/api/whatsapp/webhook")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> receiveWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature) throws Exception {
        if (!chatbotService.verifyWebhookSignature(rawBody, signature)) {
            throw new ForbiddenException("Invalid WhatsApp webhook signature");
        }
        Map<String, Object> parsed = objectMapper.readValue(rawBody, Map.class);
        List<Map<String, String>> replies = chatbotService.handleWebhookPayload(parsed);
        return ApiResponse.ok("Webhook processed", Map.of(
                "processedCount", replies.size(),
                "replies", replies
        ));
    }

    @PostMapping("/api/admin/whatsapp/simulate")
    public ApiResponse<Map<String, String>> simulateWhatsAppMessage(@RequestBody Map<String, String> body) {
        AuthenticatedUser user = permissionGuard.currentUser();
        if (!user.isAdmin()
                && !user.hasRole(com.foodspot.model.UserRole.RESTAURANT_OWNER)
                && !user.hasRole(com.foodspot.model.UserRole.RESTAURANT_MANAGER)) {
            throw new ForbiddenException("Admin or restaurant partner access required");
        }
        String phone = body.getOrDefault("from", "+919999999999");
        String message = body.getOrDefault("message", "menu");
        String reply = chatbotService.processIncomingMessage(phone, message);
        return ApiResponse.ok(Map.of("from", phone, "message", message, "reply", reply));
    }
}
