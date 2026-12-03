package com.foodspot.service;

import com.foodspot.dto.ReservationCreateRequest;
import com.foodspot.dto.ReservationStatusRequest;
import com.foodspot.dto.TableRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.ReservationRepository;
import com.foodspot.repository.TableRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.QuerySnapshot;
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

        if (req.getStatus() == ReservationStatus.CANCELLED && isCustomer) {
            if (res.getStatus() == ReservationStatus.COMPLETED || res.getStatus() == ReservationStatus.CHECKED_IN) {
                throw new BadRequestException("Cannot cancel a checked-in or completed reservation");
            }
        } else if (!isStaff && !user.isAdmin()) {
            throw new ForbiddenException("You do not have permission to update this reservation");
        }

        res.setStatus(req.getStatus());
        if (req.getRejectionReason() != null) {
            res.setRejectionReason(req.getRejectionReason());
        }
        if (req.getDate() != null && req.getTime() != null) {
            Restaurant r = restaurantService.getPublicById(res.getRestaurantId());
            validateReservationDateTime(r, req.getDate(), req.getTime());
            res.setDate(req.getDate());
            res.setTime(req.getTime());
        }
        if (req.getGuestCount() != null) {
            res.setGuestCount(req.getGuestCount());
        }
        res.setUpdatedAt(System.currentTimeMillis());
        reservationRepository.save(res);

        notificationService.notifyUser(res.getCustomerUid(),
                "Reservation " + req.getStatus().name(),
                "Your reservation " + res.getReservationCode() + " at " + res.getRestaurantName()
                        + " is now " + req.getStatus().name() + ".",
                "RESERVATION_" + req.getStatus().name(), res.getId());
        return res;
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
