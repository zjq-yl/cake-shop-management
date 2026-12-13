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

    @PostMapping("/orders/quote")
    public ApiResponse<?> quote(@Valid @RequestBody QuoteRequest request){return ApiResponse.success(orders.quote(request));}

    @PostMapping("/orders/{id}/pay")
    public ApiResponse<?> pay(@PathVariable long id,@Valid @RequestBody PaymentRequest request,Authentication auth){return ApiResponse.success(orders.pay(id,request,(AppUserPrincipal)auth.getPrincipal()));}

    @PostMapping("/orders/{id}/review")
    public ApiResponse<?> review(@PathVariable long id,@Valid @RequestBody ReviewRequest request,Authentication auth){return ApiResponse.success(orders.review(id,request,(AppUserPrincipal)auth.getPrincipal()));}

    @GetMapping({"/orders/{id}/timeline","/staff/orders/{id}/timeline","/admin/workspace/orders/{id}/timeline"})
    public ApiResponse<?> timeline(@PathVariable long id,Authentication auth){return ApiResponse.success(orders.timeline(id,(AppUserPrincipal)auth.getPrincipal()));}

    @PostMapping("/staff/orders/{id}/reject")
    public ApiResponse<?> reject(@PathVariable long id,@Valid @RequestBody CancelRequest request,Authentication auth){return ApiResponse.success(orders.cancel(id,request.reason(),(AppUserPrincipal)auth.getPrincipal(),false));}

    @PostMapping("/staff/orders/{id}/transfer")
    public ApiResponse<?> transfer(@PathVariable long id,@Valid @RequestBody TransferRequest request,Authentication auth){return ApiResponse.success(orders.transfer(id,request,(AppUserPrincipal)auth.getPrincipal()));}

    @PostMapping("/staff/orders/{id}/notes")
    public ApiResponse<?> notes(@PathVariable long id,@Valid @RequestBody CancelRequest request,Authentication auth){return ApiResponse.success(orders.addNote(id,request.reason(),(AppUserPrincipal)auth.getPrincipal()));}

    @PostMapping("/staff/pickup/check")
    public ApiResponse<?> checkPickup(@Valid @RequestBody PickupVerifyRequest request){return ApiResponse.success(orders.checkPickup(request.orderNo(),request.code()));}

    @PostMapping("/orders")
    public ApiResponse<?> create(@Valid @RequestBody CreateOrderRequest request, Authentication authentication) {
        return ApiResponse.success(orders.create(request, (AppUserPrincipal) authentication.getPrincipal()));
    }

    @GetMapping("/orders")
    public ApiResponse<?> customerOrders(Authentication authentication,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(orders.page(((AppUserPrincipal) authentication.getPrincipal()).id(),null,null,page,size));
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
    public ApiResponse<?> adminOrders(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return ApiResponse.success(orders.page(null,null,null,page,size)); }

    @GetMapping("/staff/orders")
    public ApiResponse<?> staffOrders(@RequestParam(required = false) LocalDate date,
                                      @RequestParam(required = false) String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(orders.page(null,date,status,page,size));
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
