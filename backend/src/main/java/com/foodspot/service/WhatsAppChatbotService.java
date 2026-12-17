package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.ReservationCreateRequest;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import com.foodspot.utility.PaymentModePolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WhatsAppChatbotService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppChatbotService.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a");
    private static final Pattern RESTAURANT_TOKEN_PATTERN =
            Pattern.compile("(?:RESTAURANT\\s*[:=]\\s*|\\b)(rest_[a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);

    private final RestaurantRepository restaurantRepository;
    private final MenuRepository menuRepository;
    private final OrderRepository orderRepository;
    private final ReservationRepository reservationRepository;
    private final TableRepository tableRepository;
    private final UserRepository userRepository;
    private final WhatsAppSessionRepository sessionRepository;
    private final RestaurantService restaurantService;
    private final TableReservationService tableReservationService;
    private final PreparationSchedulerService preparationSchedulerService;
    private final KitchenAssistantService kitchenAssistantService;
    private final NotificationService notificationService;
    private final AppProperties properties;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private PaymentRepository paymentRepository;
    private RazorpayGatewayClient razorpayGatewayClient;
    private PlatformConfigRepository platformConfigRepository;

    public WhatsAppChatbotService(
            RestaurantRepository restaurantRepository,
            MenuRepository menuRepository,
            OrderRepository orderRepository,
            ReservationRepository reservationRepository,
            TableRepository tableRepository,
            UserRepository userRepository,
            WhatsAppSessionRepository sessionRepository,
            RestaurantService restaurantService,
            TableReservationService tableReservationService,
            PreparationSchedulerService preparationSchedulerService,
            KitchenAssistantService kitchenAssistantService,
            NotificationService notificationService,
            AppProperties properties) {
        this.restaurantRepository = restaurantRepository;
        this.menuRepository = menuRepository;
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.tableRepository = tableRepository;
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.restaurantService = restaurantService;
        this.tableReservationService = tableReservationService;
        this.preparationSchedulerService = preparationSchedulerService;
        this.kitchenAssistantService = kitchenAssistantService;
        this.notificationService = notificationService;
        this.properties = properties;
    }

    @Autowired(required = false)
    public void setPaymentRepository(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Autowired(required = false)
    public void setRazorpayGatewayClient(RazorpayGatewayClient razorpayGatewayClient) {
        this.razorpayGatewayClient = razorpayGatewayClient;
    }

    @Autowired(required = false)
    public void setPlatformConfigRepository(PlatformConfigRepository platformConfigRepository) {
        this.platformConfigRepository = platformConfigRepository;
    }

    private RazorpayGatewayClient getRazorpayClient() {
        if (razorpayGatewayClient == null) {
            razorpayGatewayClient = new RazorpayGatewayClient(properties, new com.fasterxml.jackson.databind.ObjectMapper());
        }
        return razorpayGatewayClient;
    }

    /**
     * Generates a restaurant-specific WhatsApp deep link pointing to the single common
     * FoodSpot WhatsApp Business number while embedding the unique restaurant ID.
     */
    public String buildRestaurantWhatsAppLink(Restaurant restaurant) {
        if (!properties.isWhatsappBusinessNumberConfigured() || restaurant == null || restaurant.getId() == null) {
            return "";
        }
        String digits = properties.getWhatsappBusinessNumber().replaceAll("[^0-9]", "");
        if (digits.length() < 8) {
            return "";
        }
        String label = restaurant.getName() != null && !restaurant.getName().isBlank() ? restaurant.getName() : "restaurant";
        String text = "Hi FoodSpot! Open menu, book order & get link for " + label + " (RESTAURANT:" + restaurant.getId() + ")";
        return "https://wa.me/" + digits + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    public boolean verifyWebhookSignature(String rawBody, String signatureHeader) {
        String appSecret = properties.getWhatsappAppSecret();
        if (appSecret == null || appSecret.isBlank()) {
            return properties.isAllowUnsignedWebhooks();
        }
        if (signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        String expected = "sha256=" + CryptoUtils.hmacSha256Hex(appSecret, rawBody);
        return CryptoUtils.constantTimeEquals(expected.toLowerCase(Locale.ROOT), signatureHeader.trim().toLowerCase(Locale.ROOT));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, String>> handleWebhookPayload(Map<String, Object> payload) {
        List<Map<String, String>> replies = new ArrayList<>();
        if (payload == null) {
            return replies;
        }
        Object entriesObj = payload.get("entry");
        if (!(entriesObj instanceof List<?> entries)) {
            return replies;
        }
        for (Object entryObj : entries) {
            if (!(entryObj instanceof Map<?, ?> entry)) continue;
            Object changesObj = entry.get("changes");
            if (!(changesObj instanceof List<?> changes)) continue;
            for (Object changeObj : changes) {
                if (!(changeObj instanceof Map<?, ?> change)) continue;
                Object valueObj = change.get("value");
                if (!(valueObj instanceof Map<?, ?> value)) continue;
                Object messagesObj = value.get("messages");
                if (!(messagesObj instanceof List<?> messages)) continue;
                Map<String, String> contactNames = extractContactNames(value);
                for (Object msgObj : messages) {
                    if (!(msgObj instanceof Map<?, ?> msg)) continue;
                    String from = String.valueOf(msg.get("from"));
                    String text = extractMessageText((Map<String, Object>) msg);
                    if (from != null && !from.isBlank() && text != null && !text.isBlank()) {
                        String replyText = processIncomingMessage(from, contactNames.get(from), text);
                        sendWhatsAppReplyIfConfigured(from, replyText);
                        replies.add(Map.of("to", from, "reply", replyText));
                    }
                }
            }
        }
        return replies;
    }

    public String processIncomingMessage(String fromPhone, String rawMessage) {
        return processIncomingMessage(fromPhone, null, rawMessage);
    }

    public String processIncomingMessage(String fromPhone, String contactName, String rawMessage) {
        String msg = rawMessage == null ? "" : rawMessage.trim();
        String lower = msg.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();

        WhatsAppSession session = sessionRepository.findByPhone(fromPhone).orElseGet(() -> {
            WhatsAppSession s = new WhatsAppSession();
            s.setPhoneNumber(fromPhone);
            return s;
        });

        Optional<UserProfile> linkedUser = userRepository.findByPhone(fromPhone);
        linkedUser.ifPresent(u -> session.setCustomerUid(u.getUid()));

        List<Restaurant> approved = restaurantRepository.findAll().stream()
                .filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED && r.isActive())
                .toList();

        if (approved.isEmpty()) {
            return "Welcome to FoodSpot! No approved restaurants are currently online. Visit " + baseUrl() + "/restaurants.html to explore soon.";
        }

        // 1. Identify restaurant explicitly via RESTAURANT:<id> token from restaurant-specific WhatsApp link
        boolean explicitRestSwitch = false;
        Matcher idMatcher = RESTAURANT_TOKEN_PATTERN.matcher(msg);
        if (idMatcher.find()) {
            String requestedId = idMatcher.group(1).trim();
            Optional<Restaurant> byId = approved.stream()
                    .filter(r -> r.getId() != null && r.getId().equalsIgnoreCase(requestedId))
                    .findFirst();
            if (byId.isEmpty()) {
                return "Sorry, restaurant ID \"" + requestedId + "\" is currently unavailable or not approved. View active venues: " + baseUrl() + "/restaurants.html";
            }
            switchRestaurantContext(session, byId.get());
            explicitRestSwitch = true;
        } else {
            // Also check explicit restaurant name mention
            Optional<Restaurant> mentioned = findMentionedRestaurant(lower, approved);
            if (mentioned.isPresent()) {
                switchRestaurantContext(session, mentioned.get());
                explicitRestSwitch = true;
            } else if (session.getSelectedRestaurantId() == null && approved.size() == 1) {
                switchRestaurantContext(session, approved.get(0));
            }
        }

        Restaurant activeRest = resolveActiveRestaurant(session, approved);
        boolean restLocked = session.getSelectedRestaurantId() != null;

        String reply;
        boolean wantsWebsiteLink = lower.contains("complete on website")
                || lower.equals("website")
                || lower.equals("web link")
                || lower.equals("link")
                || lower.equals("page")
                || lower.contains("restaurant link")
                || lower.contains("restaurant page")
                || lower.contains("give me link")
                || lower.contains("send link")
                || lower.contains("menu link")
                || lower.contains("order link");
        boolean isTableBooking = lower.contains("reserve")
                || lower.contains("book table")
                || lower.contains("book a table")
                || lower.contains("table availability")
                || lower.contains("check table");
        boolean isFoodOrderDraft = !isTableBooking && (lower.startsWith("order ")
                || lower.startsWith("add ")
                || lower.startsWith("book ")
                || lower.startsWith("buy ")
                || lower.startsWith("want "));

        if (explicitRestSwitch && (lower.contains("open menu") || lower.startsWith("hi") || lower.startsWith("hello") || lower.matches(".*restaurant\\s*[:=]\\s*rest_[a-z0-9_-]+\\)?$"))) {
            reply = buildRestaurantDeepLinkGreeting(activeRest);
        } else if (lower.matches("^(hi|hello|hey|help|start|options).*")) {
            reply = buildWelcomeReply(approved, activeRest);
        } else if (wantsWebsiteLink) {
            reply = activeRest != null
                    ? activeRest.getName() + " — Restaurant Pages:\n"
                    + "• Order / Menu & Table QR Page: " + publicOrderUrl(activeRest) + "\n"
                    + "• Full Details & Table Booking: " + restaurantDetailsUrl(activeRest)
                    : "Browse all restaurants on FoodSpot: " + baseUrl() + "/restaurants.html";
        } else if (lower.contains("confirm order") || lower.equals("confirm")) {
            reply = handleConfirmDraftOrder(session, activeRest, linkedUser.orElse(null), fromPhone, contactName, msg);
        } else if (lower.startsWith("pay ") || lower.equals("pay") || lower.contains("payment method")) {
            reply = handlePaymentSelection(session, activeRest, linkedUser.orElse(null), fromPhone, contactName, msg);
        } else if (lower.equals("cart") || lower.equals("summary") || lower.equals("my cart")) {
            reply = buildDraftCartSummary(session, activeRest);
        } else if (lower.startsWith("remove ")) {
            reply = handleRemoveDraftItem(session, activeRest, msg);
        } else if (lower.contains("cancel draft") || lower.equals("clear")) {
            session.getDraftItems().clear();
            session.setDraftArrivalTime(null);
            session.setDraftTableNumber(null);
            reply = "Cleared your WhatsApp draft order. Send 'menu' or ask about any dish to start again.";
        } else if (lower.startsWith("status") || lower.startsWith("track") || lower.contains("order status") || lower.contains("my order")) {
            reply = handleOrderStatus(msg, fromPhone, linkedUser.orElse(null), activeRest);
        } else if (isTableBooking) {
            reply = handleReservationRequest(msg, activeRest, linkedUser.orElse(null), fromPhone, contactName);
        } else if (lower.startsWith("details") || lower.startsWith("info") || lower.contains("address") || lower.contains("hours") || lower.contains("timing")) {
            reply = buildRestaurantDetails(activeRest);
        } else if (lower.equals("restaurants") || lower.equals("list restaurants") || lower.equals("switch restaurant")) {
            reply = buildRestaurantsList(approved);
        } else if (lower.startsWith("menu") || lower.contains("show menu") || lower.contains("check menu") || lower.contains("food list")) {
            reply = buildMenuDisplay(activeRest);
        } else if (isFoodOrderDraft) {
            reply = handleOrderDraft(session, activeRest, msg);
        } else if (lower.contains("available") || lower.contains("availability") || lower.contains("price") || lower.contains("how much") || lower.contains("cost")) {
            reply = handleAvailabilityOrPriceQuery(msg, activeRest, approved, restLocked);
        } else {
            String dishMatch = handleAvailabilityOrPriceQuery(msg, activeRest, approved, restLocked);
            if (!dishMatch.startsWith("I couldn't find")) {
                reply = dishMatch;
            } else {
                reply = buildWelcomeReply(approved, activeRest);
            }
        }

        session.setUpdatedAt(now);
        sessionRepository.save(session);
        return reply;
    }

    private void switchRestaurantContext(WhatsAppSession session, Restaurant target) {
        if (session.getSelectedRestaurantId() != null && !session.getSelectedRestaurantId().equals(target.getId())) {
            // Strict restaurant isolation: clear stale draft items from previous restaurant
            session.getDraftItems().clear();
            session.setDraftArrivalTime(null);
            session.setDraftTableNumber(null);
            session.setPendingIntent(null);
        }
        session.setSelectedRestaurantId(target.getId());
        session.setSelectedRestaurantName(target.getName());
    }

    private String buildRestaurantDeepLinkGreeting(Restaurant r) {
        return "Welcome to *" + r.getName() + "* on FoodSpot! (ID: " + r.getId() + ")\n\n"
                + buildMenuDisplay(r) + "\n\n"
                + "Reply with:\n"
                + "• \"order 2 <dish>\" (optionally add \"table 4\" or \"at 13:00\")\n"
                + "• \"Is <dish> available?\" — Check price & stock\n"
                + "• \"reserve table for 4 at 19:30\" — Book a table\n"
                + "• \"status <OrderID>\" — Track an order\n"
                + "• \"complete on website\" — Order & pay online at " + publicOrderUrl(r);
    }

    private String buildWelcomeReply(List<Restaurant> approved, Restaurant activeRest) {
        StringBuilder sb = new StringBuilder();
        sb.append("Welcome to FoodSpot WhatsApp Assistant!\n");
        if (activeRest != null) {
            sb.append("Active restaurant: ").append(activeRest.getName()).append(" (").append(activeRest.getId()).append(")\n");
            sb.append("Complete on website: ").append(publicOrderUrl(activeRest)).append("\n\n");
        }
        sb.append("You can ask me:\n");
        sb.append("- \"menu\" — View menu & prices\n");
        sb.append("- \"Is Chicken Biryani available?\" — Check stock & price\n");
        sb.append("- \"details\" — Address, timings & ordering options\n");
        sb.append("- \"order 1 Chicken Biryani\" (or \"order 1 Chicken Biryani table 4\")\n");
        sb.append("- \"cart\" / \"confirm order\" / \"pay online\" / \"pay cash\"\n");
        sb.append("- \"reserve table for 4 today 19:30\" — Check & book tables\n");
        sb.append("- \"status FS-2026-1001\" — Track your order");
        if (approved.size() > 1) {
            sb.append("\n\nRestaurants: ");
            sb.append(String.join(", ", approved.stream().limit(5).map(Restaurant::getName).toList()));
        }
        return sb.toString();
    }

    private String buildRestaurantsList(List<Restaurant> approved) {
        StringBuilder sb = new StringBuilder("Approved FoodSpot Restaurants & Vendors:\n");
        for (Restaurant r : approved.stream().limit(8).toList()) {
            boolean open = restaurantService.isAcceptingOrdersNow(r);
            sb.append("- ").append(r.getName())
                    .append(" (").append(open ? "Open" : "Closed").append(")")
                    .append(" — Website: ").append(publicOrderUrl(r))
                    .append(" | WhatsApp: ").append(buildRestaurantWhatsAppLink(r)).append("\n");
        }
        return sb.toString().trim();
    }

    private String buildMenuDisplay(Restaurant r) {
        if (r == null) {
            return "Please select a restaurant first via its FoodSpot WhatsApp link or type \"restaurants\".";
        }
        List<MenuItem> items = menuRepository.findItems(r.getId()).stream()
                .filter(i -> i.getAvailability() == MenuItemAvailability.AVAILABLE)
                .toList();
        if (items.isEmpty()) {
            return r.getName() + " currently has no available items published. View online: " + publicOrderUrl(r);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(r.getName()).append(" Menu (Available Items):\n");
        for (MenuItem item : items.stream().limit(15).toList()) {
            sb.append("• ").append(item.getName())
                    .append(" — INR ").append(formatMoney(item.getPrice()))
                    .append(" (~").append(item.getPreparationTimeMinutes()).append(" mins prep)\n");
        }
        sb.append("\nView full menu & complete order on website: ").append(publicOrderUrl(r));
        return sb.toString();
    }

    private String buildRestaurantDetails(Restaurant r) {
        if (r == null) {
            return "No restaurant selected. Reply \"restaurants\" to list venues.";
        }
        boolean open = restaurantService.isAcceptingOrdersNow(r);
        String addr = r.getAddress() != null && r.getAddress().getFullAddress() != null
                ? r.getAddress().getFullAddress() + (r.getAddress().getCity() != null ? ", " + r.getAddress().getCity() : "")
                : "Address not listed";
        String phone = r.getContact() != null && r.getContact().getPhone() != null ? r.getContact().getPhone() : "N/A";
        return r.getName() + " (" + r.getVendorType().name().replace('_', ' ') + ")\n"
                + "Status: " + (open ? "Accepting Orders Now" : "Currently Closed") + "\n"
                + "Address: " + addr + "\n"
                + "Phone: " + phone + "\n"
                + "Cuisines: " + String.join(", ", r.getCuisineTypes()) + "\n"
                + "Options: "
                + (r.getOrderingOptions().isDineInAvailable() ? "Dine-In " : "")
                + (r.getOrderingOptions().isTakeawayAvailable() ? "Takeaway " : "")
                + (r.getOrderingOptions().isDeliveryAvailable() ? "Delivery " : "")
                + (r.getOrderingOptions().isReservationsAvailable() ? "Reservations" : "") + "\n"
                + "Website Menu & Reservations: " + restaurantDetailsUrl(r);
    }

    private String handleAvailabilityOrPriceQuery(String rawMsg, Restaurant activeRest, List<Restaurant> approved, boolean restLocked) {
        String cleaned = rawMsg.toLowerCase(Locale.ROOT)
                .replaceAll("\\b(is|are|the|price|of|how|much|does|cost|available|availability|in|at|do|you|have|for|check)\\b", " ")
                .replaceAll("[?.,!]", " ")
                .replaceAll("\\s+", " ")
                .trim();

        if (cleaned.isBlank()) {
            return "Please mention a food item name, e.g. \"Is Chicken Biryani available?\"";
        }

        // Strict restaurant isolation: if customer opened a specific restaurant's WhatsApp link/session,
        // search ONLY that restaurant's menu (never mixing another restaurant's prices or availability).
        List<Restaurant> searchScope = new ArrayList<>();
        if (restLocked && activeRest != null) {
            searchScope.add(activeRest);
        } else {
            if (activeRest != null) searchScope.add(activeRest);
            for (Restaurant r : approved) {
                if (activeRest == null || !r.getId().equals(activeRest.getId())) {
                    searchScope.add(r);
                }
            }
        }

        List<String> matches = new ArrayList<>();
        for (Restaurant r : searchScope) {
            for (MenuItem item : menuRepository.findItems(r.getId())) {
                if (item.getAvailability() == MenuItemAvailability.HIDDEN) continue;
                String itemName = item.getName() != null ? item.getName().toLowerCase(Locale.ROOT) : "";
                if (itemName.contains(cleaned) || cleaned.contains(itemName)) {
                    if (item.getAvailability() == MenuItemAvailability.AVAILABLE) {
                        matches.add("Yes, " + item.getName() + " is currently available at " + r.getName()
                                + " for INR " + formatMoney(item.getPrice())
                                + " (~" + item.getPreparationTimeMinutes() + " mins prep). "
                                + "Reply \"order 1 " + item.getName() + "\" or view menu and order here: " + publicOrderUrl(r));
                    } else {
                        matches.add("Sorry, " + item.getName() + " at " + r.getName()
                                + " is currently " + item.getAvailability().name().toLowerCase().replace('_', ' ')
                                + ". View other dishes here: " + publicOrderUrl(r));
                    }
                    if (matches.size() >= 3) break;
                }
            }
            if (matches.size() >= 3) break;
        }

        if (matches.isEmpty()) {
            return "I couldn't find \"" + cleaned + "\" on "
                    + (activeRest != null ? activeRest.getName() + "'s" : "the")
                    + " menu. Reply \"menu\" to see available dishes"
                    + (activeRest != null ? " or visit " + publicOrderUrl(activeRest) : ".");
        }
        return String.join("\n\n", matches);
    }

    private String handleOrderDraft(WhatsAppSession session, Restaurant activeRest, String msg) {
        if (activeRest == null) {
            return "Please open a restaurant's WhatsApp link or mention a restaurant name first.";
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        int qty = 1;
        Matcher qtyMatcher = Pattern.compile("(?:order|add|book(?:\\s+order)?|buy|want)\\s+(\\d+)\\s+").matcher(lower);
        if (qtyMatcher.find()) {
            qty = Math.max(1, Math.min(20, Integer.parseInt(qtyMatcher.group(1))));
        }

        Matcher tableMatcher = Pattern.compile("table\\s+(?:number\\s+)?([a-z0-9-]+)", Pattern.CASE_INSENSITIVE).matcher(msg);
        if (tableMatcher.find()) {
            session.setDraftTableNumber(tableMatcher.group(1).trim());
        }
        Matcher timeMatcher = Pattern.compile("(?:at|arrival)\\s+(\\d{1,2}:\\d{2})", Pattern.CASE_INSENSITIVE).matcher(msg);
        if (timeMatcher.find()) {
            session.setDraftArrivalTime(timeMatcher.group(1).trim());
        }

        String dishQuery = lower
                .replaceAll("^(?:order|add|book(?:\\s+order)?|buy|want)\\s+(?:\\d+\\s+)?", "")
                .replaceAll("\\btable\\s+(?:number\\s+)?[a-z0-9-]+", "")
                .replaceAll("\\b(?:at|arrival)\\s+\\d{1,2}:\\d{2}", "")
                .replaceAll("\\bpay\\s+(online|upi|card|cash|cod)\\b", "")
                .replaceAll("\\s+", " ")
                .trim();

        List<MenuItem> items = menuRepository.findItems(activeRest.getId()).stream()
                .filter(i -> i.getAvailability() == MenuItemAvailability.AVAILABLE)
                .toList();

        Optional<MenuItem> matched = items.stream()
                .filter(i -> i.getName() != null && (i.getName().toLowerCase(Locale.ROOT).contains(dishQuery)
                        || dishQuery.contains(i.getName().toLowerCase(Locale.ROOT))))
                .findFirst();

        if (matched.isEmpty()) {
            return "Could not find \"" + dishQuery + "\" at " + activeRest.getName()
                    + ". View the menu and order on the website: " + publicOrderUrl(activeRest);
        }

        MenuItem item = matched.get();
        Optional<WhatsAppSession.DraftOrderItem> existingLine = session.getDraftItems().stream()
                .filter(d -> item.getId().equals(d.getMenuItemId()))
                .findFirst();
        if (existingLine.isPresent()) {
            existingLine.get().setQuantity(existingLine.get().getQuantity() + qty);
        } else {
            WhatsAppSession.DraftOrderItem draft = new WhatsAppSession.DraftOrderItem();
            draft.setMenuItemId(item.getId());
            draft.setItemName(item.getName());
            draft.setQuantity(qty);
            draft.setUnitPrice(item.getPrice());
            session.getDraftItems().add(draft);
        }
        session.setSelectedRestaurantId(activeRest.getId());
        session.setSelectedRestaurantName(activeRest.getName());

        return "Added " + qty + "x " + item.getName() + " (INR " + formatMoney(item.getPrice() * qty) + ") at " + activeRest.getName() + ".\n\n"
                + buildDraftCartSummary(session, activeRest);
    }

    private String handleRemoveDraftItem(WhatsAppSession session, Restaurant activeRest, String msg) {
        String target = msg.toLowerCase(Locale.ROOT).replaceFirst("^remove\\s+", "").trim();
        boolean removed = session.getDraftItems().removeIf(d ->
                d.getItemName() != null && d.getItemName().toLowerCase(Locale.ROOT).contains(target));
        if (!removed) {
            return "Could not find \"" + target + "\" in your draft cart. Reply \"cart\" to inspect your items.";
        }
        return "Removed item.\n\n" + buildDraftCartSummary(session, activeRest);
    }

    private String buildDraftCartSummary(WhatsAppSession session, Restaurant activeRest) {
        if (session.getDraftItems() == null || session.getDraftItems().isEmpty()) {
            return "Your draft cart is empty." + (activeRest != null ? " View " + activeRest.getName() + " menu: " + publicOrderUrl(activeRest) : "");
        }
        double sub = session.getDraftItems().stream().mapToDouble(d -> d.getQuantity() * d.getUnitPrice()).sum();
        double tax = MoneyUtils.round(sub * (properties.getTaxRatePercent() / 100.0));
        double estTotal = MoneyUtils.round(sub + tax);
        StringBuilder sb = new StringBuilder();
        sb.append("Draft Order at ").append(activeRest != null ? activeRest.getName() : "Restaurant").append(":\n");
        for (WhatsAppSession.DraftOrderItem d : session.getDraftItems()) {
            sb.append("• ").append(d.getQuantity()).append("x ").append(d.getItemName())
                    .append(" — INR ").append(formatMoney(d.getQuantity() * d.getUnitPrice())).append("\n");
        }
        sb.append("Estimated Subtotal: INR ").append(formatMoney(sub))
                .append(" + Tax: INR ").append(formatMoney(tax))
                .append(" = INR ").append(formatMoney(estTotal)).append("\n");
        if (session.getDraftTableNumber() != null) sb.append("Table: ").append(session.getDraftTableNumber()).append("\n");
        if (session.getDraftArrivalTime() != null) sb.append("Arrival: ").append(session.getDraftArrivalTime()).append("\n");
        sb.append("\nNext steps:\n")
                .append("• Reply \"confirm order pay online\" (UPI/Cards) or \"confirm order pay cash\"\n")
                .append("• Or reply \"complete on website\" to finish at ").append(activeRest != null ? publicOrderUrl(activeRest) : baseUrl() + "/restaurants.html");
        return sb.toString();
    }

    private String handlePaymentSelection(WhatsAppSession session, Restaurant activeRest, UserProfile linkedUser, String fromPhone, String contactName, String msg) {
        String lower = msg.toLowerCase(Locale.ROOT);
        boolean requestedOnline = lower.contains("online") || lower.contains("upi") || lower.contains("card") || lower.contains("razorpay");
        PaymentMethod method = resolvePaymentMethodFromText(lower);
        String callerUid = resolveEffectiveCustomerUid(linkedUser, fromPhone);
        if (session.getLastOrderId() != null) {
            Optional<Order> ordOpt = orderRepository.findById(session.getLastOrderId());
            if (ordOpt.isPresent()) {
                Order order = ordOpt.get();
                if (callerUid.equals(order.getCustomerUid())
                        || (order.getCustomerPhone() != null && normalizeLast10(order.getCustomerPhone()).equals(normalizeLast10(fromPhone)))) {
                    if (order.getPaymentStatus() == PaymentStatus.SUCCESS) {
                        return "Order " + order.getOrderNumber() + " is already PAID. Track status: " + orderTrackingUrl(order);
                    }
                    if (requestedOnline && method == PaymentMethod.CASH_AT_RESTAURANT) {
                        return "Online payment gateway is not enabled yet. Order " + order.getOrderNumber()
                                + " remains set to Pay at Restaurant / Cash.\nRestaurant page: " + publicOrderUrl(activeRest);
                    }
                    order.setPaymentMethod(method);
                    order.setUpdatedAt(System.currentTimeMillis());
                    orderRepository.save(order);
                    PaymentRecord payRec = createOrUpdateWhatsAppPaymentRecord(order, method);
                    if (method == PaymentMethod.CASH_AT_RESTAURANT || method == PaymentMethod.CASH_ON_DELIVERY) {
                        return "Updated payment method for order " + order.getOrderNumber() + " to " + method.name().replace('_', ' ')
                                + ".\nTrack live status: " + orderTrackingUrl(order);
                    }
                    String payUrl = (payRec != null && payRec.getPaymentUrl() != null && !payRec.getPaymentUrl().isBlank())
                            ? payRec.getPaymentUrl() : orderTrackingUrl(order) + "#pay";
                    return "Payment initiated (" + (payRec != null ? payRec.getGateway() : "ONLINE") + ") for order "
                            + order.getOrderNumber() + " (INR " + formatMoney(order.getTotal()) + ").\n"
                            + "Pay securely online (UPI / Cards / NetBanking): " + payUrl + "\n"
                            + "Order details & tracking: " + orderTrackingUrl(order);
                }
            }
        }
        return handleConfirmDraftOrder(session, activeRest, linkedUser, fromPhone, contactName, "confirm order " + msg);
    }

    private String handleConfirmDraftOrder(WhatsAppSession session, Restaurant activeRest, UserProfile linkedUser, String fromPhone, String contactName, String msg) {
        if (session.getDraftItems() == null || session.getDraftItems().isEmpty()) {
            return "Your WhatsApp order draft is empty. Send e.g. \"book 1 Chicken Biryani\" or open the restaurant page: "
                    + (activeRest != null ? publicOrderUrl(activeRest) : baseUrl() + "/restaurants.html");
        }
        if (activeRest == null) {
            return "Could not resolve the restaurant for your draft order.";
        }
        if (!restaurantService.isAcceptingOrdersNow(activeRest)) {
            return activeRest.getName() + " is not accepting orders right now.";
        }
        String effectiveUid = resolveEffectiveCustomerUid(linkedUser, fromPhone);
        String effectiveName = linkedUser != null && linkedUser.getFullName() != null && !linkedUser.getFullName().isBlank()
                ? linkedUser.getFullName()
                : (contactName != null && !contactName.isBlank() ? contactName : "WhatsApp Guest (" + fromPhone + ")");
        String effectiveEmail = linkedUser != null ? linkedUser.getEmail() : "";
        String effectivePhone = (linkedUser != null && linkedUser.getPhone() != null && !linkedUser.getPhone().isBlank())
                ? linkedUser.getPhone() : fromPhone;

        Matcher tableMatcher = Pattern.compile("table\\s+(?:number\\s+)?([a-z0-9-]+)", Pattern.CASE_INSENSITIVE).matcher(msg);
        if (tableMatcher.find()) {
            session.setDraftTableNumber(tableMatcher.group(1).trim());
        }
        Matcher timeMatcher = Pattern.compile("(?:at|arrival)\\s+(\\d{1,2}:\\d{2})", Pattern.CASE_INSENSITIVE).matcher(msg);
        if (timeMatcher.find()) {
            session.setDraftArrivalTime(timeMatcher.group(1).trim());
        }
        PaymentMethod paymentMethod = resolvePaymentMethodFromText(msg.toLowerCase(Locale.ROOT));

        List<OrderItemSnapshot> snaps = new ArrayList<>();
        double subtotal = 0.0;
        int maxPrep = -1;

        for (WhatsAppSession.DraftOrderItem d : session.getDraftItems()) {
            MenuItem live = menuRepository.findItemById(activeRest.getId(), d.getMenuItemId()).orElse(null);
            if (live == null || live.getAvailability() != MenuItemAvailability.AVAILABLE) {
                return "Sorry, " + d.getItemName() + " is no longer available at " + activeRest.getName() + ". Reply \"clear\" to restart.";
            }
            double line = MoneyUtils.round(live.getPrice() * d.getQuantity());
            subtotal += line;
            int prep = Math.max(0, live.getPreparationTimeMinutes());
            maxPrep = Math.max(maxPrep, prep);

            OrderItemSnapshot s = new OrderItemSnapshot();
            s.setMenuItemId(live.getId());
            s.setItemName(live.getName());
            s.setFoodType(live.getFoodType().name());
            s.setQuantity(d.getQuantity());
            s.setBaseUnitPrice(live.getPrice());
            s.setEffectiveUnitPrice(live.getPrice());
            s.setLineTotal(line);
            s.setPreparationTimeMinutes(prep);
            snaps.add(s);
        }

        subtotal = MoneyUtils.round(subtotal);
        double tax = MoneyUtils.round(subtotal * (properties.getTaxRatePercent() / 100.0));
        boolean isAdvance = session.getDraftArrivalTime() != null && !session.getDraftArrivalTime().isBlank();
        boolean hasTable = session.getDraftTableNumber() != null && !session.getDraftTableNumber().isBlank();
        double pkg = (isAdvance || hasTable) ? 0.0 : activeRest.getDeliverySettings().getPackagingFee();
        double total = MoneyUtils.round(subtotal + tax + pkg);

        long now = System.currentTimeMillis();
        Order order = new Order();
        order.setId(IdGenerator.shortId("ord"));
        order.setOrderNumber(IdGenerator.orderNumber());
        order.setInvoiceNumber(IdGenerator.invoiceNumber());
        order.setCustomerUid(effectiveUid);
        order.setCustomerName(effectiveName);
        order.setCustomerEmail(effectiveEmail);
        order.setCustomerPhone(effectivePhone);
        order.setRestaurantId(activeRest.getId());
        order.setRestaurantName(activeRest.getName());
        order.setRestaurantAddress(activeRest.getAddress().getFullAddress());
        order.setRestaurantPhone(activeRest.getContact().getPhone());
        order.setOrderType(isAdvance ? OrderType.ADVANCE_DINE_IN : (hasTable ? OrderType.DINE_IN : OrderType.TAKEAWAY));
        order.setPaymentMethod(paymentMethod);
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setItemsSnapshot(snaps);
        order.setSubtotal(subtotal);
        order.setTax(tax);
        order.setPackagingFee(pkg);
        order.setTotal(total);
        order.setSource(OrderSource.WHATSAPP);
        order.setEstimatedPreparationTimeMinutes(maxPrep >= 0 ? maxPrep : Math.max(0, activeRest.getDeliverySettings().getEstimatedPreparationMinutes()));
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        if (hasTable) {
            String tblNum = session.getDraftTableNumber();
            tableRepository.findByRestaurantId(activeRest.getId()).stream()
                    .filter(t -> t.getTableNumber().equalsIgnoreCase(tblNum)
                            || t.getTableNumber().replaceFirst("(?i)^T0*", "").equalsIgnoreCase(tblNum.replaceFirst("^0+", "")))
                    .findFirst()
                    .ifPresent(t -> {
                        order.setTableId(t.getId());
                        order.setTableReference(t.getTableNumber());
                    });
            if (order.getTableReference() == null) {
                order.setTableReference(tblNum);
            }
        }

        if (isAdvance) {
            try {
                ZoneId restZone = restaurantService.resolveZone(activeRest);
                LocalTime lt = LocalTime.parse(session.getDraftArrivalTime());
                LocalDateTime ldt = LocalDateTime.of(LocalDate.now(restZone), lt);
                long arrivalMs = ldt.atZone(restZone).toInstant().toEpochMilli();
                restaurantService.validateArrivalTimestamp(activeRest, arrivalMs, now);
                order.setAdvanceOrder(true);
                order.setExpectedArrivalAt(arrivalMs);
                order.setExpectedArrivalDisplay(session.getDraftArrivalTime());
            } catch (Exception ex) {
                order.setPickupTime(session.getDraftArrivalTime());
            }
        }

        if (!properties.isRazorpayConfigured() && !properties.isDemoPaymentEnabled()) {
            return "Online payment gateway is required to confirm orders on FoodSpot. Please complete payment on the web menu link once configured: "
                    + publicOrderUrl(activeRest);
        }

        order.setStatus(OrderStatus.AWAITING_PAYMENT);
        orderRepository.save(order);

        OrderStatusHistory historyEntry = new OrderStatusHistory();
        historyEntry.setId(IdGenerator.shortId("osh"));
        historyEntry.setOldStatus(null);
        historyEntry.setNewStatus(OrderStatus.AWAITING_PAYMENT);
        historyEntry.setChangedBy(effectiveUid);
        historyEntry.setReason("WhatsApp order awaiting verified online payment");
        historyEntry.setTimestamp(now);
        orderRepository.addStatusHistory(order.getId(), historyEntry);

        PaymentRecord payRec = createOrUpdateWhatsAppPaymentRecord(order, paymentMethod);

        session.getDraftItems().clear();
        session.setDraftArrivalTime(null);
        session.setDraftTableNumber(null);
        session.setLastOrderId(order.getId());

        String payUrl = (payRec != null && payRec.getPaymentUrl() != null && !payRec.getPaymentUrl().isBlank())
                ? payRec.getPaymentUrl() : orderTrackingUrl(order) + "#pay";
        String paymentNote = "Complete mandatory online payment (" + (payRec != null ? payRec.getGateway() : "RAZORPAY") + "): " + payUrl;

        return "Order Created (Awaiting Payment): " + order.getOrderNumber() + "\n"
                + "Restaurant: " + activeRest.getName() + "\n"
                + (order.getTableReference() != null ? "Table: " + order.getTableReference() + "\n" : "")
                + "Total: INR " + formatMoney(total) + "\n"
                + "Prep Time: ~" + order.getEstimatedPreparationTimeMinutes() + " mins\n"
                + "Status: Awaiting Payment (kitchen starts only after payment verification)\n"
                + paymentNote + "\n"
                + "Restaurant page: " + restaurantDetailsUrl(activeRest) + "\n"
                + "Pay & Track order: " + orderTrackingUrl(order);
    }

    private PaymentRecord createOrUpdateWhatsAppPaymentRecord(Order order, PaymentMethod method) {
        if (paymentRepository == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        PaymentRecord rec = paymentRepository.findPaymentByOrderId(order.getId()).orElseGet(PaymentRecord::new);
        if (rec.getId() == null) {
            rec.setId(IdGenerator.shortId("pay"));
            rec.setCreatedAt(now);
        }
        rec.setOrderId(order.getId());
        rec.setCustomerUid(order.getCustomerUid());
        rec.setRestaurantId(order.getRestaurantId());
        rec.setAmount(order.getTotal());
        rec.setUpdatedAt(now);
        boolean demoEnabled = PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository);
        if (method == PaymentMethod.ONLINE_RAZORPAY && properties.isRazorpayConfigured() && !demoEnabled) {
            String rzpOrderId = getRazorpayClient().createOrder(
                    order.getOrderNumber(), order.getId(), order.getRestaurantId(), order.getTotal());
            rec.setGateway("RAZORPAY");
            rec.setGatewayOrderId(rzpOrderId);
            try {
                RazorpayGatewayClient.PaymentLinkResult link = getRazorpayClient().createPaymentLink(order, orderTrackingUrl(order));
                if (link.shortUrl() != null && !link.shortUrl().isBlank()) {
                    rec.setPaymentUrl(link.shortUrl());
                }
            } catch (Exception ex) {
                log.debug("Payment link optional step skipped for {}: {}", order.getOrderNumber(), ex.getMessage());
            }
            rec.setStatus(PaymentStatus.INITIATED);
            rec.setDemoTransaction(false);
        } else if (demoEnabled) {
            rec.setGateway("DEMO_SANDBOX");
            rec.setGatewayOrderId("demo_" + IdGenerator.secureToken(8));
            rec.setStatus(PaymentStatus.INITIATED);
            rec.setDemoTransaction(true);
        } else {
            rec.setGateway("UNCONFIGURED");
            rec.setStatus(PaymentStatus.PENDING);
            rec.setDemoTransaction(false);
        }
        return paymentRepository.savePayment(rec);
    }

    private PaymentMethod resolvePaymentMethodFromText(String lower) {
        if (PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository)) {
            return PaymentMethod.DEMO_SANDBOX;
        }
        return PaymentMethod.ONLINE_RAZORPAY;
    }

    private String handleReservationRequest(String msg, Restaurant activeRest, UserProfile linkedUser, String fromPhone, String contactName) {
        if (activeRest == null) {
            return "Please open a restaurant's WhatsApp link or mention a restaurant name first.";
        }
        int guests = 2;
        Matcher gMatch = Pattern.compile("(?:for|guests?)\\s+(\\d+)", Pattern.CASE_INSENSITIVE).matcher(msg);
        if (gMatch.find()) {
            guests = Math.max(1, Math.min(20, Integer.parseInt(gMatch.group(1))));
        }
        String date = LocalDate.now().toString();
        Matcher dMatch = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})").matcher(msg);
        if (dMatch.find()) {
            date = dMatch.group(1);
        }
        String time = null;
        Matcher tMatch = Pattern.compile("(\\d{1,2}:\\d{2})").matcher(msg);
        if (tMatch.find()) {
            String rawT = tMatch.group(1);
            time = rawT.length() == 4 ? "0" + rawT : rawT;
        }

        if (time == null) {
            return "To check or book a table at " + activeRest.getName() + ", reply like:\n"
                    + "\"reserve table for 4 at 19:30\"\n"
                    + "Or book directly on the website: " + restaurantDetailsUrl(activeRest) + "#reserve";
        }

        Map<String, Object> avail = tableReservationService.checkAvailability(activeRest.getId(), date, time, guests);
        boolean isAvailable = Boolean.TRUE.equals(avail.get("available"));
        if (!isAvailable) {
            return "Sorry, no table is available at " + activeRest.getName() + " for " + guests
                    + " guests on " + date + " at " + time + ". (" + avail.get("reason") + ")\n"
                    + "Check other slots here: " + restaurantDetailsUrl(activeRest) + "#reserve";
        }

        if (msg.toLowerCase(Locale.ROOT).contains("availability") || msg.toLowerCase(Locale.ROOT).contains("check")) {
            return "Yes! " + avail.get("reason") + " on " + date + " at " + time + ".\n"
                    + "Reply \"reserve table for " + guests + " at " + time + "\" or book here: " + restaurantDetailsUrl(activeRest) + "#reserve";
        }

        UserProfile bookingUser = linkedUser != null ? linkedUser : buildGuestUserProfile(fromPhone, contactName);

        try {
            ReservationCreateRequest req = new ReservationCreateRequest();
            req.setRestaurantId(activeRest.getId());
            req.setDate(date);
            req.setTime(time);
            req.setGuestCount(guests);
            req.setSeatingPreference("Indoor");
            Reservation created = tableReservationService.createReservation(new AuthenticatedUser(bookingUser, true), req);
            return "Table Reservation Requested!\n"
                    + "Code: " + created.getReservationCode() + "\n"
                    + "Restaurant: " + activeRest.getName() + "\n"
                    + "Date/Time: " + created.getDate() + " at " + created.getTime() + "\n"
                    + "Table: " + created.getTableNumber() + " (" + created.getGuestCount() + " guests)\n"
                    + "Status: " + created.getStatus() + "\n"
                    + "Restaurant page: " + restaurantDetailsUrl(activeRest) + "\n"
                    + "Manage reservations: " + baseUrl() + "/reservations.html";
        } catch (Exception ex) {
            return "Unable to book automatically (" + ex.getMessage() + "). Please reserve here: " + restaurantDetailsUrl(activeRest) + "#reserve";
        }
    }

    private String handleOrderStatus(String msg, String fromPhone, UserProfile linkedUser, Restaurant activeRest) {
        Matcher m = Pattern.compile("(FS-[A-Z0-9-]+)", Pattern.CASE_INSENSITIVE).matcher(msg);
        String targetCode = m.find() ? m.group(1).toUpperCase(Locale.ROOT) : null;

        List<Order> matchingOrders = new ArrayList<>();
        if (linkedUser != null) {
            matchingOrders = orderRepository.findByCustomerUid(linkedUser.getUid());
        } else {
            String guestUid = resolveEffectiveCustomerUid(null, fromPhone);
            String phoneDigits = normalizeLast10(fromPhone);
            if (!phoneDigits.isEmpty()) {
                matchingOrders = orderRepository.findAll().stream()
                        .filter(o -> guestUid.equals(o.getCustomerUid())
                                || (o.getCustomerPhone() != null && normalizeLast10(o.getCustomerPhone()).equals(phoneDigits)))
                        .toList();
            }
        }

        if (targetCode != null) {
            Optional<Order> found = matchingOrders.stream()
                    .filter(o -> targetCode.equalsIgnoreCase(o.getOrderNumber()))
                    .findFirst();
            if (found.isEmpty()) {
                return "Could not find order " + targetCode + " linked to your phone number. View your orders at: " + baseUrl() + "/orders.html";
            }
            return formatOrderStatusReply(found.get());
        }

        if (activeRest != null) {
            List<Order> restOrders = matchingOrders.stream()
                    .filter(o -> activeRest.getId().equals(o.getRestaurantId()))
                    .toList();
            if (!restOrders.isEmpty()) {
                return formatOrderStatusReply(restOrders.get(0));
            }
        }

        if (matchingOrders.isEmpty()) {
            return "No recent orders found for your phone number. Track orders online at: " + baseUrl() + "/orders.html";
        }
        return formatOrderStatusReply(matchingOrders.get(0));
    }

    private String formatOrderStatusReply(Order o) {
        String readyText = o.getEstimatedReadyAt() > 0
                ? Instant.ofEpochMilli(o.getEstimatedReadyAt()).atZone(ZoneId.systemDefault()).toLocalTime().format(TIME_FMT)
                : "~" + o.getEstimatedPreparationTimeMinutes() + " mins";
        return "Order " + o.getOrderNumber() + " (" + o.getRestaurantName() + ")\n"
                + "Status: " + o.getStatus().getDisplayLabel() + "\n"
                + (o.getTableReference() != null ? "Table: " + o.getTableReference() + "\n" : "")
                + "Estimated Ready: " + readyText + "\n"
                + "Payment: " + o.getPaymentStatus() + "\n"
                + "Track live: " + orderTrackingUrl(o);
    }

    private Optional<Restaurant> findMentionedRestaurant(String lowerMsg, List<Restaurant> approved) {
        return approved.stream()
                .filter(r -> r.getName() != null && lowerMsg.contains(r.getName().toLowerCase(Locale.ROOT)))
                .findFirst();
    }

    private Restaurant resolveActiveRestaurant(WhatsAppSession session, List<Restaurant> approved) {
        if (session.getSelectedRestaurantId() != null) {
            for (Restaurant r : approved) {
                if (r.getId().equals(session.getSelectedRestaurantId())) {
                    return r;
                }
            }
        }
        return approved.isEmpty() ? null : approved.get(0);
    }

    private String resolveEffectiveCustomerUid(UserProfile linkedUser, String fromPhone) {
        if (linkedUser != null && linkedUser.getUid() != null && !linkedUser.getUid().isBlank()) {
            return linkedUser.getUid();
        }
        String last10 = normalizeLast10(fromPhone);
        return "wa_" + (!last10.isEmpty() ? last10 : IdGenerator.secureToken(6));
    }

    private UserProfile buildGuestUserProfile(String fromPhone, String contactName) {
        UserProfile guest = new UserProfile();
        guest.setUid(resolveEffectiveCustomerUid(null, fromPhone));
        guest.setFullName(contactName != null && !contactName.isBlank() ? contactName : "WhatsApp Guest");
        guest.setPhone(fromPhone);
        guest.setRoles(List.of(UserRole.CUSTOMER));
        guest.setAccountStatus(AccountStatus.ACTIVE);
        return guest;
    }

    private Map<String, String> extractContactNames(Map<?, ?> value) {
        Map<String, String> map = new HashMap<>();
        Object contactsObj = value.get("contacts");
        if (!(contactsObj instanceof List<?> contacts)) {
            return map;
        }
        for (Object cObj : contacts) {
            if (!(cObj instanceof Map<?, ?> c)) continue;
            Object waId = c.get("wa_id");
            Object prof = c.get("profile");
            if (waId != null && prof instanceof Map<?, ?> p && p.get("name") != null) {
                map.put(String.valueOf(waId), String.valueOf(p.get("name")));
            }
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private String extractMessageText(Map<String, Object> msg) {
        Object textObj = msg.get("text");
        if (textObj instanceof Map<?, ?> textMap && textMap.get("body") != null) {
            return String.valueOf(textMap.get("body"));
        }
        Object interactiveObj = msg.get("interactive");
        if (interactiveObj instanceof Map<?, ?> inter) {
            if (inter.get("button_reply") instanceof Map<?, ?> br && br.get("title") != null) {
                return String.valueOf(br.get("title"));
            }
            if (inter.get("list_reply") instanceof Map<?, ?> lr && lr.get("title") != null) {
                return String.valueOf(lr.get("title"));
            }
        }
        return null;
    }

    private void sendWhatsAppReplyIfConfigured(String toPhone, String text) {
        if (!properties.isWhatsappConfigured()) {
            return;
        }
        try {
            String url = properties.getWhatsappGraphApiBaseUrl().replaceAll("/+$", "")
                    + "/" + properties.getWhatsappPhoneNumberId() + "/messages";
            String body = "{\"messaging_product\":\"whatsapp\","
                    + "\"to\":\"" + escapeJson(toPhone) + "\","
                    + "\"type\":\"text\","
                    + "\"text\":{\"body\":\"" + escapeJson(text) + "\"}}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + properties.getWhatsappAccessToken())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 300) {
                log.warn("WhatsApp Cloud API reply returned {}: {}", resp.statusCode(), resp.body());
            }
        } catch (Exception ex) {
            log.warn("Failed sending WhatsApp Cloud API reply: {}", ex.getMessage());
        }
    }

    private String baseUrl() {
        return properties.getFrontendPublicUrl().replaceAll("/+$", "");
    }

    private String publicOrderUrl(Restaurant r) {
        return baseUrl() + "/public-order.html?slug=" + r.getSlug() + "&source=whatsapp&restaurantId=" + r.getId();
    }

    private String restaurantDetailsUrl(Restaurant r) {
        return baseUrl() + "/restaurant-details.html?id=" + r.getId();
    }

    private String orderTrackingUrl(Order o) {
        return baseUrl() + "/order-details.html?id=" + o.getId();
    }

    private String formatMoney(double val) {
        return String.format(Locale.US, "%.2f", val);
    }

    private String normalizeLast10(String phone) {
        if (phone == null) return "";
        String digits = phone.replaceAll("[^0-9]", "");
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
