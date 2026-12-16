package com.foodspot.service;

import com.foodspot.model.*;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PreparationScheduleRepository;
import com.foodspot.utility.IdGenerator;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Capacity-aware preparation scheduling engine.
 * Calculates start and completion schedules using customer arrival time,
 * cook-entered per-item preparation times, item quantities, active kitchen workload,
 * existing scheduled orders, and cook busy/delay adjustments without blindly
 * summing all prep times or assuming infinite parallel cooking capacity.
 */
@Service
public class PreparationSchedulerService {

    private final PreparationScheduleRepository scheduleRepository;
    private final OrderRepository orderRepository;

    public PreparationSchedulerService(
            PreparationScheduleRepository scheduleRepository,
            OrderRepository orderRepository) {
        this.scheduleRepository = scheduleRepository;
        this.orderRepository = orderRepository;
    }

    public PreparationSchedule scheduleOrder(Restaurant restaurant, Order order, long nowMs) {
        int capacity = restaurant != null ? Math.max(1, restaurant.getKitchenConcurrentCapacity()) : 3;
        int kitchenBusyExtra = restaurant != null ? Math.max(0, restaurant.getKitchenBusyExtraMinutes()) : 0;

        List<OrderItemSnapshot> items = order.getItemsSnapshot() != null ? order.getItemsSnapshot() : List.of();
        List<UnitJob> unitJobs = new ArrayList<>();
        int fallbackPrep = restaurant != null && restaurant.getDeliverySettings() != null
                ? Math.max(5, restaurant.getDeliverySettings().getEstimatedPreparationMinutes())
                : 15;

        for (OrderItemSnapshot snap : items) {
            int qty = Math.max(1, snap.getQuantity());
            int unitPrep = snap.getPreparationTimeMinutes() > 0 ? snap.getPreparationTimeMinutes() : fallbackPrep;
            // Cap expansion per item line to keep LPT fast even on very large orders
            int expandedCount = Math.min(qty, 60);
            int extraBatches = qty > 60 ? (int) Math.ceil((qty - 60) / (double) capacity) : 0;
            for (int i = 0; i < expandedCount; i++) {
                unitJobs.add(new UnitJob(snap.getMenuItemId(), snap.getItemName(), unitPrep));
            }
            if (extraBatches > 0) {
                unitJobs.add(new UnitJob(snap.getMenuItemId(), snap.getItemName(), unitPrep * extraBatches));
            }
        }

        if (unitJobs.isEmpty()) {
            unitJobs.add(new UnitJob("default", "Order Items", fallbackPrep));
        }

        // Longest Processing Time first (LPT) across C parallel cooking stations
        unitJobs.sort((a, b) -> Integer.compare(b.prepMinutes, a.prepMinutes));
        int[] stationLoads = new int[capacity];
        List<AssignedUnit> assignedUnits = new ArrayList<>();

        for (UnitJob job : unitJobs) {
            int minStation = 0;
            for (int s = 1; s < capacity; s++) {
                if (stationLoads[s] < stationLoads[minStation]) {
                    minStation = s;
                }
            }
            int startOffset = stationLoads[minStation];
            int finishOffset = startOffset + job.prepMinutes;
            stationLoads[minStation] = finishOffset;
            assignedUnits.add(new AssignedUnit(job, minStation + 1, startOffset, finishOffset));
        }

        int baseMakespanMinutes = 0;
        for (int load : stationLoads) {
            baseMakespanMinutes = Math.max(baseMakespanMinutes, load);
        }

        long targetWindowEnd = order.isAdvanceOrder() && order.getExpectedArrivalAt() > 0
                ? order.getExpectedArrivalAt()
                : nowMs + baseMakespanMinutes * 60_000L;
        long targetWindowStart = order.isAdvanceOrder() && order.getExpectedArrivalAt() > 0
                ? Math.max(nowMs, order.getExpectedArrivalAt() - baseMakespanMinutes * 60_000L)
                : nowMs;

        int workloadDelayMinutes = computeOverlappingWorkloadDelay(
                order.getRestaurantId(), order.getId(), capacity,
                targetWindowStart, targetWindowEnd, baseMakespanMinutes, nowMs);

        int cookAdjustmentMinutes = kitchenBusyExtra + Math.max(0, order.getDelayMinutes());
        int totalEstimatedMinutes = Math.max(1, baseMakespanMinutes + workloadDelayMinutes + cookAdjustmentMinutes);

        long scheduledPrepStartAt;
        long estimatedReadyAt;

        if (order.isAdvanceOrder() && order.getExpectedArrivalAt() > 0) {
            long idealStart = order.getExpectedArrivalAt() - (totalEstimatedMinutes * 60_000L);
            if (idealStart <= nowMs) {
                scheduledPrepStartAt = nowMs;
                estimatedReadyAt = nowMs + (totalEstimatedMinutes * 60_000L);
            } else {
                scheduledPrepStartAt = idealStart;
                estimatedReadyAt = order.getExpectedArrivalAt();
            }
        } else {
            scheduledPrepStartAt = nowMs + (workloadDelayMinutes * 60_000L);
            estimatedReadyAt = nowMs + (totalEstimatedMinutes * 60_000L);
        }

        // Build per-item aggregated tasks aligned to finish cleanly at estimatedReadyAt
        Map<String, List<AssignedUnit>> byItemKey = new LinkedHashMap<>();
        for (AssignedUnit au : assignedUnits) {
            String key = (au.job.menuItemId != null ? au.job.menuItemId : "") + "|" + au.job.itemName;
            byItemKey.computeIfAbsent(key, k -> new ArrayList<>()).add(au);
        }

        List<PreparationSchedule.ScheduledDishTask> tasks = new ArrayList<>();
        for (OrderItemSnapshot snap : items) {
            String key = (snap.getMenuItemId() != null ? snap.getMenuItemId() : "") + "|" + snap.getItemName();
            List<AssignedUnit> units = byItemKey.getOrDefault(key, List.of());
            int minStation = units.stream().mapToInt(u -> u.stationNumber).min().orElse(1);
            int maxSpan = units.stream().mapToInt(u -> u.finishOffset).max().orElse(snap.getPreparationTimeMinutes());
            int unitPrep = snap.getPreparationTimeMinutes() > 0 ? snap.getPreparationTimeMinutes() : fallbackPrep;
            int minFinishFromEnd = baseMakespanMinutes - maxSpan;

            long plannedFinishAt = estimatedReadyAt - (minFinishFromEnd * 60_000L);
            long plannedStartAt = Math.max(scheduledPrepStartAt,
                    plannedFinishAt - (Math.max(unitPrep, maxSpan - units.stream().mapToInt(u -> u.startOffset).min().orElse(0)) * 60_000L));

            PreparationSchedule.ScheduledDishTask task = new PreparationSchedule.ScheduledDishTask();
            task.setMenuItemId(snap.getMenuItemId());
            task.setItemName(snap.getItemName());
            task.setQuantity(snap.getQuantity());
            task.setUnitPrepMinutes(unitPrep);
            task.setStationIndex(minStation);
            task.setPlannedStartAt(plannedStartAt);
            task.setPlannedFinishAt(plannedFinishAt);
            tasks.add(task);
        }

        order.setEstimatedPreparationTimeMinutes(totalEstimatedMinutes);
        order.setScheduledPrepStartAt(scheduledPrepStartAt);
        order.setEstimatedReadyAt(estimatedReadyAt);

        PreparationSchedule schedule = scheduleRepository.findByOrderId(order.getId())
                .orElseGet(PreparationSchedule::new);
        if (schedule.getId() == null) {
            schedule.setId(IdGenerator.shortId("prep"));
            schedule.setCreatedAt(nowMs);
        }
        schedule.setOrderId(order.getId());
        schedule.setOrderNumber(order.getOrderNumber());
        schedule.setRestaurantId(order.getRestaurantId());
        schedule.setTableReference(order.getTableReference());
        schedule.setAdvanceOrder(order.isAdvanceOrder());
        schedule.setExpectedArrivalAt(order.getExpectedArrivalAt());
        schedule.setScheduledPrepStartAt(scheduledPrepStartAt);
        schedule.setEstimatedReadyAt(estimatedReadyAt);
        schedule.setTotalEstimatedMinutes(totalEstimatedMinutes);
        schedule.setBaseMakespanMinutes(baseMakespanMinutes);
        schedule.setWorkloadDelayMinutes(workloadDelayMinutes);
        schedule.setCookAdjustmentMinutes(cookAdjustmentMinutes);
        schedule.setKitchenCapacityUsed(capacity);
        schedule.setTasks(tasks);
        schedule.setStatus(resolveScheduleStatus(order.getStatus()));
        schedule.setUpdatedAt(nowMs);

        return scheduleRepository.save(schedule);
    }

    public PreparationSchedule updateScheduleStatus(Order order) {
        Optional<PreparationSchedule> opt = scheduleRepository.findByOrderId(order.getId());
        if (opt.isEmpty()) {
            return null;
        }
        PreparationSchedule schedule = opt.get();
        schedule.setTableReference(order.getTableReference());
        schedule.setEstimatedReadyAt(order.getEstimatedReadyAt());
        schedule.setTotalEstimatedMinutes(order.getEstimatedPreparationTimeMinutes());
        schedule.setCookAdjustmentMinutes(order.getDelayMinutes());
        schedule.setStatus(resolveScheduleStatus(order.getStatus()));
        schedule.setUpdatedAt(System.currentTimeMillis());
        return scheduleRepository.save(schedule);
    }

    private int computeOverlappingWorkloadDelay(
            String restaurantId,
            String selfOrderId,
            int capacity,
            long windowStart,
            long windowEnd,
            int selfMakespanMinutes,
            long nowMs) {
        if (restaurantId == null || restaurantId.isBlank()) {
            return 0;
        }
        List<Order> existingOrders = orderRepository.findByRestaurantId(restaurantId);
        int overlappingOrderCount = 0;
        double overlappingStationMinutes = 0.0;

        for (Order other : existingOrders) {
            if (other.getId() != null && other.getId().equals(selfOrderId)) {
                continue;
            }
            OrderStatus st = other.getStatus();
            if (st != OrderStatus.PLACED && st != OrderStatus.CONFIRMED
                    && st != OrderStatus.SCHEDULED && st != OrderStatus.PREPARING
                    && st != OrderStatus.DELAYED) {
                continue;
            }
            if (other.getPaymentStatus() == PaymentStatus.FAILED || other.getPaymentStatus() == PaymentStatus.REFUNDED) {
                continue;
            }

            long otherStart = other.getScheduledPrepStartAt() > 0
                    ? other.getScheduledPrepStartAt()
                    : other.getCreatedAt();
            long otherEnd = other.getEstimatedReadyAt() > 0
                    ? other.getEstimatedReadyAt()
                    : otherStart + (Math.max(10, other.getEstimatedPreparationTimeMinutes()) * 60_000L);

            // Check overlap against [windowStart - 10m, windowEnd]
            long bufferedStart = windowStart - 10 * 60_000L;
            if (otherEnd < bufferedStart || otherStart > windowEnd) {
                continue;
            }

            overlappingOrderCount++;
            double remainingMinutes;
            if (other.getEstimatedReadyAt() > nowMs) {
                remainingMinutes = Math.max(2.0, (other.getEstimatedReadyAt() - Math.max(nowMs, otherStart)) / 60_000.0);
            } else {
                remainingMinutes = Math.max(5.0, other.getEstimatedPreparationTimeMinutes());
            }
            if (st == OrderStatus.PREPARING) {
                remainingMinutes = Math.max(2.0, remainingMinutes * 0.65);
            }
            int totalItemsInOrder = other.getItemsSnapshot() == null ? 1 :
                    Math.max(1, other.getItemsSnapshot().stream().mapToInt(OrderItemSnapshot::getQuantity).sum());
            double stationMultiplier = Math.min(capacity, Math.max(1.0, Math.ceil(totalItemsInOrder / 2.0)));
            overlappingStationMinutes += remainingMinutes * Math.min(1.5, stationMultiplier / Math.max(1.0, capacity * 0.5));
        }

        if (overlappingOrderCount < capacity && overlappingStationMinutes <= (capacity - 1) * Math.max(10, selfMakespanMinutes)) {
            return 0;
        }
        double freeBufferMinutes = Math.max(0, (capacity - 1) * 10.0);
        double excess = Math.max(0.0, overlappingStationMinutes - freeBufferMinutes);
        return Math.min(90, (int) Math.ceil(excess / capacity));
    }

    private String resolveScheduleStatus(OrderStatus status) {
        if (status == null) return "SCHEDULED";
        return switch (status) {
            case PREPARING -> "ACTIVE";
            case DELAYED -> "DELAYED";
            case READY, READY_FOR_PICKUP, READY_FOR_DELIVERY, SERVED, PICKED_UP, OUT_FOR_DELIVERY, DELIVERED, COMPLETED -> "COMPLETED";
            case CANCELLED, REJECTED -> "CANCELLED";
            default -> "SCHEDULED";
        };
    }

    private record UnitJob(String menuItemId, String itemName, int prepMinutes) {}
    private record AssignedUnit(UnitJob job, int stationNumber, int startOffset, int finishOffset) {}
}
