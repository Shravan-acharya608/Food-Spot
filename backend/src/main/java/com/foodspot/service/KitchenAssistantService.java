package com.foodspot.service;

import com.foodspot.config.FirebaseConfig;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.KitchenAnnouncementRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PreparationScheduleRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@EnableScheduling
public class KitchenAssistantService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final long BATCH_PREP_LOOKAHEAD_MS = 20 * 60_000L;
    private static final long BATCH_READY_SPAN_MS = 25 * 60_000L;
    private static final long BOARD_SWEEP_COOLDOWN_MS = 15_000L;
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");

    private final KitchenAnnouncementRepository announcementRepository;
    private final PreparationScheduleRepository scheduleRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;
    private final FirebaseConfig firebaseConfig;
    private final Map<String, Long> lastBoardSweepAt = new ConcurrentHashMap<>();

    public KitchenAssistantService(
            KitchenAnnouncementRepository announcementRepository,
            PreparationScheduleRepository scheduleRepository,
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository,
            NotificationService notificationService,
            PermissionGuard permissionGuard,
            FirebaseConfig firebaseConfig) {
        this.announcementRepository = announcementRepository;
        this.scheduleRepository = scheduleRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
        this.firebaseConfig = firebaseConfig;
    }

    public KitchenAnnouncement announceNewOrder(Order order, Restaurant restaurant) {
        if (!isPaidKitchenEligible(order)) {
            return null;
        }
        ZoneId zone = zoneFor(restaurant);
        String itemsDesc = formatItemsPhrase(order.getItemsSnapshot());
        String dest = formatDestination(order);
        int prepMins = Math.max(0, order.getEstimatedPreparationTimeMinutes());
        String prepText = prepMins == 0
                ? "Ready immediately (0 mins prep)."
                : ("Prep time " + prepMins + " mins.");
        String arrivalText = order.isAdvanceOrder()
                ? formatTime(order.getExpectedArrivalAt(), order.getExpectedArrivalDisplay(), zone)
                : null;
        long readyEpoch = order.getEstimatedReadyAt() > 0
                ? order.getEstimatedReadyAt()
                : (order.isAdvanceOrder() && order.getExpectedArrivalAt() > 0
                        ? order.getExpectedArrivalAt()
                        : System.currentTimeMillis() + (prepMins * 60_000L));
        String readyByText = formatTime(readyEpoch, arrivalText, zone);
        String arrivalNote = (order.getCustomerArrivalMessage() != null && !order.getCustomerArrivalMessage().isBlank())
                ? " Guest note: " + order.getCustomerArrivalMessage().trim() + "."
                : "";

        KitchenAnnouncement created;
        if (order.isAdvanceOrder() && order.getScheduledPrepStartAt() > System.currentTimeMillis() + 120_000L) {
            String startText = formatTime(order.getScheduledPrepStartAt(), null, zone);
            String msg = "Advance order paid & confirmed! Prepare " + itemsDesc + " for " + dest
                    + " — required by " + readyByText + ". " + prepText
                    + " Expected arrival at " + arrivalText
                    + ". Preparation scheduled to start at " + startText + "."
                    + arrivalNote;
            created = saveUniqueAnnouncement(order, "ADVANCE_ORDER_SCHEDULED", msg,
                    "ADV_NEW:" + order.getId(), order.getScheduledPrepStartAt(), List.of());
        } else {
            String msg = "New order! Prepare " + itemsDesc + " for " + dest
                    + ". Should be ready at " + readyByText + ". " + prepText
                    + (arrivalText != null ? " Expected arrival at " + arrivalText + "." : "")
                    + arrivalNote;
            List<String> covered = new ArrayList<>();
            covered.add("PREP_DUE:" + order.getId() + ":" + order.getScheduledPrepStartAt());
            if (order.getItemsSnapshot() != null) {
                for (OrderItemSnapshot snap : order.getItemsSnapshot()) {
                    covered.add(orderDishKey(order, snap));
                }
            }
            created = saveUniqueAnnouncement(order, "NEW_ORDER", msg, "NEW:" + order.getId(), System.currentTimeMillis(), covered);
        }

        notifyKitchenTeam(order, restaurant,
                "Kitchen Order: " + order.getOrderNumber() + " (" + dest + ")",
                itemsDesc + " • Ready by " + readyByText + " • " + prepText
                        + (arrivalText != null ? " • Arrival: " + arrivalText : ""),
                "KITCHEN_NEW_ORDER");
        publishRealtimeSignal(order, created != null ? created.getMessage() : itemsDesc);
        return created;
    }

    public void notifyKitchenTeam(Order order, Restaurant restaurant, String title, String body, String type) {
        if (order == null || order.getRestaurantId() == null) return;
        Restaurant targetRest = restaurant != null ? restaurant
                : restaurantRepository.findById(order.getRestaurantId()).orElse(null);
        Set<String> recipientUids = new LinkedHashSet<>();
        if (targetRest != null && targetRest.getOwnerUid() != null) {
            recipientUids.add(targetRest.getOwnerUid());
        }
        try {
            for (StaffMember staff : restaurantRepository.findAllStaff(order.getRestaurantId())) {
                if (staff.isActive() && (staff.getPermissions().contains(StaffPermission.MANAGE_KITCHEN)
                        || staff.getPermissions().contains(StaffPermission.MANAGE_ORDERS))) {
                    recipientUids.add(staff.getUid());
                }
            }
        } catch (Exception ignored) {}
        for (String uid : recipientUids) {
            notificationService.notifyUser(uid, title, body, type, order.getId());
        }
    }

    private void publishRealtimeSignal(Order order, String message) {
        try {
            if (firebaseConfig == null || firebaseConfig.getDatabase() == null || order.getRestaurantId() == null) {
                return;
            }
            Map<String, Object> signal = new LinkedHashMap<>();
            signal.put("orderId", order.getId());
            signal.put("orderNumber", order.getOrderNumber());
            signal.put("tableReference", order.getTableReference());
            signal.put("prepMinutes", order.getEstimatedPreparationTimeMinutes());
            signal.put("expectedArrivalAt", order.getExpectedArrivalAt());
            signal.put("status", order.getStatus() != null ? order.getStatus().name() : "PLACED");
            signal.put("message", message);
            signal.put("updatedAt", System.currentTimeMillis());
            firebaseConfig.getDatabase()
                    .getReference("kitchenSignals/" + order.getRestaurantId() + "/latest")
                    .setValueAsync(signal);
        } catch (Exception ignored) {}
    }

    public KitchenAnnouncement announcePrepStartDue(Order order) {
        return announcePrepStartDue(order, DEFAULT_ZONE);
    }

    public KitchenAnnouncement announcePrepStartDue(Order order, ZoneId zone) {
        if (!isPaidKitchenEligible(order)) {
            return null;
        }
        String itemsDesc = formatItemsPhrase(order.getItemsSnapshot());
        String dest = formatDestination(order);
        String arrivalText = formatTime(order.getExpectedArrivalAt(), order.getExpectedArrivalDisplay(), zone);
        String readyByText = formatTime(
                order.getEstimatedReadyAt() > 0 ? order.getEstimatedReadyAt() : order.getExpectedArrivalAt(),
                arrivalText, zone);
        String msg = "Please start preparing " + itemsDesc + " for " + dest
                + (readyByText != null ? " — should be ready at " + readyByText : "")
                + (arrivalText != null ? ". The customer is expected at " + arrivalText + "." : ".");
        String dedupeKey = "PREP_DUE:" + order.getId() + ":" + order.getScheduledPrepStartAt();
        List<String> covered = new ArrayList<>();
        covered.add(dedupeKey);
        if (order.getItemsSnapshot() != null) {
            for (OrderItemSnapshot s : order.getItemsSnapshot()) {
                covered.add(orderDishKey(order, s));
            }
        }
        KitchenAnnouncement created = saveUniqueAnnouncement(order, "PREP_START_DUE", msg, dedupeKey, order.getScheduledPrepStartAt(), covered);
        if (created != null && order.getRestaurantId() != null) {
            restaurantRepository.findById(order.getRestaurantId()).ifPresent(r ->
                    notificationService.notifyUser(r.getOwnerUid(), "Start Prep: " + order.getOrderNumber(),
                            msg, "KITCHEN_PREP_DUE", order.getId()));
        }
        return created;
    }

    public KitchenAnnouncement announceCustomerArrival(Order order) {
        if (!isPaidKitchenEligible(order)) {
            return null;
        }
        String itemsDesc = formatItemsPhrase(order.getItemsSnapshot());
        String dest = formatDestination(order);
        String msg = "Customer arrived! " + dest + " is seated for pre-paid order " + order.getOrderNumber()
                + ". Please prepare or serve " + itemsDesc + ".";
        String dedupeKey = "ARRIVED:" + order.getId() + ":" + (order.getTableReference() != null ? order.getTableReference() : "TABLE");
        return saveUniqueAnnouncement(order, "CUSTOMER_ARRIVED", msg, dedupeKey, System.currentTimeMillis(), List.of());
    }

    public KitchenAnnouncement announceDelay(Order order, int delayMinutes, String note) {
        String dest = formatDestination(order);
        String reasonPart = (note != null && !note.isBlank()) ? ": " + note.trim() : "";
        String msg = "Delay update! Order " + order.getOrderNumber() + " for " + dest
                + (delayMinutes > 0 ? " is delayed by " + delayMinutes + " minutes" : " has an updated preparation time")
                + reasonPart + ".";
        String dedupeKey = "DELAY:" + order.getId() + ":" + delayMinutes + ":" + (System.currentTimeMillis() / 10_000L);
        return saveUniqueAnnouncement(order, "ORDER_DELAYED", msg, dedupeKey, System.currentTimeMillis(), List.of());
    }

    public KitchenAnnouncement announceCancellation(Order order, String reason) {
        String dest = formatDestination(order);
        String msg = "Order cancelled! Order " + order.getOrderNumber() + " for " + dest + " has been cancelled"
                + (reason != null && !reason.isBlank() ? " (" + reason.trim() + ")" : "") + ".";
        return saveUniqueAnnouncement(order, "ORDER_CANCELLED", msg, "CANCEL:" + order.getId(), System.currentTimeMillis(), List.of());
    }

    public KitchenAnnouncement announceVerifiedPayment(Order order, PaymentRecord payment) {
        if (payment == null || payment.getStatus() != PaymentStatus.SUCCESS) {
            return null;
        }
        String dest = formatDestination(order);
        String msg = "Payment confirmed! Rupees " + Math.round(payment.getAmount()) + " received for order "
                + order.getOrderNumber() + " for " + dest + ".";
        return saveUniqueAnnouncement(order, "PAYMENT_CONFIRMED", msg, "PAID:" + order.getId(), System.currentTimeMillis(), List.of());
    }

    public List<KitchenAnnouncement> evaluateDueAdvanceOrders(String restaurantId) {
        long now = System.currentTimeMillis();
        Restaurant restaurant = restaurantRepository.findById(restaurantId).orElse(null);
        ZoneId zone = zoneFor(restaurant);
        List<Order> allOrders = orderRepository.findByRestaurantId(restaurantId);
        List<KitchenAnnouncement> existingAnnouncements = announcementRepository.findByRestaurantId(restaurantId);
        Set<String> announcedKeys = new HashSet<>();
        for (KitchenAnnouncement ka : existingAnnouncements) {
            if (ka.getDedupeKey() != null && !ka.getDedupeKey().isBlank()) {
                announcedKeys.add(ka.getDedupeKey());
            }
            if (ka.getCoveredOrderKeys() != null) {
                announcedKeys.addAll(ka.getCoveredOrderKeys());
            }
        }

        List<Order> candidateOrders = new ArrayList<>();
        for (Order o : allOrders) {
            if (!isPaidKitchenEligible(o) || !o.isAdvanceOrder() || o.getScheduledPrepStartAt() <= 0) {
                continue;
            }
            if (o.getStatus() != OrderStatus.PLACED && o.getStatus() != OrderStatus.CONFIRMED && o.getStatus() != OrderStatus.SCHEDULED) {
                continue;
            }
            String orderKey = "PREP_DUE:" + o.getId() + ":" + o.getScheduledPrepStartAt();
            if (announcedKeys.contains("NEW:" + o.getId())
                    || announcedKeys.contains(orderKey)
                    || announcementRepository.findByDedupeKey(orderKey).isPresent()) {
                continue;
            }
            if (o.getScheduledPrepStartAt() <= now + BATCH_PREP_LOOKAHEAD_MS) {
                candidateOrders.add(o);
            }
        }

        // Build unannounced dish demand items grouped by dishKey
        record DishDemand(Order order, OrderItemSnapshot item, String dishKey, String dishName, long readyAt, String orderDishKey) {}
        Map<String, List<DishDemand>> byDish = new LinkedHashMap<>();
        for (Order o : candidateOrders) {
            long readyAt = o.getEstimatedReadyAt() > 0 ? o.getEstimatedReadyAt()
                    : (o.getExpectedArrivalAt() > 0 ? o.getExpectedArrivalAt() : now);
            List<OrderItemSnapshot> items = o.getItemsSnapshot() != null ? o.getItemsSnapshot() : List.of();
            for (OrderItemSnapshot snap : items) {
                String dk = normalizedDishKey(snap);
                String odk = orderDishKey(o, snap);
                if (announcedKeys.contains(odk)) {
                    continue;
                }
                byDish.computeIfAbsent(dk, k -> new ArrayList<>())
                        .add(new DishDemand(o, snap, dk, snap.getItemName(), readyAt, odk));
            }
        }

        List<KitchenAnnouncement> triggered = new ArrayList<>();
        Set<String> handledOrderDishes = new HashSet<>();

        // 1. Emit consolidated batches where >= 2 orders share a dish within nearby ready times (when at least 1 order is currently due)
        for (Map.Entry<String, List<DishDemand>> entry : byDish.entrySet()) {
            List<DishDemand> demands = new ArrayList<>(entry.getValue());
            demands.sort(Comparator.comparingLong(DishDemand::readyAt)
                    .thenComparing(d -> d.order().getOrderNumber() != null ? d.order().getOrderNumber() : ""));
            if (demands.size() < 2) {
                continue;
            }

            // Greedy cluster within BATCH_READY_SPAN_MS where cluster starts with a currently due order
            for (int i = 0; i < demands.size(); ) {
                DishDemand anchor = demands.get(i);
                if (anchor.order().getScheduledPrepStartAt() > now) {
                    i++;
                    continue;
                }
                List<DishDemand> cluster = new ArrayList<>();
                cluster.add(anchor);
                int j = i + 1;
                while (j < demands.size() && (demands.get(j).readyAt() - anchor.readyAt()) <= BATCH_READY_SPAN_MS) {
                    cluster.add(demands.get(j));
                    j++;
                }

                long distinctOrders = cluster.stream().map(d -> d.order().getId()).distinct().count();
                if (distinctOrders >= 2) {
                    int totalPortions = cluster.stream().mapToInt(d -> Math.max(1, d.item().getQuantity())).sum();
                    Map<String, Integer> qtyByTime = new LinkedHashMap<>();
                    List<String> coveredKeys = new ArrayList<>();
                    for (DishDemand d : cluster) {
                        String t = formatTime(d.readyAt(), d.order().getExpectedArrivalDisplay(), zone);
                        String timeLabel = t != null ? t : "ASAP";
                        qtyByTime.merge(timeLabel, Math.max(1, d.item().getQuantity()), Integer::sum);
                        coveredKeys.add(d.orderDishKey());
                        handledOrderDishes.add(d.orderDishKey());
                    }

                    StringBuilder breakdown = new StringBuilder();
                    int idx = 0;
                    for (Map.Entry<String, Integer> te : qtyByTime.entrySet()) {
                        if (idx > 0) {
                            breakdown.append(idx == qtyByTime.size() - 1 ? " and " : ", ");
                        }
                        String countStr = idx == 0 ? capitalizeCountWord(te.getValue()) : countWord(te.getValue());
                        String portionWord = te.getValue() == 1 ? "portion is" : "portions are";
                        breakdown.append(countStr).append(" ").append(portionWord).append(" required by ").append(te.getKey());
                        idx++;
                    }
                    String dishName = anchor.dishName() != null ? anchor.dishName().trim() : "items";
                    String msg = "Prepare " + totalPortions + " " + (totalPortions == 1 ? "portion" : "portions")
                            + " of " + dishName + ". " + breakdown + ".";

                    List<String> sortedKeys = new ArrayList<>(coveredKeys);
                    Collections.sort(sortedKeys);
                    String batchDedupeKey = "PREP_BATCH:" + entry.getKey() + ":" + String.join("|", sortedKeys);

                    if (!announcedKeys.contains(batchDedupeKey) && announcementRepository.findByDedupeKey(batchDedupeKey).isEmpty()) {
                        KitchenAnnouncement ka = saveUniqueAnnouncement(
                                anchor.order(), "PREP_START_DUE", msg, batchDedupeKey, anchor.order().getScheduledPrepStartAt(), coveredKeys);
                        if (ka != null) {
                            triggered.add(ka);
                            announcedKeys.add(batchDedupeKey);
                            announcedKeys.addAll(coveredKeys);
                            if (restaurant != null) {
                                notificationService.notifyUser(restaurant.getOwnerUid(),
                                        "Consolidated Prep: " + dishName, msg, "KITCHEN_PREP_DUE", anchor.order().getId());
                            }
                        }
                    }
                }
                i = distinctOrders >= 2 ? j : i + 1;
            }
        }

        // 2. For any remaining due order items not part of a multi-order dish batch, emit clear per-order prep start prompt
        for (Order o : candidateOrders) {
            if (o.getScheduledPrepStartAt() > now) {
                continue;
            }
            List<OrderItemSnapshot> items = o.getItemsSnapshot() != null ? o.getItemsSnapshot() : List.of();
            String orderPrepKey = "PREP_DUE:" + o.getId() + ":" + o.getScheduledPrepStartAt();
            boolean anyUnhandled = items.isEmpty()
                    ? !announcedKeys.contains(orderPrepKey)
                    : items.stream().anyMatch(s -> {
                        String odk = orderDishKey(o, s);
                        return !handledOrderDishes.contains(odk) && !announcedKeys.contains(odk);
                    });
            if (!anyUnhandled) {
                continue;
            }
            String dedupeKey = "PREP_DUE:" + o.getId() + ":" + o.getScheduledPrepStartAt();
            if (!announcedKeys.contains(dedupeKey) && announcementRepository.findByDedupeKey(dedupeKey).isEmpty()) {
                KitchenAnnouncement ka = announcePrepStartDue(o, zone);
                if (ka != null) {
                    triggered.add(ka);
                    announcedKeys.add(dedupeKey);
                }
            }
        }
        return triggered;
    }

    @Scheduled(fixedDelay = 30000)
    public void scheduledAdvancePrepSweep() {
        if (!firebaseConfig.isConfigured()) {
            return;
        }
        try {
            List<Restaurant> restaurants = restaurantRepository.findAll();
            for (Restaurant r : restaurants) {
                if (r.isActive() && r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED) {
                    evaluateDueAdvanceOrders(r.getId());
                }
            }
        } catch (Exception ignored) {
        }
    }

    public Map<String, Object> getKitchenBoard(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_KITCHEN);
        long now = System.currentTimeMillis();
        Long last = lastBoardSweepAt.get(restaurantId);
        if (last == null || (now - last) >= BOARD_SWEEP_COOLDOWN_MS) {
            lastBoardSweepAt.put(restaurantId, now);
            evaluateDueAdvanceOrders(restaurantId);
        }
        ZoneId zone = zoneFor(r);

        List<Order> paidActiveOrders = orderRepository.findByRestaurantId(restaurantId).stream()
                .filter(this::isPaidKitchenEligible)
                .toList();
        Set<String> eligibleIds = new HashSet<>();
        for (Order o : paidActiveOrders) {
            eligibleIds.add(o.getId());
        }

        List<PreparationSchedule> schedules = scheduleRepository.findByRestaurantId(restaurantId).stream()
                .filter(s -> eligibleIds.contains(s.getOrderId()))
                .toList();
        List<KitchenAnnouncement> announcements = announcementRepository.findByRestaurantId(restaurantId);
        List<Map<String, Object>> dishBatches = buildConsolidatedDishSummary(paidActiveOrders, zone);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("restaurant", r);
        result.put("timezone", zone.getId());
        result.put("kitchenConcurrentCapacity", r.getKitchenConcurrentCapacity());
        result.put("kitchenBusyExtraMinutes", r.getKitchenBusyExtraMinutes());
        result.put("orders", paidActiveOrders);
        result.put("schedules", schedules);
        result.put("consolidatedDishes", dishBatches);
        result.put("announcements", announcements.stream().limit(50).toList());
        return result;
    }

    private List<Map<String, Object>> buildConsolidatedDishSummary(List<Order> orders, ZoneId zone) {
        Map<String, List<Map<String, Object>>> byDishName = new LinkedHashMap<>();
        for (Order o : orders) {
            OrderStatus st = o.getStatus();
            if (st == null || st.isTerminal() || st == OrderStatus.SERVED || st == OrderStatus.PICKED_UP || st == OrderStatus.DELIVERED) {
                continue;
            }
            long readyMs = o.getEstimatedReadyAt() > 0 ? o.getEstimatedReadyAt() : o.getExpectedArrivalAt();
            String readyStr = formatTime(readyMs, o.getExpectedArrivalDisplay(), zone);
            for (OrderItemSnapshot item : o.getItemsSnapshot()) {
                String name = item.getItemName() != null ? item.getItemName().trim() : "Dish";
                byDishName.computeIfAbsent(name, k -> new ArrayList<>()).add(Map.of(
                        "orderNumber", o.getOrderNumber() != null ? o.getOrderNumber() : "",
                        "tableReference", o.getTableReference() != null ? o.getTableReference() : "",
                        "quantity", item.getQuantity(),
                        "readyBy", readyStr != null ? readyStr : "ASAP",
                        "prepStartAt", o.getScheduledPrepStartAt()
                ));
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : byDishName.entrySet()) {
            int totalQty = e.getValue().stream().mapToInt(m -> ((Number) m.get("quantity")).intValue()).sum();
            out.add(Map.of(
                    "dishName", e.getKey(),
                    "totalQuantity", totalQty,
                    "slots", e.getValue()
            ));
        }
        return out;
    }

    public KitchenAnnouncement acknowledgeAnnouncement(AuthenticatedUser user, String announcementId) {
        KitchenAnnouncement ka = announcementRepository.findById(announcementId)
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
        boolean allowed = permissionGuard.hasRestaurantAccess(user, ka.getRestaurantId(), StaffPermission.MANAGE_KITCHEN)
                || permissionGuard.hasRestaurantAccess(user, ka.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!allowed && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to acknowledge kitchen announcements");
        }
        ka.setAcknowledged(true);
        ka.setAcknowledgedBy(user.getUid());
        ka.setAcknowledgedAt(System.currentTimeMillis());
        return announcementRepository.save(ka);
    }

    public int acknowledgeAllForRestaurant(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_KITCHEN);
        List<KitchenAnnouncement> list = announcementRepository.findByRestaurantId(restaurantId);
        long now = System.currentTimeMillis();
        int count = 0;
        for (KitchenAnnouncement ka : list) {
            if (!ka.isAcknowledged()) {
                ka.setAcknowledged(true);
                ka.setAcknowledgedBy(user.getUid());
                ka.setAcknowledgedAt(now);
                announcementRepository.save(ka);
                count++;
            }
        }
        return count;
    }

    private KitchenAnnouncement saveUniqueAnnouncement(Order order, String type, String message, String dedupeKey, long scheduledForAt, List<String> coveredKeys) {
        if (dedupeKey != null && announcementRepository.findByDedupeKey(dedupeKey).isPresent()) {
            return null;
        }
        long now = System.currentTimeMillis();
        KitchenAnnouncement ka = new KitchenAnnouncement();
        ka.setId(IdGenerator.shortId("kvo"));
        ka.setRestaurantId(order.getRestaurantId());
        ka.setOrderId(order.getId());
        ka.setOrderNumber(order.getOrderNumber());
        ka.setTableReference(order.getTableReference());
        ka.setType(type);
        ka.setMessage(message);
        ka.setDedupeKey(dedupeKey);
        if (coveredKeys != null && !coveredKeys.isEmpty()) {
            ka.setCoveredOrderKeys(new ArrayList<>(coveredKeys));
        }
        ka.setAcknowledged(false);
        ka.setScheduledForAt(scheduledForAt);
        ka.setCreatedAt(now);
        return announcementRepository.save(ka);
    }

    public static String formatItemsPhrase(List<OrderItemSnapshot> items) {
        if (items == null || items.isEmpty()) {
            return "ordered items";
        }
        List<String> parts = new ArrayList<>();
        for (OrderItemSnapshot snap : items) {
            parts.add(snap.getQuantity() + " " + snap.getItemName());
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        if (parts.size() == 2) {
            return parts.get(0) + " and " + parts.get(1);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + ", and " + parts.get(parts.size() - 1);
    }

    private String formatDestination(Order order) {
        if (order.getTableReference() != null && !order.getTableReference().isBlank()) {
            String t = order.getTableReference().trim();
            return t.toLowerCase(Locale.ROOT).startsWith("table") ? t : "Table Number " + t;
        }
        if (order.isAdvanceOrder()) {
            return "Advance Order " + order.getOrderNumber();
        }
        if (order.getOrderType() == OrderType.TAKEAWAY) {
            return "Takeaway Order " + order.getOrderNumber();
        }
        if (order.getOrderType() == OrderType.DELIVERY) {
            return "Delivery Order " + order.getOrderNumber();
        }
        return "Order " + order.getOrderNumber();
    }

    private boolean isPaidKitchenEligible(Order order) {
        if (order == null || order.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            return false;
        }
        return order.getPaymentStatus() == PaymentStatus.SUCCESS
                || order.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED;
    }

    private String normalizedDishKey(OrderItemSnapshot snap) {
        if (snap == null) return "dish";
        if (snap.getMenuItemId() != null && !snap.getMenuItemId().isBlank()) {
            return snap.getMenuItemId().trim().toLowerCase(Locale.ROOT);
        }
        return snap.getItemName() != null ? snap.getItemName().trim().toLowerCase(Locale.ROOT) : "dish";
    }

    private String orderDishKey(Order o, OrderItemSnapshot s) {
        return (o.getId() != null ? o.getId() : "") + ":" + o.getScheduledPrepStartAt() + ":" + normalizedDishKey(s);
    }

    private ZoneId zoneFor(Restaurant restaurant) {
        String tz = (restaurant != null && restaurant.getTimezone() != null && !restaurant.getTimezone().isBlank())
                ? restaurant.getTimezone().trim()
                : "Asia/Kolkata";
        try {
            return ZoneId.of(tz);
        } catch (Exception ex) {
            return DEFAULT_ZONE;
        }
    }

    private String formatTime(long epochMs, String fallbackDisplay, ZoneId zone) {
        if (epochMs > 0) {
            return Instant.ofEpochMilli(epochMs).atZone(zone != null ? zone : DEFAULT_ZONE).toLocalTime().format(TIME_FMT);
        }
        return fallbackDisplay;
    }

    private static final String[] SMALL_NUMBERS = {
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty"
    };

    private String countWord(int n) {
        return (n >= 0 && n < SMALL_NUMBERS.length) ? SMALL_NUMBERS[n] : String.valueOf(n);
    }

    private String capitalizeCountWord(int n) {
        String w = countWord(n);
        if (w.isEmpty()) return w;
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }
}
