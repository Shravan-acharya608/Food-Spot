package com.foodspot;

import com.foodspot.dto.InventoryTransactionRequest;
import com.foodspot.dto.ReservationCreateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.InventoryService;
import com.foodspot.service.NotificationService;
import com.foodspot.service.RestaurantService;
import com.foodspot.service.TableReservationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReservationAndInventoryServiceTest {

    @Mock private TableRepository tableRepository;
    @Mock private ReservationRepository reservationRepository;
    @Mock private RestaurantService restaurantService;
    @Mock private NotificationService notificationService;
    @Mock private PermissionGuard permissionGuard;
    @Mock private InventoryRepository inventoryRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private OrderRepository orderRepository;

    @Test
    void reservationRejectsHolidayAndExceededCapacity() {
        TableReservationService service = new TableReservationService(
                tableRepository, reservationRepository, restaurantService, notificationService, permissionGuard);

        UserProfile p = new UserProfile();
        p.setUid("cust_1");
        p.setFullName("Aarav");
        p.setRoles(List.of(UserRole.CUSTOMER));
        AuthenticatedUser user = new AuthenticatedUser(p, true);

        LocalDate tomorrow = LocalDate.now().plusDays(1);
        Restaurant r = new Restaurant();
        r.setId("rest_1");
        r.setName("Bistro");
        r.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        r.setActive(true);
        r.getOrderingOptions().setReservationsAvailable(true);
        r.setSpecialHolidayDates(List.of(tomorrow.toString()));

        when(restaurantService.getPublicById("rest_1")).thenReturn(r);

        ReservationCreateRequest holidayReq = new ReservationCreateRequest();
        holidayReq.setRestaurantId("rest_1");
        holidayReq.setDate(tomorrow.toString());
        holidayReq.setTime("19:00");
        holidayReq.setGuestCount(4);

        assertThrows(BadRequestException.class, () -> service.createReservation(user, holidayReq));

        r.setSpecialHolidayDates(List.of());
        RestaurantTable smallTbl = new RestaurantTable();
        smallTbl.setId("t1");
        smallTbl.setCapacity(2);
        smallTbl.setActive(true);
        when(tableRepository.findByRestaurantId("rest_1")).thenReturn(List.of(smallTbl));

        assertThrows(BadRequestException.class, () -> service.createReservation(user, holidayReq));
    }

    @Test
    void inventoryRejectsNegativeStockAndSkipsAlreadyDeductedOrder() {
        InventoryService service = new InventoryService(
                inventoryRepository, menuRepository, orderRepository, permissionGuard);

        UserProfile p = new UserProfile();
        p.setUid("owner_1");
        p.setRoles(List.of(UserRole.RESTAURANT_OWNER));
        AuthenticatedUser owner = new AuthenticatedUser(p, true);

        Ingredient ing = new Ingredient();
        ing.setId("ing_1");
        ing.setRestaurantId("rest_1");
        ing.setName("Cheese");
        ing.setCurrentStock(50.0);

        when(inventoryRepository.findIngredientById("ing_1")).thenReturn(Optional.of(ing));

        InventoryTransactionRequest req = new InventoryTransactionRequest();
        req.setRestaurantId("rest_1");
        req.setIngredientId("ing_1");
        req.setTransactionType(InventoryTransactionType.WASTAGE);
        req.setQuantityDelta(60.0);

        assertThrows(BadRequestException.class, () -> service.recordTransaction(owner, req));

        clearInvocations(inventoryRepository);
        Order alreadyDeducted = new Order();
        alreadyDeducted.setId("ord_done");
        alreadyDeducted.setRestaurantId("rest_1");
        alreadyDeducted.setInventoryDeducted(true);
        service.deductForConfirmedOrder(alreadyDeducted, "owner_1");
        verifyNoInteractions(inventoryRepository);
    }
}
