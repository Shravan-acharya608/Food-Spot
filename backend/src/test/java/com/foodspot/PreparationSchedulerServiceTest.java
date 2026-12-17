package com.foodspot;

import com.foodspot.model.*;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PreparationScheduleRepository;
import com.foodspot.service.PreparationSchedulerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PreparationSchedulerServiceTest {

    @Mock private PreparationScheduleRepository scheduleRepository;
    @Mock private OrderRepository orderRepository;

    private OrderItemSnapshot snap(String id, String name, int qty, int prepMinutes) {
        OrderItemSnapshot s = new OrderItemSnapshot();
        s.setMenuItemId(id);
        s.setItemName(name);
        s.setQuantity(qty);
        s.setPreparationTimeMinutes(prepMinutes);
        return s;
    }

    @Test
    void respectsCookingCapacityWithoutBlindlySummingOrAssumingInfiniteParallelism() {
        when(scheduleRepository.findByOrderId(any())).thenReturn(Optional.empty());
        when(scheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.findByRestaurantId("rest_1")).thenReturn(List.of());

        PreparationSchedulerService scheduler = new PreparationSchedulerService(scheduleRepository, orderRepository);

        Order order = new Order();
        order.setId("ord_1");
        order.setOrderNumber("FS-1001");
        order.setRestaurantId("rest_1");
        order.setItemsSnapshot(List.of(
                snap("i1", "Masala Dosa", 2, 10),
                snap("i2", "Chicken Biryani", 1, 30)
        ));

        Restaurant threeStations = new Restaurant();
        threeStations.setId("rest_1");
        threeStations.setKitchenConcurrentCapacity(3);

        long now = 1_700_000_000_000L;
        PreparationSchedule sched3 = scheduler.scheduleOrder(threeStations, order, now);
        // 30m Biryani on Station 1, 10m Dosa on Station 2, 10m Dosa on Station 3 => 30 mins makespan (NOT 50 mins)
        assertEquals(30, sched3.getBaseMakespanMinutes());
        assertEquals(30, sched3.getTotalEstimatedMinutes());

        // Single-burner street-food cart (capacity=1) cannot cook simultaneously => 30 + 10 + 10 = 50 mins
        Restaurant oneStation = new Restaurant();
        oneStation.setId("rest_1");
        oneStation.setKitchenConcurrentCapacity(1);
        PreparationSchedule sched1 = scheduler.scheduleOrder(oneStation, order, now);
        assertEquals(50, sched1.getBaseMakespanMinutes());

        // 6 Dosas (10m each) on 2 stations => 3 waves of 10m = 30 mins (neither 10 nor 60)
        Order sixDosas = new Order();
        sixDosas.setId("ord_2");
        sixDosas.setOrderNumber("FS-1002");
        sixDosas.setRestaurantId("rest_1");
        sixDosas.setItemsSnapshot(List.of(snap("i1", "Masala Dosa", 6, 10)));
        Restaurant twoStations = new Restaurant();
        twoStations.setId("rest_1");
        twoStations.setKitchenConcurrentCapacity(2);
        PreparationSchedule sched6 = scheduler.scheduleOrder(twoStations, sixDosas, now);
        assertEquals(30, sched6.getBaseMakespanMinutes());
    }

    @Test
    void schedulesAdvanceOrderBackwardsFromArrivalAndIncludesWorkloadAndCookBusyBuffer() {
        when(scheduleRepository.findByOrderId(any())).thenReturn(Optional.empty());
        when(scheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        long now = 1_700_000_000_000L;
        long arrival = now + 90 * 60_000L; // 90 mins from now

        // Saturate 2-station kitchen with 3 overlapping scheduled orders near arrival
        List<Order> existing = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Order o = new Order();
            o.setId("existing_" + i);
            o.setStatus(OrderStatus.SCHEDULED);
            o.setScheduledPrepStartAt(arrival - 35 * 60_000L);
            o.setEstimatedReadyAt(arrival);
            o.setEstimatedPreparationTimeMinutes(25);
            o.setItemsSnapshot(List.of(snap("x" + i, "Curry", 2, 20)));
            existing.add(o);
        }
        when(orderRepository.findByRestaurantId("rest_1")).thenReturn(existing);

        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setKitchenConcurrentCapacity(2);
        rest.setKitchenBusyExtraMinutes(5);

        Order adv = new Order();
        adv.setId("ord_adv");
        adv.setOrderNumber("FS-ADV-1");
        adv.setRestaurantId("rest_1");
        adv.setAdvanceOrder(true);
        adv.setExpectedArrivalAt(arrival);
        adv.setItemsSnapshot(List.of(snap("i_biryani", "Chicken Biryani", 1, 30)));

        PreparationSchedulerService scheduler = new PreparationSchedulerService(scheduleRepository, orderRepository);
        PreparationSchedule sched = scheduler.scheduleOrder(rest, adv, now);

        assertEquals(30, sched.getBaseMakespanMinutes());
        assertTrue(sched.getWorkloadDelayMinutes() > 0, "Saturated overlapping orders should add workload delay");
        assertEquals(5, sched.getCookAdjustmentMinutes());
        assertEquals(30 + sched.getWorkloadDelayMinutes() + 5, sched.getTotalEstimatedMinutes());
        assertEquals(arrival, sched.getEstimatedReadyAt());
        assertEquals(arrival - sched.getTotalEstimatedMinutes() * 60_000L, sched.getScheduledPrepStartAt());
    }

    @Test
    void supportsZeroMinuteReadyToServeDishes() {
        when(scheduleRepository.findByOrderId(any())).thenReturn(Optional.empty());
        when(scheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.findByRestaurantId("rest_1")).thenReturn(List.of());

        PreparationSchedulerService scheduler = new PreparationSchedulerService(scheduleRepository, orderRepository);
        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setKitchenConcurrentCapacity(3);

        Order readyOrder = new Order();
        readyOrder.setId("ord_zero");
        readyOrder.setOrderNumber("FS-ZERO-1");
        readyOrder.setRestaurantId("rest_1");
        readyOrder.setItemsSnapshot(List.of(snap("i_water", "Bottled Water", 2, 0)));

        long now = 1_700_000_000_000L;
        PreparationSchedule sched = scheduler.scheduleOrder(rest, readyOrder, now);
        assertEquals(0, sched.getBaseMakespanMinutes());
        assertEquals(0, sched.getTotalEstimatedMinutes());
        assertEquals(0, readyOrder.getEstimatedPreparationTimeMinutes());
    }
}
