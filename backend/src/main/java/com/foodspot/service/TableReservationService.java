package com.foodspot.service;

import com.foodspot.dto.OrderArrivalRequest;
import com.foodspot.dto.ReservationCreateRequest;
import com.foodspot.dto.ReservationStatusRequest;
import com.foodspot.dto.TableRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.ReservationRepository;
import com.foodspot.repository.TableRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.QuerySnapshot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

@Service
public class TableReservationService {

    private final TableRepository tableRepository;
    private final ReservationRepository reservationRepository;
    private final RestaurantService restaurantService;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;
    private OrderRepository orderRepository;
    private OrderService orderService;

    public TableReservationService(
            TableRepository tableRepository,
            ReservationRepository reservationRepository,
            RestaurantService restaurantService,
            NotificationService notificationService,
            PermissionGuard permissionGuard) {
        this.tableRepository = tableRepository;
        this.reservationRepository = reservationRepository;
        this.restaurantService = restaurantService;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
    }

    @Autowired(required = false)
    public void setOrderDependencies(OrderRepository orderRepository, OrderService orderService) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
    }

    public List<RestaurantTable> listTables(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        return tableRepository.findByRestaurantId(restaurantId);
    }

    public RestaurantTable createTable(AuthenticatedUser user, String restaurantId, TableRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        boolean dup = tableRepository.findByRestaurantId(restaurantId).stream()
                .anyMatch(t -> t.getTableNumber().equalsIgnoreCase(req.getTableNumber().trim()));
        if (dup) {
            throw new ConflictException("TABLE_EXISTS", "Table number already exists");
        }
        RestaurantTable table = new RestaurantTable();
        table.setId(IdGenerator.shortId("tbl"));
        table.setRestaurantId(restaurantId);
        applyTable(table, req);
        return tableRepository.save(restaurantId, table);
    }

    public RestaurantTable updateTable(AuthenticatedUser user, String restaurantId, String tableId, TableRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        RestaurantTable table = tableRepository.findById(restaurantId, tableId)
                .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
        applyTable(table, req);
        return tableRepository.save(restaurantId, table);
    }

    public void deleteTable(AuthenticatedUser user, String restaurantId, String tableId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        tableRepository.findById(restaurantId, tableId)
                .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
        tableRepository.delete(restaurantId, tableId);
    }

    public Map<String, Object> checkAvailability(String restaurantId, String dateStr, String timeStr, int guestCount) {
        Restaurant restaurant = restaurantService.getPublicById(restaurantId);
        if (!restaurant.getOrderingOptions().isReservationsAvailable()) {
            return Map.of(
                    "available", false,
                    "availableTableCount", 0,
                    "totalFittingTables", 0,
                    "availableSections", List.of(),
                    "reason", "Table reservations are disabled for this restaurant"
            );
        }
        try {
            validateReservationDateTime(restaurant, dateStr, timeStr);
        } catch (BadRequestException ex) {
            return Map.of(
                    "available", false,
                    "availableTableCount", 0,
                    "totalFittingTables", 0,
                    "availableSections", List.of(),
                    "reason", ex.getMessage()
            );
        }

        List<RestaurantTable> eligibleTables = tableRepository.findByRestaurantId(restaurant.getId()).stream()
                .filter(RestaurantTable::isActive)
                .filter(t -> t.getStatus() != TableStatus.UNAVAILABLE)
                .filter(t -> t.getCapacity() >= guestCount)
                .sorted(Comparator.comparingInt(RestaurantTable::getCapacity))
                .toList();

        if (eligibleTables.isEmpty()) {
            return Map.of(
                    "available", false,
                    "availableTableCount", 0,
                    "totalFittingTables", 0,
                    "availableSections", List.of(),
                    "reason", "No tables fit " + guestCount + " guests"
            );
        }

        Set<String> bookedTableIds = new HashSet<>();
        for (Reservation r : reservationRepository.findByRestaurantId(restaurantId)) {
            if (dateStr.equals(r.getDate()) && timeStr.equals(r.getTime())
                    && (r.getStatus() == ReservationStatus.PENDING
                    || r.getStatus() == ReservationStatus.CONFIRMED
                    || r.getStatus() == ReservationStatus.CHECKED_IN)) {
                bookedTableIds.add(r.getTableId());
            }
        }

        List<RestaurantTable> openTables = eligibleTables.stream()
                .filter(t -> !bookedTableIds.contains(t.getId()))
                .toList();

        List<String> sections = openTables.stream()
                .map(RestaurantTable::getSection)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("available", !openTables.isEmpty());
        result.put("availableTableCount", openTables.size());
        result.put("totalFittingTables", eligibleTables.size());
        result.put("availableSections", sections);
        result.put("reason", openTables.isEmpty()
                ? "All matching tables are already booked for " + dateStr + " at " + timeStr
                : openTables.size() + " table(s) available for " + guestCount + " guests");
        return result;
    }

    public Reservation createReservation(AuthenticatedUser user, ReservationCreateRequest req) {
        Restaurant restaurant = restaurantService.getPublicById(req.getRestaurantId());
        if (!restaurant.getOrderingOptions().isReservationsAvailable()) {
            throw new BadRequestException("RESERVATIONS_UNAVAILABLE", "Table reservations are disabled for this restaurant");
        }

        validateReservationDateTime(restaurant, req.getDate(), req.getTime());

        List<RestaurantTable> eligibleTables = tableRepository.findByRestaurantId(restaurant.getId()).stream()
                .filter(RestaurantTable::isActive)
                .filter(t -> t.getStatus() != TableStatus.UNAVAILABLE)
                .filter(t -> t.getCapacity() >= req.getGuestCount())
                .sorted(Comparator.comparingInt(RestaurantTable::getCapacity))
                .toList();

        if (eligibleTables.isEmpty()) {
            throw new BadRequestException("CAPACITY_EXCEEDED", "No available table fits " + req.getGuestCount() + " guests");
        }

        // Concurrency-safe Firestore transaction to assign an unbooked table
        Reservation created = reservationRepository.runInTransaction(tx -> {
            QuerySnapshot existingSnap = tx.get(
                    reservationRepository.db().collection(ReservationRepository.COLLECTION)
                            .whereEqualTo("restaurantId", restaurant.getId())
                            .whereEqualTo("date", req.getDate())
            ).get();

            Set<String> bookedTableIds = new HashSet<>();
            for (var doc : existingSnap.getDocuments()) {
                Reservation r = doc.toObject(Reservation.class);
                if (r != null && req.getTime().equals(r.getTime())
                        && (r.getStatus() == ReservationStatus.PENDING
                        || r.getStatus() == ReservationStatus.CONFIRMED
                        || r.getStatus() == ReservationStatus.CHECKED_IN)) {
                    bookedTableIds.add(r.getTableId());
                }
            }

            RestaurantTable chosen = eligibleTables.stream()
                    .filter(t -> !bookedTableIds.contains(t.getId()))
                    .findFirst()
                    .orElseThrow(() -> new ConflictException("SLOT_UNAVAILABLE",
                            "All matching tables are already booked for " + req.getDate() + " at " + req.getTime()));

            long now = System.currentTimeMillis();
            Reservation res = new Reservation();
            res.setId(IdGenerator.shortId("res"));
            res.setReservationCode(IdGenerator.reservationCode());
            res.setCustomerUid(user.getUid());
            res.setCustomerName(user.getFullName());
            res.setCustomerPhone(user.getProfile().getPhone());
            res.setRestaurantId(restaurant.getId());
            res.setRestaurantName(restaurant.getName());
            res.setTableId(chosen.getId());
            res.setTableNumber(chosen.getTableNumber());
            res.setGuestCount(req.getGuestCount());
            res.setDate(req.getDate());
            res.setTime(req.getTime());
            res.setSeatingPreference(req.getSeatingPreference());
            res.setSpecialRequests(req.getSpecialRequests());
            res.setStatus(ReservationStatus.PENDING);
            res.setCreatedAt(now);
            res.setUpdatedAt(now);

            DocumentReference ref = reservationRepository.db().collection(ReservationRepository.COLLECTION).document(res.getId());
            tx.set(ref, res);
            return res;
        });

        notificationService.notifyUser(user.getUid(), "Reservation Requested",
                "Reservation " + created.getReservationCode() + " at " + restaurant.getName()
                        + " for " + created.getDate() + " " + created.getTime() + " is pending confirmation.",
                "RESERVATION_CREATED", created.getId());
        notificationService.notifyUser(restaurant.getOwnerUid(), "New Reservation Request",
                created.getGuestCount() + " guests on " + created.getDate() + " at " + created.getTime(),
                "NEW_RESERVATION", created.getId());

        return created;
    }

    public List<Reservation> listCustomerReservations(String uid) {
        return reservationRepository.findByCustomerUid(uid);
    }

    public List<Reservation> listRestaurantReservations(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESERVATIONS);
        return reservationRepository.findByRestaurantId(restaurantId);
    }

    public Reservation updateReservationStatus(AuthenticatedUser user, String reservationId, ReservationStatusRequest req) {
        Reservation res = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

        boolean isCustomer = user.getUid().equals(res.getCustomerUid());
        boolean isStaff = permissionGuard.hasRestaurantAccess(user, res.getRestaurantId(), StaffPermission.MANAGE_RESERVATIONS);
        boolean isCustomerModification = isCustomer
                && (req.getStatus() == res.getStatus() || req.getStatus() == ReservationStatus.PENDING || req.getStatus() == ReservationStatus.CONFIRMED)
                && (req.getDate() != null || req.getTime() != null || req.getGuestCount() != null
                || req.getSeatingPreference() != null || req.getSpecialRequests() != null);

        if (req.getStatus() == ReservationStatus.CANCELLED && isCustomer) {
            if (res.getStatus() == ReservationStatus.COMPLETED || res.getStatus() == ReservationStatus.CHECKED_IN) {
                throw new BadRequestException("Cannot cancel a checked-in or completed reservation");
            }
        } else if (isCustomerModification) {
            if (res.getStatus() != ReservationStatus.PENDING && res.getStatus() != ReservationStatus.CONFIRMED) {
                throw new BadRequestException("Only pending or confirmed reservations can be modified");
            }
        } else if (!isStaff && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to update this reservation");
        }

        if (req.getTableId() != null && !req.getTableId().isBlank() && (isStaff || user.isAdmin())) {
            RestaurantTable tbl = tableRepository.findById(res.getRestaurantId(), req.getTableId().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Selected table not found"));
            res.setTableId(tbl.getId());
            res.setTableNumber(tbl.getTableNumber());
        }

        boolean slotChanged = (req.getDate() != null && !req.getDate().equals(res.getDate()))
                || (req.getTime() != null && !req.getTime().equals(res.getTime()))
                || (req.getGuestCount() != null && !req.getGuestCount().equals(res.getGuestCount()));

        if (slotChanged) {
            String targetDate = req.getDate() != null ? req.getDate() : res.getDate();
            String targetTime = req.getTime() != null ? req.getTime() : res.getTime();
            int targetGuests = req.getGuestCount() != null ? req.getGuestCount() : res.getGuestCount();
            Restaurant r = restaurantService.getPublicById(res.getRestaurantId());
            validateReservationDateTime(r, targetDate, targetTime);

            List<RestaurantTable> eligibleTables = tableRepository.findByRestaurantId(res.getRestaurantId()).stream()
                    .filter(RestaurantTable::isActive)
                    .filter(t -> t.getStatus() != TableStatus.UNAVAILABLE)
                    .filter(t -> t.getCapacity() >= targetGuests)
                    .sorted(Comparator.comparingInt(RestaurantTable::getCapacity))
                    .toList();
            if (eligibleTables.isEmpty()) {
                throw new BadRequestException("CAPACITY_EXCEEDED", "No available table fits " + targetGuests + " guests");
            }

            Set<String> bookedTableIds = new HashSet<>();
            for (Reservation other : reservationRepository.findByRestaurantId(res.getRestaurantId())) {
                if (!other.getId().equals(res.getId())
                        && targetDate.equals(other.getDate()) && targetTime.equals(other.getTime())
                        && (other.getStatus() == ReservationStatus.PENDING
                        || other.getStatus() == ReservationStatus.CONFIRMED
                        || other.getStatus() == ReservationStatus.CHECKED_IN)) {
                    bookedTableIds.add(other.getTableId());
                }
            }
            RestaurantTable chosen = eligibleTables.stream()
                    .filter(t -> !bookedTableIds.contains(t.getId()))
                    .findFirst()
                    .orElseThrow(() -> new ConflictException("SLOT_UNAVAILABLE",
                            "All matching tables are booked for " + targetDate + " at " + targetTime));

            res.setDate(targetDate);
            res.setTime(targetTime);
            res.setGuestCount(targetGuests);
            res.setTableId(chosen.getId());
            res.setTableNumber(chosen.getTableNumber());
        }

        if (req.getSeatingPreference() != null) {
            res.setSeatingPreference(req.getSeatingPreference());
        }
        if (req.getSpecialRequests() != null) {
            res.setSpecialRequests(req.getSpecialRequests());
        }
        if (req.getRejectionReason() != null) {
            res.setRejectionReason(req.getRejectionReason());
        }

        res.setStatus(req.getStatus());
        res.setUpdatedAt(System.currentTimeMillis());
        reservationRepository.save(res);

        // IMPORTANT (Module 4): Never cancel linked paid food orders when a reservation expires (NO_SHOW) or is cancelled.
        // Reservations and food orders remain separate, linkable records.

        notificationService.notifyUser(res.getCustomerUid(),
                "Reservation " + res.getStatus().name(),
                "Your reservation " + res.getReservationCode() + " at " + res.getRestaurantName()
                        + " is now " + res.getStatus().name() + ".",
                "RESERVATION_" + res.getStatus().name(), res.getId());
        return res;
    }

    public Map<String, Object> checkInAndLinkOrder(
            AuthenticatedUser staff,
            String reservationId,
            String tableId,
            String orderId) {
        Reservation res = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));
        permissionGuard.requireRestaurantAccess(staff, res.getRestaurantId(), StaffPermission.MANAGE_RESERVATIONS);

        if (res.getStatus() == ReservationStatus.CANCELLED || res.getStatus() == ReservationStatus.REJECTED) {
            throw new BadRequestException("RESERVATION_INACTIVE", "Cannot check in a cancelled or rejected reservation");
        }

        String assignedTableId = (tableId != null && !tableId.isBlank()) ? tableId.trim() : res.getTableId();
        if (assignedTableId != null && !assignedTableId.isBlank()) {
            RestaurantTable tbl = tableRepository.findById(res.getRestaurantId(), assignedTableId)
                    .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
            res.setTableId(tbl.getId());
            res.setTableNumber(tbl.getTableNumber());
            tbl.setStatus(TableStatus.OCCUPIED);
            tableRepository.save(res.getRestaurantId(), tbl);
        }

        res.setStatus(ReservationStatus.CHECKED_IN);
        res.setUpdatedAt(System.currentTimeMillis());
        reservationRepository.save(res);

        Order linkedOrder = null;
        if (orderId != null && !orderId.isBlank() && orderService != null) {
            OrderArrivalRequest arrivalReq = new OrderArrivalRequest();
            arrivalReq.setTableId(res.getTableId());
            arrivalReq.setTableNumber(res.getTableNumber());
            arrivalReq.setReservationId(res.getId());
            arrivalReq.setRequestServing(true);
            Map<String, Object> arrivalRes = orderService.confirmArrivalAndAssignTable(staff, orderId.trim(), arrivalReq);
            linkedOrder = (Order) arrivalRes.get("order");
        } else if (orderRepository != null) {
            // Auto-link any advance order linked to this reservation
            for (Order o : orderRepository.findByRestaurantId(res.getRestaurantId())) {
                if (res.getId().equals(o.getLinkedReservationId()) && !o.getStatus().isTerminal() && orderService != null) {
                    OrderArrivalRequest arrivalReq = new OrderArrivalRequest();
                    arrivalReq.setTableId(res.getTableId());
                    arrivalReq.setTableNumber(res.getTableNumber());
                    arrivalReq.setReservationId(res.getId());
                    arrivalReq.setRequestServing(true);
                    Map<String, Object> arrivalRes = orderService.confirmArrivalAndAssignTable(staff, o.getId(), arrivalReq);
                    linkedOrder = (Order) arrivalRes.get("order");
                    break;
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reservation", res);
        if (linkedOrder != null) {
            out.put("linkedOrder", linkedOrder);
        }
        return out;
    }

    private void validateReservationDateTime(Restaurant restaurant, String dateStr, String timeStr) {
        LocalDate date;
        LocalTime time;
        try {
            date = LocalDate.parse(dateStr);
            time = LocalTime.parse(timeStr);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid reservation date or time format");
        }
        if (date.isBefore(LocalDate.now())) {
            throw new BadRequestException("Reservation date cannot be in the past");
        }
        if (restaurant.getSpecialHolidayDates() != null && restaurant.getSpecialHolidayDates().contains(dateStr)) {
            throw new BadRequestException("HOLIDAY", "Restaurant is closed on " + dateStr);
        }
        DayOfWeek dow = date.getDayOfWeek();
        if (restaurant.getWeeklyHolidays() != null && restaurant.getWeeklyHolidays().stream()
                .anyMatch(h -> h.equalsIgnoreCase(dow.name()))) {
            throw new BadRequestException("HOLIDAY", "Restaurant has a weekly holiday on " + dow.name());
        }
        Map<String, Restaurant.OpeningHoursWindow> hours = restaurant.getOpeningHours();
        if (hours != null && !hours.isEmpty()) {
            Restaurant.OpeningHoursWindow win = hours.get(dow.name());
            if (win != null) {
                if (!win.isOpen()) {
                    throw new BadRequestException("OUTSIDE_HOURS", "Restaurant is closed on " + dow.name());
                }
                LocalTime open = LocalTime.parse(win.getOpenTime());
                LocalTime close = LocalTime.parse(win.getCloseTime());
                if (time.isBefore(open) || time.isAfter(close)) {
                    throw new BadRequestException("OUTSIDE_HOURS",
                            "Please select a time between " + win.getOpenTime() + " and " + win.getCloseTime());
                }
            }
        }
    }

    private void applyTable(RestaurantTable table, TableRequest req) {
        table.setTableNumber(req.getTableNumber().trim());
        table.setCapacity(req.getCapacity());
        table.setSection(req.getSection());
        table.setStatus(req.getStatus());
        table.setActive(req.isActive());
    }
}
