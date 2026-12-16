package com.foodspot.service;

import com.foodspot.dto.RestaurantRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.SlugUtils;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final MenuRepository menuRepository;
    private final UserRepository userRepository;
    private final PermissionGuard permissionGuard;
    private final AuditService auditService;
    private com.foodspot.repository.OrderRepository orderRepository;
    private com.foodspot.repository.CartRepository cartRepository;

    public RestaurantService(
            RestaurantRepository restaurantRepository,
            MenuRepository menuRepository,
            UserRepository userRepository,
            PermissionGuard permissionGuard,
            AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.menuRepository = menuRepository;
        this.userRepository = userRepository;
        this.permissionGuard = permissionGuard;
        this.auditService = auditService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRoleCheckRepositories(
            com.foodspot.repository.OrderRepository orderRepository,
            com.foodspot.repository.CartRepository cartRepository) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
    }

    public Restaurant registerRestaurant(AuthenticatedUser user, RestaurantRequest req) {
        if (user.hasRole(UserRole.KITCHEN_STAFF)
                || user.hasRole(UserRole.RESTAURANT_MANAGER)
                || user.hasRole(UserRole.PLATFORM_ADMIN)
                || user.hasRole(UserRole.DELIVERY_PARTNER)) {
            throw new com.foodspot.exception.ConflictException("ROLE_CONFLICT",
                    "Kitchen Staff, Admin, and Delivery accounts cannot also register as a Restaurant Owner. Create a dedicated Restaurant Owner account.");
        }
        if (!user.hasRole(UserRole.RESTAURANT_OWNER)
                && orderRepository != null
                && !orderRepository.findByCustomerUid(user.getUid()).isEmpty()) {
            throw new com.foodspot.exception.ConflictException("CUSTOMER_HISTORY_CONFLICT",
                    "This account already has Customer order history. One account cannot be both a Customer and a Restaurant Owner — please use a separate email/Google account.");
        }
        long now = System.currentTimeMillis();
        Restaurant r = new Restaurant();
        r.setId(IdGenerator.shortId("rest"));
        r.setOwnerUid(user.getUid());
        applyRequestFields(r, req);

        String baseSlug = SlugUtils.toSlug(req.getSlug() != null && !req.getSlug().isBlank() ? req.getSlug() : req.getName());
        r.setSlug(ensureUniqueSlug(baseSlug, null));
        r.setApprovalStatus(RestaurantApprovalStatus.PENDING_APPROVAL);
        r.setActive(true);
        r.setCreatedAt(now);
        r.setUpdatedAt(now);

        if (r.getOpeningHours().isEmpty()) {
            r.setOpeningHours(defaultOpeningHours());
        }

        restaurantRepository.save(r);

        // Grant exclusive RESTAURANT_OWNER role to creator (removes default CUSTOMER role)
        UserProfile profile = user.getProfile();
        if (!profile.getRoles().contains(UserRole.RESTAURANT_OWNER) || profile.getRoles().size() > 1) {
            profile.setRoles(new java.util.ArrayList<>(java.util.List.of(UserRole.RESTAURANT_OWNER)));
            profile.setUpdatedAt(now);
            userRepository.save(profile);
            if (cartRepository != null) {
                cartRepository.clearCart(profile.getUid());
            }
        }

        auditService.record(user.getUid(), user.getEmail(), "RESTAURANT_REGISTERED", "RESTAURANT", r.getId(),
                Map.of("name", r.getName(), "status", r.getApprovalStatus().name()));
        return r;
    }

    public Restaurant updateRestaurant(AuthenticatedUser user, String restaurantId, RestaurantRequest req) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        applyRequestFields(r, req);
        if (req.getSlug() != null && !req.getSlug().isBlank()) {
            r.setSlug(ensureUniqueSlug(SlugUtils.toSlug(req.getSlug()), restaurantId));
        }
        r.setUpdatedAt(System.currentTimeMillis());
        restaurantRepository.save(r);
        auditService.record(user.getUid(), user.getEmail(), "RESTAURANT_UPDATED", "RESTAURANT", restaurantId, null);
        return r;
    }

    public Restaurant markGoogleBusinessSetup(AuthenticatedUser user, String restaurantId, boolean completed) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        r.setGoogleBusinessSetupCompleted(completed);
        r.setGoogleBusinessSetupCompletedAt(completed ? System.currentTimeMillis() : 0L);
        r.setUpdatedAt(System.currentTimeMillis());
        return restaurantRepository.save(r);
    }

    public Restaurant getPublicById(String restaurantId) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive()) {
            throw new ResourceNotFoundException("Restaurant not available");
        }
        return r;
    }

    public Optional<Restaurant> getPublicByIdOptional(String restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED && r.isActive());
    }

    public Restaurant getPublicBySlug(String slug) {
        Restaurant r = restaurantRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive()) {
            throw new ResourceNotFoundException("Restaurant not available");
        }
        return r;
    }

    public List<Restaurant> listOwnerAndAssignedRestaurants(AuthenticatedUser user) {
        if (user.isAdmin()) {
            return restaurantRepository.findAll();
        }
        Map<String, Restaurant> combined = new LinkedHashMap<>();
        for (Restaurant r : restaurantRepository.findByOwnerUid(user.getUid())) {
            combined.put(r.getId(), r);
        }
        for (Restaurant r : restaurantRepository.findAll()) {
            if (!combined.containsKey(r.getId())) {
                Optional<StaffMember> staff = restaurantRepository.findStaff(r.getId(), user.getUid());
                if (staff.isPresent() && staff.get().isActive()) {
                    combined.put(r.getId(), r);
                }
            }
        }
        return new ArrayList<>(combined.values());
    }

    public Map<String, Object> discoverPublicRestaurants(
            String query,
            String cuisine,
            String location,
            Boolean vegOnly,
            String priceTier,
            Double minRating,
            Boolean deliveryAvailable,
            Boolean openNow,
            String sortBy,
            int page,
            int size) {
        return discoverPublicRestaurants(query, cuisine, location, null, vegOnly, priceTier, minRating, deliveryAvailable, openNow, sortBy, page, size);
    }

    public Map<String, Object> discoverPublicRestaurants(
            String query,
            String cuisine,
            String location,
            String vendorType,
            Boolean vegOnly,
            String priceTier,
            Double minRating,
            Boolean deliveryAvailable,
            Boolean openNow,
            String sortBy,
            int page,
            int size) {

        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String loc = location == null ? "" : location.trim().toLowerCase(Locale.ROOT);
        String cuis = cuisine == null ? "" : cuisine.trim().toLowerCase(Locale.ROOT);
        String vt = vendorType == null ? "" : vendorType.trim().toUpperCase(Locale.ROOT);

        List<Restaurant> approved = restaurantRepository.findAll().stream()
                .filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED && r.isActive())
                .filter(r -> {
                    if (q.isEmpty()) return true;
                    boolean nameMatch = r.getName() != null && r.getName().toLowerCase(Locale.ROOT).contains(q);
                    boolean descMatch = r.getDescription() != null && r.getDescription().toLowerCase(Locale.ROOT).contains(q);
                    boolean cuisineMatch = r.getCuisineTypes().stream().anyMatch(c -> c.toLowerCase(Locale.ROOT).contains(q));
                    if (nameMatch || descMatch || cuisineMatch) return true;
                    return menuRepository.findItems(r.getId()).stream()
                            .filter(m -> m.getAvailability() != MenuItemAvailability.HIDDEN)
                            .anyMatch(m -> m.getName() != null && m.getName().toLowerCase(Locale.ROOT).contains(q));
                })
                .filter(r -> cuis.isEmpty() || r.getCuisineTypes().stream().anyMatch(c -> c.equalsIgnoreCase(cuis)))
                .filter(r -> loc.isEmpty()
                        || (r.getAddress().getCity() != null && r.getAddress().getCity().toLowerCase(Locale.ROOT).contains(loc))
                        || (r.getAddress().getFullAddress() != null && r.getAddress().getFullAddress().toLowerCase(Locale.ROOT).contains(loc)))
                .filter(r -> vt.isEmpty() || vt.equals(r.getVendorType().name()))
                .filter(r -> vegOnly == null || !vegOnly || r.isVegOnly())
                .filter(r -> priceTier == null || priceTier.isBlank() || priceTier.equals(r.getPriceTier()))
                .filter(r -> minRating == null || r.getRating() >= minRating)
                .filter(r -> deliveryAvailable == null || !deliveryAvailable || r.getOrderingOptions().isDeliveryAvailable())
                .filter(r -> openNow == null || !openNow || isAcceptingOrdersNow(r))
                .collect(Collectors.toList());

        Comparator<Restaurant> comparator = switch (sortBy == null ? "popularity" : sortBy.toLowerCase(Locale.ROOT)) {
            case "rating" -> Comparator.comparingDouble(Restaurant::getRating).reversed();
            case "prep_time" -> Comparator.comparingInt(r -> r.getDeliverySettings().getEstimatedPreparationMinutes());
            case "price" -> Comparator.comparing(r -> r.getPriceTier() != null ? r.getPriceTier() : "$$");
            default -> Comparator.comparingInt(Restaurant::getPopularityScore).reversed()
                    .thenComparingDouble(Restaurant::getRating).reversed();
        };
        approved.sort(comparator);

        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));
        int from = Math.min(safePage * safeSize, approved.size());
        int to = Math.min(from + safeSize, approved.size());

        List<Map<String, Object>> enriched = approved.subList(from, to).stream()
                .map(r -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("restaurant", r);
                    item.put("acceptingOrders", isAcceptingOrdersNow(r));
                    return item;
                })
                .toList();

        return Map.of(
                "items", enriched,
                "total", approved.size(),
                "page", safePage,
                "size", safeSize,
                "totalPages", (int) Math.ceil(approved.size() / (double) safeSize)
        );
    }

    public ZoneId resolveZone(Restaurant r) {
        String tz = (r != null && r.getTimezone() != null && !r.getTimezone().isBlank())
                ? r.getTimezone().trim()
                : "Asia/Kolkata";
        try {
            return ZoneId.of(tz);
        } catch (Exception ex) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    public boolean isAcceptingOrdersNow(Restaurant r) {
        if (r == null || !r.isActive() || r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || r.isTemporarilyClosed()) {
            return false;
        }
        ZoneId zone = resolveZone(r);
        ZonedDateTime zNow = Instant.now().atZone(zone);
        LocalDate today = zNow.toLocalDate();
        String todayStr = today.toString();
        if (r.getSpecialHolidayDates() != null && r.getSpecialHolidayDates().contains(todayStr)) {
            return false;
        }
        DayOfWeek dow = today.getDayOfWeek();
        String dayName = dow.getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ROOT);
        if (r.getWeeklyHolidays() != null && r.getWeeklyHolidays().stream().anyMatch(h -> h.equalsIgnoreCase(dayName))) {
            return false;
        }
        Map<String, Restaurant.OpeningHoursWindow> hours = r.getOpeningHours();
        if (hours == null || hours.isEmpty()) {
            return true;
        }
        Restaurant.OpeningHoursWindow win = hours.getOrDefault(dayName, hours.get(dayName.substring(0, 3)));
        if (win == null) {
            return true;
        }
        if (!win.isOpen()) {
            return false;
        }
        try {
            LocalTime now = zNow.toLocalTime();
            LocalTime open = LocalTime.parse(win.getOpenTime());
            LocalTime close = LocalTime.parse(win.getCloseTime());
            if (close.isBefore(open)) {
                return !now.isBefore(open) || !now.isAfter(close);
            }
            return !now.isBefore(open) && !now.isAfter(close);
        } catch (Exception ex) {
            return true;
        }
    }

    public void validateArrivalTimestamp(Restaurant r, long arrivalMs, long nowMs) {
        if (arrivalMs < nowMs - 2 * 60_000L) {
            throw new BadRequestException("INVALID_ARRIVAL_TIME", "Selected arrival time has already passed. Choose an upcoming time today.");
        }
        if (r == null) {
            return;
        }
        ZoneId zone = resolveZone(r);
        LocalDate nowDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
        ZonedDateTime arrivalZoned = Instant.ofEpochMilli(arrivalMs).atZone(zone);
        LocalDate arrivalDate = arrivalZoned.toLocalDate();
        if (!arrivalDate.equals(nowDate)) {
            throw new BadRequestException("TODAY_ONLY_ARRIVAL", "Advance orders can only be scheduled for today (" + nowDate + ").");
        }
        if (r.getSpecialHolidayDates() != null && r.getSpecialHolidayDates().contains(arrivalDate.toString())) {
            throw new BadRequestException("HOLIDAY_CLOSED", "Restaurant is closed on " + arrivalDate + ".");
        }
        String dayName = arrivalDate.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ROOT);
        if (r.getWeeklyHolidays() != null && r.getWeeklyHolidays().stream().anyMatch(h -> h.equalsIgnoreCase(dayName))) {
            throw new BadRequestException("WEEKLY_HOLIDAY_CLOSED", "Restaurant is closed on " + dayName.toLowerCase(Locale.ENGLISH) + "s.");
        }
        Map<String, Restaurant.OpeningHoursWindow> hours = r.getOpeningHours();
        if (hours != null && !hours.isEmpty()) {
            Restaurant.OpeningHoursWindow win = hours.getOrDefault(dayName, hours.get(dayName.substring(0, 3)));
            if (win != null) {
                if (!win.isOpen()) {
                    throw new BadRequestException("OUTSIDE_OPERATING_HOURS", "Restaurant is closed for orders today.");
                }
                try {
                    LocalTime t = arrivalZoned.toLocalTime();
                    LocalTime open = LocalTime.parse(win.getOpenTime());
                    LocalTime close = LocalTime.parse(win.getCloseTime());
                    boolean within = close.isBefore(open)
                            ? (!t.isBefore(open) || !t.isAfter(close))
                            : (!t.isBefore(open) && !t.isAfter(close));
                    if (!within) {
                        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
                        throw new BadRequestException("OUTSIDE_OPERATING_HOURS",
                                "Arrival time must be within restaurant operating hours today ("
                                        + open.format(fmt) + " - " + close.format(fmt) + ").");
                    }
                } catch (BadRequestException ex) {
                    throw ex;
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void applyRequestFields(Restaurant r, RestaurantRequest req) {
        r.setName(req.getName().trim());
        r.setDescription(req.getDescription().trim());
        r.setLogoUrl(req.getLogoUrl());
        r.setCoverImageUrl(req.getCoverImageUrl());
        r.setCuisineTypes(req.getCuisineTypes());
        if (req.getAddress() != null) r.setAddress(req.getAddress());
        if (req.getContact() != null) r.setContact(req.getContact());
        if (req.getOpeningHours() != null) r.setOpeningHours(req.getOpeningHours());
        if (req.getWeeklyHolidays() != null) r.setWeeklyHolidays(req.getWeeklyHolidays());
        if (req.getSpecialHolidayDates() != null) r.setSpecialHolidayDates(req.getSpecialHolidayDates());
        if (req.getDeliverySettings() != null) r.setDeliverySettings(req.getDeliverySettings());
        if (req.getOrderingOptions() != null) r.setOrderingOptions(req.getOrderingOptions());
        if (req.getTemporarilyClosed() != null) r.setTemporarilyClosed(req.getTemporarilyClosed());
        if (req.getVegOnly() != null) r.setVegOnly(req.getVegOnly());
        if (req.getPriceTier() != null && !req.getPriceTier().isBlank()) r.setPriceTier(req.getPriceTier());
        if (req.getVendorType() != null) r.setVendorType(req.getVendorType());
        if (req.getKitchenConcurrentCapacity() != null) r.setKitchenConcurrentCapacity(req.getKitchenConcurrentCapacity());
        if (req.getKitchenBusyExtraMinutes() != null) r.setKitchenBusyExtraMinutes(req.getKitchenBusyExtraMinutes());
        if (req.getWhatsappPhone() != null) r.setWhatsappPhone(req.getWhatsappPhone().trim());
        if (req.getMerchantUpiId() != null) {
            String upi = req.getMerchantUpiId().trim();
            if (!upi.isEmpty() && !upi.matches("^[A-Za-z0-9._-]{2,64}@[A-Za-z0-9]{2,64}$")) {
                throw new BadRequestException("INVALID_UPI_ID", "Merchant UPI ID must look like name@bank");
            }
            r.setMerchantUpiId(upi.isEmpty() ? null : upi);
        }
    }

    private String ensureUniqueSlug(String candidate, String selfId) {
        String slug = candidate;
        int attempt = 1;
        while (true) {
            Optional<Restaurant> existing = restaurantRepository.findBySlug(slug);
            if (existing.isEmpty() || existing.get().getId().equals(selfId)) {
                return slug;
            }
            slug = candidate + "-" + attempt++;
        }
    }

    private Map<String, Restaurant.OpeningHoursWindow> defaultOpeningHours() {
        Map<String, Restaurant.OpeningHoursWindow> map = new LinkedHashMap<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            Restaurant.OpeningHoursWindow win = new Restaurant.OpeningHoursWindow();
            win.setOpen(true);
            win.setOpenTime("09:00");
            win.setCloseTime("22:30");
            map.put(day.name(), win);
        }
        return map;
    }
}
