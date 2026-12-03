package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.DeliveryStatusRequest;
import com.foodspot.model.DeliveryAssignment;
import com.foodspot.model.DeliveryAssignmentStatus;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.DeliveryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/delivery")
public class DeliveryController {

    private final DeliveryService deliveryService;
    private final PermissionGuard permissionGuard;

    public DeliveryController(DeliveryService deliveryService, PermissionGuard permissionGuard) {
        this.deliveryService = deliveryService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/assignments")
    public ApiResponse<List<DeliveryAssignment>> listAssignments() {
        return ApiResponse.ok(deliveryService.listMyAssignments(permissionGuard.currentUser()));
    }

    @GetMapping("/summary")
    public ApiResponse<Map<String, Object>> summary() {
        return ApiResponse.ok(deliveryService.getPartnerSummary(permissionGuard.currentUser()));
    }

    @PostMapping("/assignments/{assignmentId}/accept")
    public ApiResponse<DeliveryAssignment> accept(@PathVariable String assignmentId) {
        DeliveryStatusRequest req = new DeliveryStatusRequest();
        req.setStatus(DeliveryAssignmentStatus.ACCEPTED);
        return ApiResponse.ok("Delivery accepted",
                deliveryService.updateAssignmentStatus(permissionGuard.currentUser(), assignmentId, req));
    }

    @PostMapping("/assignments/{assignmentId}/status")
    public ApiResponse<DeliveryAssignment> updateStatus(
            @PathVariable String assignmentId,
            @Valid @RequestBody DeliveryStatusRequest req) {
        return ApiResponse.ok("Delivery updated",
                deliveryService.updateAssignmentStatus(permissionGuard.currentUser(), assignmentId, req));
    }
}
