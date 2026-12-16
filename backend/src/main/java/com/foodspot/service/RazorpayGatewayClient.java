package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.exception.BadRequestException;
import com.foodspot.model.Order;
import com.foodspot.model.Restaurant;
import com.foodspot.model.RestaurantPayoutConfig;
import com.foodspot.model.UserProfile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Service
public class RazorpayGatewayClient {

    private static final Logger log = LoggerFactory.getLogger(RazorpayGatewayClient.class);
    private static final String BASE_URL = "https://api.razorpay.com/v1";

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public RazorpayGatewayClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public String createOrder(String orderNumber, String orderId, String restaurantId, double amountInr) {
        return createOrder(orderNumber, orderId, restaurantId, amountInr, null, 0L);
    }

    public String createOrder(
            String orderNumber,
            String orderId,
            String restaurantId,
            double amountInr,
            String linkedAccountId,
            long ownerTransferPaise) {
        long paise = Math.max(100L, Math.round(amountInr * 100.0));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", paise);
        body.put("currency", "INR");
        body.put("receipt", orderNumber != null ? orderNumber : orderId);
        body.put("notes", Map.of(
                "orderId", orderId != null ? orderId : "",
                "restaurantId", restaurantId != null ? restaurantId : ""
        ));
        if (linkedAccountId != null && linkedAccountId.startsWith("acc_") && ownerTransferPaise >= 100L) {
            long transferPaise = Math.min(paise, ownerTransferPaise);
            body.put("transfers", java.util.List.of(Map.of(
                    "account", linkedAccountId,
                    "amount", transferPaise,
                    "currency", "INR",
                    "on_hold", 0,
                    "notes", Map.of("restaurantId", restaurantId != null ? restaurantId : "")
            )));
        }

        JsonNode json = postJson("/orders", body);
        String rzpOrderId = json.path("id").asText("");
        if (rzpOrderId.isBlank()) {
            throw new BadRequestException("RAZORPAY_ORDER_FAILED", "Payment gateway did not return an order identifier");
        }
        return rzpOrderId;
    }

    public String createRouteLinkedAccount(Restaurant restaurant, RestaurantPayoutConfig cfg, UserProfile owner) {
        String email = (owner != null && owner.getEmail() != null && !owner.getEmail().isBlank())
                ? owner.getEmail()
                : (restaurant.getContact() != null ? restaurant.getContact().getEmail() : null);
        String phone = (restaurant.getContact() != null && restaurant.getContact().getPhone() != null && !restaurant.getContact().getPhone().isBlank())
                ? restaurant.getContact().getPhone()
                : (owner != null ? owner.getPhone() : null);
        if (email == null || email.isBlank() || phone == null || phone.isBlank()) {
            throw new BadRequestException("OWNER_CONTACT_REQUIRED",
                    "Owner email and phone number are required to register a Razorpay Route linked account.");
        }

        Map<String, Object> address = new LinkedHashMap<>();
        address.put("street1", restaurant.getAddress() != null && restaurant.getAddress().getFullAddress() != null && !restaurant.getAddress().getFullAddress().isBlank()
                ? restaurant.getAddress().getFullAddress() : "Main Street");
        address.put("street2", restaurant.getName());
        address.put("city", restaurant.getAddress() != null && restaurant.getAddress().getCity() != null && !restaurant.getAddress().getCity().isBlank()
                ? restaurant.getAddress().getCity() : "Bengaluru");
        address.put("state", restaurant.getAddress() != null && restaurant.getAddress().getState() != null && !restaurant.getAddress().getState().isBlank()
                ? restaurant.getAddress().getState() : "Karnataka");
        address.put("postal_code", restaurant.getAddress() != null && restaurant.getAddress().getPostalCode() != null && !restaurant.getAddress().getPostalCode().isBlank()
                ? restaurant.getAddress().getPostalCode() : "560001");
        address.put("country", "IN");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("phone", phone.startsWith("+") ? phone : "+91" + phone.replaceAll("[^0-9]", ""));
        body.put("type", "route");
        body.put("reference_id", restaurant.getId());
        body.put("legal_business_name", cfg.getAccountHolderName());
        body.put("business_type", cfg.getBusinessType() != null ? cfg.getBusinessType() : "proprietorship");
        body.put("contact_name", cfg.getAccountHolderName());
        body.put("profile", Map.of(
                "category", "food_and_beverage",
                "subcategory", "restaurant",
                "addresses", Map.of("registered", address)
        ));
        body.put("bank_account", Map.of(
                "beneficiary_name", cfg.getAccountHolderName(),
                "account_number", cfg.getBankAccountNumber(),
                "ifsc_code", cfg.getIfscCode()
        ));

        JsonNode json = postAbsoluteJson("https://api.razorpay.com/v2/accounts", body);
        String accId = json.path("id").asText("");
        if (accId.isBlank()) {
            throw new BadRequestException("RAZORPAY_ROUTE_FAILED",
                    "Razorpay Route did not return a linked account identifier");
        }
        return accId;
    }

    public PaymentLinkResult createPaymentLink(Order order, String callbackUrl) {
        long paise = Math.max(100L, Math.round(order.getTotal() * 100.0));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", paise);
        body.put("currency", "INR");
        body.put("reference_id", order.getId());
        body.put("description", "FoodSpot Order " + order.getOrderNumber() + " - " + order.getRestaurantName());

        Map<String, Object> customer = new LinkedHashMap<>();
        if (order.getCustomerName() != null && !order.getCustomerName().isBlank()) {
            customer.put("name", order.getCustomerName());
        }
        if (order.getCustomerPhone() != null && !order.getCustomerPhone().isBlank()) {
            customer.put("contact", order.getCustomerPhone());
        }
        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            customer.put("email", order.getCustomerEmail());
        }
        if (!customer.isEmpty()) {
            body.put("customer", customer);
        }
        if (callbackUrl != null && !callbackUrl.isBlank()) {
            body.put("callback_url", callbackUrl);
            body.put("callback_method", "get");
        }
        body.put("notes", Map.of(
                "orderId", order.getId(),
                "restaurantId", order.getRestaurantId() != null ? order.getRestaurantId() : ""
        ));

        JsonNode json = postJson("/payment_links", body);
        return new PaymentLinkResult(json.path("id").asText(""), json.path("short_url").asText(""));
    }

    public String createRefund(String gatewayPaymentId, double amountInr, String reason) {
        if (gatewayPaymentId == null || gatewayPaymentId.isBlank()) {
            throw new BadRequestException("MISSING_PAYMENT_REFERENCE", "Gateway payment ID is required to process live refund");
        }
        long paise = Math.max(100L, Math.round(amountInr * 100.0));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", paise);
        if (reason != null && !reason.isBlank()) {
            body.put("notes", Map.of("reason", reason));
        }

        JsonNode json = postJson("/payments/" + gatewayPaymentId + "/refund", body);
        String refundId = json.path("id").asText("");
        if (refundId.isBlank()) {
            throw new BadRequestException("RAZORPAY_REFUND_FAILED", "Payment gateway did not return a refund reference");
        }
        return refundId;
    }

    public Optional<VpaValidationResult> validateUpiVpa(String vpa) {
        if (!properties.isRazorpayConfigured() || vpa == null || vpa.isBlank()) {
            return Optional.empty();
        }
        try {
            String rawCreds = properties.getRazorpayKeyId().trim() + ":" + properties.getRazorpayKeySecret().trim();
            String basicAuth = Base64.getEncoder().encodeToString(rawCreds.getBytes(StandardCharsets.UTF_8));
            String jsonBody = objectMapper.writeValueAsString(Map.of("vpa", vpa.trim()));

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/payments/validate/vpa"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 300) {
                log.debug("Razorpay validate VPA {} returned HTTP {}", vpa, resp.statusCode());
                return Optional.empty();
            }
            JsonNode json = objectMapper.readTree(resp.body());
            boolean success = json.path("success").asBoolean(false);
            if (!success) {
                return Optional.empty();
            }
            return Optional.of(new VpaValidationResult(
                    json.path("vpa").asText(vpa.trim()),
                    true,
                    json.path("customer_name").asText("")
            ));
        } catch (Exception ex) {
            log.debug("Razorpay validate VPA failed for {}: {}", vpa, ex.getMessage());
            return Optional.empty();
        }
    }

    protected JsonNode postJson(String path, Map<String, Object> payload) {
        return postAbsoluteJson(BASE_URL + path, payload);
    }

    protected JsonNode postAbsoluteJson(String absoluteUrl, Map<String, Object> payload) {
        if (!properties.isRazorpayConfigured()) {
            throw new BadRequestException("GATEWAY_UNCONFIGURED", "Razorpay key credentials are not configured");
        }
        try {
            String rawCreds = properties.getRazorpayKeyId().trim() + ":" + properties.getRazorpayKeySecret().trim();
            String basicAuth = Base64.getEncoder().encodeToString(rawCreds.getBytes(StandardCharsets.UTF_8));
            String jsonBody = objectMapper.writeValueAsString(payload);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(absoluteUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 300) {
                log.warn("Razorpay {} returned HTTP {}: {}", absoluteUrl, resp.statusCode(), resp.body());
                String errDesc = extractErrorMessage(resp.body());
                throw new BadRequestException("RAZORPAY_API_ERROR",
                        "Payment gateway error" + (errDesc != null ? ": " + errDesc : ""));
            }
            return objectMapper.readTree(resp.body());
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Razorpay request {} failed: {}", absoluteUrl, ex.getMessage());
            throw new BadRequestException("RAZORPAY_UNAVAILABLE", "Unable to reach payment gateway right now");
        }
    }

    private String extractErrorMessage(String body) {
        try {
            JsonNode errNode = objectMapper.readTree(body).path("error");
            String desc = errNode.path("description").asText("");
            return desc.isBlank() ? null : desc;
        } catch (Exception ignored) {
            return null;
        }
    }

    public record PaymentLinkResult(String id, String shortUrl) {}

    public record VpaValidationResult(String vpa, boolean verified, String customerName) {}
}
