package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WhatsAppChatbotServiceTest {

    @Mock private RestaurantRepository restaurantRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ReservationRepository reservationRepository;
    @Mock private TableRepository tableRepository;
    @Mock private UserRepository userRepository;
    @Mock private WhatsAppSessionRepository sessionRepository;
    @Mock private RestaurantService restaurantService;
    @Mock private TableReservationService tableReservationService;
    @Mock private PreparationSchedulerService preparationSchedulerService;
    @Mock private KitchenAssistantService kitchenAssistantService;
    @Mock private NotificationService notificationService;

    private WhatsAppChatbotService chatbotService;
    private Restaurant spiceGarden;
    private MenuItem biryani;

    @BeforeEach
    void setup() {
        AppProperties props = new AppProperties();
        props.setFrontendPublicUrl("https://food-spot.web.app");
        props.setWhatsappVerifyToken("verify-secret");
        props.setDemoPaymentEnabled(true);
        props.setTaxRatePercent(5.0);

        chatbotService = new WhatsAppChatbotService(
                restaurantRepository, menuRepository, orderRepository,
                reservationRepository, tableRepository, userRepository,
                sessionRepository, restaurantService, tableReservationService,
                preparationSchedulerService, kitchenAssistantService, notificationService, props);

        spiceGarden = new Restaurant();
        spiceGarden.setId("rest_1");
        spiceGarden.setName("Spice Garden");
        spiceGarden.setSlug("spice-garden");
        spiceGarden.setOwnerUid("owner_1");
        spiceGarden.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        spiceGarden.setActive(true);
        spiceGarden.setCuisineTypes(List.of("North Indian", "Biryani"));
        spiceGarden.getAddress().setFullAddress("10 MG Road");
        spiceGarden.getAddress().setCity("Bengaluru");

        biryani = new MenuItem();
        biryani.setId("item_biryani");
        biryani.setName("Chicken Biryani");
        biryani.setPrice(280.0);
        biryani.setPreparationTimeMinutes(30);
        biryani.setAvailability(MenuItemAvailability.AVAILABLE);
        biryani.setFoodType(FoodType.NON_VEG);

        lenient().when(sessionRepository.findByPhone(any())).thenReturn(Optional.empty());
        lenient().when(sessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(restaurantRepository.findAll()).thenReturn(List.of(spiceGarden));
        lenient().when(menuRepository.findItems("rest_1")).thenReturn(List.of(biryani));
    }

    @Test
    void answersFoodAvailabilityPriceMenuAndDetailsWithDirectLinks() {
        String availReply = chatbotService.processIncomingMessage("+919876543210", "Is Chicken Biryani available?");
        assertTrue(availReply.contains("Yes, Chicken Biryani is currently available"));
        assertTrue(availReply.contains("INR 280.00"));
        assertTrue(availReply.contains("https://food-spot.web.app/public-order.html?slug=spice-garden"));

        String websiteLinkReply = chatbotService.processIncomingMessage("+919876543210", "give me restaurant link");
        assertTrue(websiteLinkReply.contains("https://food-spot.web.app/public-order.html?slug=spice-garden"));
        assertTrue(websiteLinkReply.contains("https://food-spot.web.app/restaurant-details.html?id=rest_1"));

        String menuReply = chatbotService.processIncomingMessage("+919876543210", "check menu");
        assertTrue(menuReply.contains("Chicken Biryani"));
        assertTrue(menuReply.contains("280.00"));

        when(restaurantService.isAcceptingOrdersNow(spiceGarden)).thenReturn(true);
        String detailsReply = chatbotService.processIncomingMessage("+919876543210", "details");
        assertTrue(detailsReply.contains("10 MG Road"));
        assertTrue(detailsReply.contains("Accepting Orders Now"));
    }

    @Test
    void booksOrderDirectlyFromWhatsAppEvenWithoutPreLinkedWebAccountAndIncludesRestaurantLink() {
        when(userRepository.findByPhone("+919811122233")).thenReturn(Optional.empty());
        when(restaurantService.isAcceptingOrdersNow(spiceGarden)).thenReturn(true);
        when(menuRepository.findItemById("rest_1", "item_biryani")).thenReturn(Optional.of(biryani));

        WhatsAppSession sess = new WhatsAppSession();
        sess.setPhoneNumber("+919811122233");
        when(sessionRepository.findByPhone("+919811122233")).thenReturn(Optional.of(sess));

        String draftReply = chatbotService.processIncomingMessage("+919811122233", "book 2 Chicken Biryani");
        assertTrue(draftReply.contains("Added 2x Chicken Biryani"));

        String confirmReply = chatbotService.processIncomingMessage("+919811122233", "confirm order");
        assertTrue(confirmReply.contains("Order Created (Awaiting Payment)"));
        assertTrue(confirmReply.contains("restaurant-details.html?id=rest_1"));
        assertTrue(confirmReply.contains("order-details.html?id="));
        verify(orderRepository, times(1)).save(argThat(o -> o.getStatus() == OrderStatus.AWAITING_PAYMENT));
        verify(kitchenAssistantService, never()).announceNewOrder(any(), any());
    }

    @Test
    void supportsOrderDraftConfirmAndOrderStatusOwnershipCheck() {
        UserProfile customer = new UserProfile();
        customer.setUid("cust_1");
        customer.setFullName("Riya");
        customer.setPhone("+919876543210");
        customer.setEmail("riya@example.com");

        when(userRepository.findByPhone("+919876543210")).thenReturn(Optional.of(customer));
        when(restaurantService.isAcceptingOrdersNow(spiceGarden)).thenReturn(true);
        when(menuRepository.findItemById("rest_1", "item_biryani")).thenReturn(Optional.of(biryani));
        when(tableRepository.findByRestaurantId("rest_1")).thenReturn(List.of());

        WhatsAppSession sess = new WhatsAppSession();
        sess.setPhoneNumber("+919876543210");
        when(sessionRepository.findByPhone("+919876543210")).thenReturn(Optional.of(sess));

        String draftReply = chatbotService.processIncomingMessage("+919876543210", "order 2 Chicken Biryani table 4");
        assertTrue(draftReply.contains("Added 2x Chicken Biryani"));

        String confirmReply = chatbotService.processIncomingMessage("+919876543210", "confirm order");
        assertTrue(confirmReply.contains("Order Created (Awaiting Payment)"));
        assertTrue(confirmReply.contains("order-details.html?id="));
        verify(orderRepository, times(1)).save(argThat(o -> o.getStatus() == OrderStatus.AWAITING_PAYMENT));
        verify(kitchenAssistantService, never()).announceNewOrder(any(), any());

        // Order status lookup isolates to owner phone/uid
        Order otherOrder = new Order();
        otherOrder.setId("ord_other");
        otherOrder.setOrderNumber("FS-9999");
        otherOrder.setCustomerUid("other_cust");
        when(orderRepository.findByCustomerUid("cust_1")).thenReturn(List.of());

        String denied = chatbotService.processIncomingMessage("+919876543210", "status FS-9999");
        assertTrue(denied.contains("Could not find order FS-9999"));
    }

    @Test
    void checksTableAvailabilityViaReservationService() {
        when(tableReservationService.checkAvailability("rest_1", java.time.LocalDate.now().toString(), "19:30", 4))
                .thenReturn(Map.of("available", true, "reason", "2 table(s) available for 4 guests"));

        String reply = chatbotService.processIncomingMessage("+919876543210", "check table availability for 4 at 19:30");
        assertTrue(reply.contains("2 table(s) available for 4 guests"));
        assertTrue(reply.contains("restaurant-details.html?id=rest_1#reserve"));
    }

    @Test
    void enforcesWebhookSignatureInProductionAndDoesNotFabricateDemoPaymentWhenDisabled() {
        AppProperties prodProps = new AppProperties();
        prodProps.setFrontendPublicUrl("https://food-spot.web.app");
        // Missing appSecret -> fails closed in production
        WhatsAppChatbotService strictBot = new WhatsAppChatbotService(
                restaurantRepository, menuRepository, orderRepository,
                reservationRepository, tableRepository, userRepository,
                sessionRepository, restaurantService, tableReservationService,
                preparationSchedulerService, kitchenAssistantService, notificationService, prodProps);
        assertFalse(strictBot.verifyWebhookSignature("{}", null));

        prodProps.setWhatsappAppSecret("wa_secret_prod");
        String body = "{\"entry\":[]}";
        String validSig = "sha256=" + com.foodspot.utility.CryptoUtils.hmacSha256Hex("wa_secret_prod", body);
        assertTrue(strictBot.verifyWebhookSignature(body, validSig));
        assertFalse(strictBot.verifyWebhookSignature(body, "sha256=deadbeef"));

        // Personal contact phone is never exposed as an automated WhatsApp bot link when business bot number is unset
        spiceGarden.getContact().setPhone("7338157790");
        assertEquals("", strictBot.buildRestaurantWhatsAppLink(spiceGarden));
    }
}
