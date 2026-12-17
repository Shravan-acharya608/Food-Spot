package com.foodspot;

import com.foodspot.config.FirebaseConfig;
import com.foodspot.model.*;
import com.foodspot.repository.KitchenAnnouncementRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PreparationScheduleRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.KitchenAssistantService;
import com.foodspot.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KitchenAssistantServiceTest {

    @Mock private KitchenAnnouncementRepository announcementRepository;
    @Mock private PreparationScheduleRepository scheduleRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private RestaurantRepository restaurantRepository;
    @Mock private NotificationService notificationService;
    @Mock private PermissionGuard permissionGuard;
    @Mock private FirebaseConfig firebaseConfig;

    private OrderItemSnapshot snap(String id, String name, int qty, int prepMins) {
        OrderItemSnapshot s = new OrderItemSnapshot();
        s.setMenuItemId(id);
        s.setItemName(name);
        s.setQuantity(qty);
        s.setPreparationTimeMinutes(prepMins);
        return s;
    }

    @Test
    void walkInAndAdvanceDueAnnouncementsRequirePaidOrdersAndDeduplicate() {
        List<KitchenAnnouncement> saved = new ArrayList<>();
        when(announcementRepository.findByDedupeKey(any())).thenReturn(Optional.empty());
        when(announcementRepository.findByRestaurantId("rest_1")).thenAnswer(inv -> new ArrayList<>(saved));
        when(announcementRepository.save(any())).thenAnswer(inv -> {
            KitchenAnnouncement ka = inv.getArgument(0);
            saved.add(ka);
            return ka;
        });

        KitchenAssistantService assistant = new KitchenAssistantService(
                announcementRepository, scheduleRepository, orderRepository,
                restaurantRepository, notificationService, permissionGuard, firebaseConfig);

        // Unpaid order awaiting payment MUST NOT generate a kitchen announcement
        Order unpaid = new Order();
        unpaid.setId("ord_unpaid");
        unpaid.setRestaurantId("rest_1");
        unpaid.setStatus(OrderStatus.AWAITING_PAYMENT);
        unpaid.setPaymentStatus(PaymentStatus.PENDING);
        unpaid.setItemsSnapshot(List.of(snap("i1", "Chicken Biryani", 1, 20)));
        assertNull(assistant.announceNewOrder(unpaid, new Restaurant()));

        // Verified paid walk-in order
        Order walkIn = new Order();
        walkIn.setId("ord_walk");
        walkIn.setOrderNumber("FS-101");
        walkIn.setRestaurantId("rest_1");
        walkIn.setStatus(OrderStatus.PLACED);
        walkIn.setPaymentStatus(PaymentStatus.SUCCESS);
        walkIn.setTableReference("4");
        walkIn.setItemsSnapshot(List.of(
                snap("i1", "Chicken Biryani", 1, 20),
                snap("i2", "Fried Rice", 1, 15)
        ));

        KitchenAnnouncement walkMsg = assistant.announceNewOrder(walkIn, new Restaurant());
        assertNotNull(walkMsg);
        assertTrue(walkMsg.getMessage().contains("New order! Prepare 1 Chicken Biryani and 1 Fried Rice for Table Number 4."));

        // Immediate/late advance order announced via NEW_ORDER must NEVER be duplicated as PREP_START_DUE
        Order dueAdvImmediate = new Order();
        dueAdvImmediate.setId("ord_adv_now");
        dueAdvImmediate.setOrderNumber("FS-101B");
        dueAdvImmediate.setRestaurantId("rest_1");
        dueAdvImmediate.setAdvanceOrder(true);
        dueAdvImmediate.setStatus(OrderStatus.PLACED);
        dueAdvImmediate.setPaymentStatus(PaymentStatus.SUCCESS);
        dueAdvImmediate.setScheduledPrepStartAt(System.currentTimeMillis() - 10_000L);
        dueAdvImmediate.setEstimatedReadyAt(System.currentTimeMillis() + 10 * 60_000L);
        dueAdvImmediate.setEstimatedPreparationTimeMinutes(0);
        dueAdvImmediate.setItemsSnapshot(List.of(snap("i_tea", "Masala Tea", 1, 0)));
        KitchenAnnouncement immMsg = assistant.announceNewOrder(dueAdvImmediate, new Restaurant());
        assertNotNull(immMsg);
        assertEquals("NEW_ORDER", immMsg.getType());
        assertTrue(immMsg.getMessage().contains("0 mins prep"));

        // Due paid advance order announcement
        Order adv = new Order();
        adv.setId("ord_adv");
        adv.setOrderNumber("FS-102");
        adv.setRestaurantId("rest_1");
        adv.setAdvanceOrder(true);
        adv.setStatus(OrderStatus.SCHEDULED);
        adv.setPaymentStatus(PaymentStatus.SUCCESS);
        adv.setTableReference("4");
        adv.setScheduledPrepStartAt(System.currentTimeMillis() - 60_000L);
        adv.setExpectedArrivalAt(System.currentTimeMillis() + 29 * 60_000L);
        adv.setItemsSnapshot(List.of(snap("i1", "Chicken Biryani", 1, 20)));

        when(orderRepository.findByRestaurantId("rest_1")).thenReturn(List.of(unpaid, dueAdvImmediate, adv));
        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.empty());

        List<KitchenAnnouncement> due = assistant.evaluateDueAdvanceOrders("rest_1");
        assertEquals(1, due.size());
        assertTrue(due.get(0).getMessage().contains("Please start preparing 1 Chicken Biryani for Table Number 4"));

        // Second poll with saved covered keys / dedupeKey must NOT create duplicate voice instruction
        List<KitchenAnnouncement> secondSweep = assistant.evaluateDueAdvanceOrders("rest_1");
        assertTrue(secondSweep.isEmpty());
    }

    @Test
    void paymentAnnouncementTriggersOnlyForVerifiedSuccessfulPayment() {
        when(announcementRepository.findByDedupeKey(any())).thenReturn(Optional.empty());
        when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        KitchenAssistantService assistant = new KitchenAssistantService(
                announcementRepository, scheduleRepository, orderRepository,
                restaurantRepository, notificationService, permissionGuard, firebaseConfig);

        Order ord = new Order();
        ord.setId("ord_pay");
        ord.setOrderNumber("FS-909");
        ord.setRestaurantId("rest_1");
        ord.setTableReference("2");

        PaymentRecord failed = new PaymentRecord();
        failed.setStatus(PaymentStatus.FAILED);
        failed.setAmount(450.0);
        assertNull(assistant.announceVerifiedPayment(ord, failed));

        PaymentRecord paid = new PaymentRecord();
        paid.setStatus(PaymentStatus.SUCCESS);
        paid.setAmount(450.0);
        KitchenAnnouncement ka = assistant.announceVerifiedPayment(ord, paid);
        assertNotNull(ka);
        assertEquals("PAYMENT_CONFIRMED", ka.getType());
        assertTrue(ka.getMessage().contains("Payment confirmed!"));
        assertTrue(ka.getMessage().contains("Table Number 2"));
        verify(announcementRepository, times(1)).save(argThat(a -> "PAYMENT_CONFIRMED".equals(a.getType())));
    }

    @Test
    void consolidatesNearbySameDishAdvanceOrdersInIstWithoutMergingUnrelatedDishesOrDistantTimes() {
        List<KitchenAnnouncement> saved = new ArrayList<>();
        when(announcementRepository.findByDedupeKey(any())).thenReturn(Optional.empty());
        when(announcementRepository.findByRestaurantId("rest_1")).thenAnswer(inv -> new ArrayList<>(saved));
        when(announcementRepository.save(any())).thenAnswer(inv -> {
            KitchenAnnouncement ka = inv.getArgument(0);
            saved.add(ka);
            return ka;
        });

        KitchenAssistantService assistant = new KitchenAssistantService(
                announcementRepository, scheduleRepository, orderRepository,
                restaurantRepository, notificationService, permissionGuard, firebaseConfig);

        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setOwnerUid("owner_1");
        rest.setTimezone("Asia/Kolkata");
        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.of(rest));

        long now = System.currentTimeMillis();
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        // Align two orders exactly 10 minutes apart using fixed IST local clock format checks
        LocalTime baseTime = Instant.ofEpochMilli(now + 20 * 60_000L).atZone(ist).toLocalTime().withSecond(0).withNano(0);
        long ready1 = LocalDate.now(ist).atTime(baseTime).atZone(ist).toInstant().toEpochMilli();
        long ready2 = ready1 + 10 * 60_000L;
        long distantReady3 = ready1 + 4 * 3600_000L; // 4 hours later -> distant, must NOT merge!

        Order o1 = new Order();
        o1.setId("ord_b1");
        o1.setOrderNumber("FS-B1");
        o1.setRestaurantId("rest_1");
        o1.setAdvanceOrder(true);
        o1.setStatus(OrderStatus.SCHEDULED);
        o1.setPaymentStatus(PaymentStatus.SUCCESS);
        o1.setScheduledPrepStartAt(now - 30_000L); // due now
        o1.setEstimatedReadyAt(ready1);
        o1.setExpectedArrivalAt(ready1);
        o1.setItemsSnapshot(List.of(snap("dish_biryani", "Biryani", 3, 25)));

        Order o2 = new Order();
        o2.setId("ord_b2");
        o2.setOrderNumber("FS-B2");
        o2.setRestaurantId("rest_1");
        o2.setAdvanceOrder(true);
        o2.setStatus(OrderStatus.SCHEDULED);
        o2.setPaymentStatus(PaymentStatus.SUCCESS);
        o2.setScheduledPrepStartAt(now + 9 * 60_000L); // within lookahead + nearby ready time
        o2.setEstimatedReadyAt(ready2);
        o2.setExpectedArrivalAt(ready2);
        o2.setItemsSnapshot(List.of(snap("dish_biryani", "Biryani", 2, 25)));

        Order oDistant = new Order();
        oDistant.setId("ord_b3");
        oDistant.setOrderNumber("FS-B3");
        oDistant.setRestaurantId("rest_1");
        oDistant.setAdvanceOrder(true);
        oDistant.setStatus(OrderStatus.SCHEDULED);
        oDistant.setPaymentStatus(PaymentStatus.SUCCESS);
        oDistant.setScheduledPrepStartAt(distantReady3 - 25 * 60_000L);
        oDistant.setEstimatedReadyAt(distantReady3);
        oDistant.setExpectedArrivalAt(distantReady3);
        oDistant.setItemsSnapshot(List.of(snap("dish_biryani", "Biryani", 4, 25)));

        Order oOtherDish = new Order();
        oOtherDish.setId("ord_dosa");
        oOtherDish.setOrderNumber("FS-D1");
        oOtherDish.setRestaurantId("rest_1");
        oOtherDish.setAdvanceOrder(true);
        oOtherDish.setStatus(OrderStatus.SCHEDULED);
        oOtherDish.setPaymentStatus(PaymentStatus.SUCCESS);
        oOtherDish.setScheduledPrepStartAt(now - 20_000L); // due now
        oOtherDish.setEstimatedReadyAt(ready1);
        oOtherDish.setExpectedArrivalAt(ready1);
        oOtherDish.setItemsSnapshot(List.of(snap("dish_dosa", "Masala Dosa", 1, 10)));

        when(orderRepository.findByRestaurantId("rest_1")).thenReturn(List.of(o1, o2, oDistant, oOtherDish));

        List<KitchenAnnouncement> triggered = assistant.evaluateDueAdvanceOrders("rest_1");
        assertEquals(2, triggered.size(), "Expected 1 consolidated Biryani batch + 1 separate Dosa announcement");

        KitchenAnnouncement biryaniBatch = triggered.stream()
                .filter(a -> a.getMessage().contains("Biryani"))
                .findFirst().orElseThrow();
        assertTrue(biryaniBatch.getMessage().startsWith("Prepare 5 portions of Biryani."));
        assertTrue(biryaniBatch.getMessage().contains("Three portions are required by"));
        assertTrue(biryaniBatch.getMessage().contains("and two portions are required by"));
        assertFalse(biryaniBatch.getMessage().contains("9 portions"), "Distant order must not be merged");
        assertFalse(biryaniBatch.getCoveredOrderKeys() != null && biryaniBatch.getCoveredOrderKeys().stream().anyMatch(k -> k.contains("ord_b3")),
                "Distant order key must not be in consolidated batch");

        // Running sweep again must produce 0 duplicates
        assertTrue(assistant.evaluateDueAdvanceOrders("rest_1").isEmpty());

        // Board endpoint strictly returns paid eligible orders and consolidated summary
        UserProfile ownerProf = new UserProfile();
        ownerProf.setUid("owner_1");
        com.foodspot.security.AuthenticatedUser owner = new com.foodspot.security.AuthenticatedUser(ownerProf, true);
        when(permissionGuard.requireRestaurantAccess(owner, "rest_1", StaffPermission.MANAGE_KITCHEN)).thenReturn(rest);
        var board = assistant.getKitchenBoard(owner, "rest_1");
        @SuppressWarnings("unchecked")
        List<Order> boardOrders = (List<Order>) board.get("orders");
        assertEquals(4, boardOrders.size());
        assertEquals("Asia/Kolkata", board.get("timezone"));
    }
}
