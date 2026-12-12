package com.meiduo.cakeshop.orders;

import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

import static com.meiduo.cakeshop.orders.OrderModels.*;

@RestController
@RequestMapping("/api")
public class OrderController {
    private final OrderService orders;
    public OrderController(OrderService orders) { this.orders = orders; }

    @PostMapping("/orders")
    public ApiResponse<?> create(@Valid @RequestBody CreateOrderRequest request, Authentication authentication) {
        return ApiResponse.success(orders.create(request, (AppUserPrincipal) authentication.getPrincipal()));
    }

    @GetMapping("/orders")
    public ApiResponse<?> customerOrders(Authentication authentication) {
        return ApiResponse.success(orders.customerOrders((AppUserPrincipal) authentication.getPrincipal()));
    }

    @GetMapping("/orders/{id}")
    public ApiResponse<?> customerOrder(@PathVariable long id, Authentication authentication) {
        return ApiResponse.success(orders.customerOrder(id, (AppUserPrincipal) authentication.getPrincipal()));
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<?> cancel(@PathVariable long id, @Valid @RequestBody CancelRequest request,
                                 Authentication authentication) {
        return ApiResponse.success(orders.cancel(id, request.reason(), (AppUserPrincipal) authentication.getPrincipal(), true));
    }

    @GetMapping("/admin/workspace/orders")
    public ApiResponse<?> adminOrders() { return ApiResponse.success(orders.staffOrders(null, null)); }

    @GetMapping("/staff/orders")
    public ApiResponse<?> staffOrders(@RequestParam(required = false) LocalDate date,
                                      @RequestParam(required = false) String status) {
        return ApiResponse.success(orders.staffOrders(date, status));
    }

    @PostMapping("/staff/orders/{id}/accept")
    public ApiResponse<?> accept(@PathVariable long id, Authentication authentication) {
        return ApiResponse.success(orders.accept(id, (AppUserPrincipal) authentication.getPrincipal()));
    }

    @PostMapping("/staff/orders/{id}/ready")
    public ApiResponse<?> ready(@PathVariable long id, Authentication authentication) {
        return ApiResponse.success(orders.markReady(id, (AppUserPrincipal) authentication.getPrincipal()));
    }

    @PostMapping("/staff/pickup/confirm")
    public ApiResponse<?> confirmPickup(@Valid @RequestBody PickupVerifyRequest request, Authentication authentication) {
        return ApiResponse.success(orders.confirmPickup(request.orderNo(), request.code(), (AppUserPrincipal) authentication.getPrincipal()));
    }
}
