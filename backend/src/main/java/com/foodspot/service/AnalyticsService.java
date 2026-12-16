package com.foodspot.service;

import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.MoneyUtils;
import com.lowagie.text.Document;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class AnalyticsService {

    private final OrderRepository orderRepository;
    private final ReservationRepository reservationRepository;
    private final InventoryRepository inventoryRepository;
    private final CouponRepository couponRepository;
    private final QrRepository qrRepository;
    private final PermissionGuard permissionGuard;

    public AnalyticsService(
            OrderRepository orderRepository,
            ReservationRepository reservationRepository,
            InventoryRepository inventoryRepository,
            CouponRepository couponRepository,
            QrRepository qrRepository,
            PermissionGuard permissionGuard) {
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.inventoryRepository = inventoryRepository;
        this.couponRepository = couponRepository;
        this.qrRepository = qrRepository;
        this.permissionGuard = permissionGuard;
    }

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");

    public Map<String, Object> getRestaurantAnalytics(AuthenticatedUser user, String restaurantId, String fromDateStr, String toDateStr) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.VIEW_REPORTS);

        long fromMs = parseDateStart(fromDateStr, 0L);
        long toMs = parseDateEnd(toDateStr, Long.MAX_VALUE);

        List<Order> allOrders = orderRepository.findByRestaurantId(restaurantId).stream()
                .filter(o -> o.getCreatedAt() >= fromMs && o.getCreatedAt() <= toMs)
                .filter(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT)
                .toList();

        LocalDate today = LocalDate.now(DEFAULT_ZONE);
        long todayStart = today.atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli();
        long weekStart = today.minusDays(7).atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli();
        long monthStart = today.minusDays(30).atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli();

        long todayOrders = allOrders.stream().filter(o -> o.getCreatedAt() >= todayStart).count();
        long pendingOrders = allOrders.stream().filter(o ->
                o.getStatus() == OrderStatus.PLACED || o.getStatus() == OrderStatus.CONFIRMED || o.getStatus() == OrderStatus.PREPARING).count();
        long completedOrders = allOrders.stream().filter(o ->
                o.getStatus() == OrderStatus.COMPLETED || o.getStatus() == OrderStatus.DELIVERED).count();
        long cancelledOrders = allOrders.stream().filter(o ->
                o.getStatus() == OrderStatus.CANCELLED || o.getStatus() == OrderStatus.REJECTED).count();

        double todayRevenue = sumRevenue(allOrders, todayStart);
        double weeklyRevenue = sumRevenue(allOrders, weekStart);
        double monthlyRevenue = sumRevenue(allOrders, monthStart);
        double totalRevenue = sumRevenue(allOrders, 0L);
        double avgOrderValue = completedOrders > 0 ? MoneyUtils.round(totalRevenue / completedOrders) : 0.0;
        double cancellationRate = allOrders.isEmpty() ? 0.0 : MoneyUtils.round((cancelledOrders * 100.0) / allOrders.size());

        Map<String, Integer> itemCounts = new LinkedHashMap<>();
        Map<String, Long> paymentMethods = new LinkedHashMap<>();
        Map<String, Long> orderSources = new LinkedHashMap<>();
        Map<String, Double> dailyRevenueSeries = new TreeMap<>();

        for (Order o : allOrders) {
            String pm = o.getPaymentMethod() != null ? o.getPaymentMethod().name() : "UNKNOWN";
            paymentMethods.merge(pm, 1L, Long::sum);
            String src = o.getSource() != null ? o.getSource().name() : "DIRECT";
            orderSources.merge(src, 1L, Long::sum);

            if (isVerifiedPaidOrder(o) && o.getStatus() != OrderStatus.CANCELLED && o.getStatus() != OrderStatus.REJECTED) {
                LocalDate day = Instant.ofEpochMilli(o.getCreatedAt()).atZone(DEFAULT_ZONE).toLocalDate();
                dailyRevenueSeries.merge(day.toString(), o.getTotal(), Double::sum);
                for (OrderItemSnapshot snap : o.getItemsSnapshot()) {
                    itemCounts.merge(snap.getItemName(), snap.getQuantity(), Integer::sum);
                }
            }
        }

        List<Map<String, Object>> popularItems = itemCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(8)
                .map(e -> Map.<String, Object>of("name", e.getKey(), "quantity", e.getValue()))
                .toList();

        List<Map<String, Object>> leastSellingItems = itemCounts.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .limit(5)
                .map(e -> Map.<String, Object>of("name", e.getKey(), "quantity", e.getValue()))
                .toList();

        List<Reservation> reservations = reservationRepository.findByRestaurantId(restaurantId);
        List<Ingredient> lowStock = inventoryRepository.findIngredientsByRestaurant(restaurantId).stream()
                .filter(i -> i.getCurrentStock() <= i.getMinimumStock())
                .toList();
        List<InventoryTransaction> invTx = inventoryRepository.findTransactionsByRestaurant(restaurantId);
        double wastageUnits = invTx.stream()
                .filter(t -> t.getTransactionType() == InventoryTransactionType.WASTAGE)
                .mapToDouble(t -> Math.abs(t.getQuantityDelta()))
                .sum();

        List<Coupon> coupons = couponRepository.findByRestaurantId(restaurantId);
        int couponRedemptionsCount = coupons.stream().mapToInt(Coupon::getUsedCount).sum();

        List<QrAnalyticsEvent> qrEvents = qrRepository.findAnalyticsByRestaurantId(restaurantId);
        long qrScans = qrEvents.stream()
                .filter(e -> "RESTAURANT_QR_SCAN".equals(e.getEventType()) || "TABLE_QR_SCAN".equals(e.getEventType()))
                .count();
        long publicVisits = qrEvents.stream().filter(e -> "PAGE_VISIT".equals(e.getEventType())).count();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("todayOrders", todayOrders);
        result.put("weeklyOrders", allOrders.stream().filter(o -> o.getCreatedAt() >= weekStart).count());
        result.put("monthlyOrders", allOrders.stream().filter(o -> o.getCreatedAt() >= monthStart).count());
        result.put("totalOrders", allOrders.size());
        result.put("pendingOrders", pendingOrders);
        result.put("completedOrders", completedOrders);
        result.put("cancelledOrders", cancelledOrders);
        result.put("cancellationRatePercent", cancellationRate);
        result.put("todayRevenue", MoneyUtils.round(todayRevenue));
        result.put("weeklyRevenue", MoneyUtils.round(weeklyRevenue));
        result.put("monthlyRevenue", MoneyUtils.round(monthlyRevenue));
        result.put("totalRevenue", MoneyUtils.round(totalRevenue));
        result.put("averageOrderValue", avgOrderValue);
        result.put("popularItems", popularItems);
        result.put("leastSellingItems", leastSellingItems);
        result.put("paymentMethods", paymentMethods);
        result.put("orderSources", orderSources);
        result.put("dailyRevenueSeries", dailyRevenueSeries);
        result.put("reservationsCount", reservations.size());
        result.put("lowStockCount", lowStock.size());
        result.put("lowStockIngredients", lowStock);
        result.put("inventoryTransactionsCount", invTx.size());
        result.put("wastageUnits", MoneyUtils.round(wastageUnits));
        result.put("couponRedemptionsCount", couponRedemptionsCount);
        result.put("qrScans", qrScans);
        result.put("publicPageVisits", publicVisits);
        return result;
    }

    public String exportCsv(AuthenticatedUser user, String restaurantId, String fromDate, String toDate) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.VIEW_REPORTS);
        long fromMs = parseDateStart(fromDate, 0L);
        long toMs = parseDateEnd(toDate, Long.MAX_VALUE);

        StringBuilder sb = new StringBuilder("OrderNumber,OrderType,Status,PaymentMethod,PaymentStatus,Source,Subtotal,Discount,Tax,Total,CreatedAt\n");
        for (Order o : orderRepository.findByRestaurantId(restaurantId)) {
            if (o.getCreatedAt() < fromMs || o.getCreatedAt() > toMs) continue;
            sb.append(csv(o.getOrderNumber())).append(',')
                    .append(o.getOrderType()).append(',')
                    .append(o.getStatus()).append(',')
                    .append(o.getPaymentMethod()).append(',')
                    .append(o.getPaymentStatus()).append(',')
                    .append(o.getSource()).append(',')
                    .append(o.getSubtotal()).append(',')
                    .append(o.getDiscount()).append(',')
                    .append(o.getTax()).append(',')
                    .append(o.getTotal()).append(',')
                    .append(Instant.ofEpochMilli(o.getCreatedAt())).append('\n');
        }
        return sb.toString();
    }

    public byte[] exportPdf(AuthenticatedUser user, String restaurantId, String fromDate, String toDate) {
        Map<String, Object> metrics = getRestaurantAnalytics(user, restaurantId, fromDate, toDate);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph("FoodSpot — Restaurant Analytics Report", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16)));
            doc.add(new Paragraph("Restaurant ID: " + restaurantId));
            doc.add(new Paragraph(" "));
            for (Map.Entry<String, Object> e : metrics.entrySet()) {
                if (e.getValue() instanceof List<?> || e.getValue() instanceof Map<?, ?>) continue;
                doc.add(new Paragraph(e.getKey() + ": " + e.getValue()));
            }
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate analytics PDF", ex);
        }
    }

    private boolean isVerifiedPaidOrder(Order o) {
        if (o == null || o.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            return false;
        }
        return o.getPaymentStatus() == PaymentStatus.SUCCESS || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED;
    }

    private double sumRevenue(List<Order> orders, long sinceMs) {
        return orders.stream()
                .filter(o -> o.getCreatedAt() >= sinceMs)
                .filter(this::isVerifiedPaidOrder)
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED && o.getStatus() != OrderStatus.REJECTED)
                .mapToDouble(Order::getTotal)
                .sum();
    }

    private long parseDateStart(String dateStr, long fallback) {
        if (dateStr == null || dateStr.isBlank()) return fallback;
        return LocalDate.parse(dateStr).atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli();
    }

    private long parseDateEnd(String dateStr, long fallback) {
        if (dateStr == null || dateStr.isBlank()) return fallback;
        return LocalDate.parse(dateStr).plusDays(1).atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli() - 1;
    }

    private String csv(String s) {
        return s == null ? "" : "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
