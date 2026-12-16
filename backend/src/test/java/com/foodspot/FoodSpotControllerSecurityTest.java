package com.foodspot;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "foodspot.whatsapp-verify-token=test-webhook-verify-token",
        "foodspot.qr-hmac-secret=test-qr-hmac-secret-at-least-32-chars-long"
})
@AutoConfigureMockMvc
class FoodSpotControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void publicConfigAndHealthEndpointsWorkWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/public/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"));

        mockMvc.perform(get("/api/public/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.appName").value("FoodSpot"));
    }

    @Test
    void protectedEndpointsRejectAnonymousRequestsWith401() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/payment-mode"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/payment-mode")
                .contentType("application/json")
                .content("{\"demoPaymentsEnabled\":true,\"password\":\"SecretPass#2026\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/payment-mode/password")
                .contentType("application/json")
                .content("{\"newPassword\":\"SecretPass#2026\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/orders")
                .contentType("application/json")
                .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/restaurant/kitchen/board?restaurantId=rest_1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void whatsappWebhookVerificationValidatesToken() throws Exception {
        mockMvc.perform(get("/api/whatsapp/webhook")
                .param("hub.mode", "subscribe")
                .param("hub.verify_token", "test-webhook-verify-token")
                .param("hub.challenge", "challenge_12345"))
                .andExpect(status().isOk())
                .andExpect(content().string("challenge_12345"));

        mockMvc.perform(get("/api/whatsapp/webhook")
                .param("hub.mode", "subscribe")
                .param("hub.verify_token", "wrong-token")
                .param("hub.challenge", "challenge_12345"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/whatsapp/webhook")
                .param("hub.mode", "subscribe")
                .param("hub.challenge", "challenge_12345"))
                .andExpect(status().isForbidden());
    }
}
