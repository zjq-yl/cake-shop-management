package com.meiduo.cakeshop.booking;

import com.meiduo.cakeshop.common.AdminAuditService;
import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import static com.meiduo.cakeshop.booking.SlotService.*;

@RestController
public class SlotController {
    private final SlotService slots;
    private final AdminAuditService audit;
    public SlotController(SlotService slots, AdminAuditService audit) { this.slots = slots; this.audit = audit; }

    @GetMapping("/api/slots")
    public ApiResponse<?> publicSlots(@RequestParam LocalDate date) { return ApiResponse.success(slots.list(date, false)); }

    @GetMapping("/api/admin/slots")
    public ApiResponse<?> adminSlots(@RequestParam(required = false) LocalDate date) { return ApiResponse.success(slots.list(date, true)); }

    @PostMapping("/api/admin/slots")
    @Transactional
    public ApiResponse<?> create(@Valid @RequestBody SlotRequest request, Authentication authentication) {
        var slot = slots.create(request);
        audit.record((AppUserPrincipal) authentication.getPrincipal(), "slots", "CREATE", slot.id(), null, slot);
        return ApiResponse.success(slot);
    }

    @PutMapping("/api/admin/slots/{id}")
    @Transactional
    public ApiResponse<?> update(@PathVariable long id, @Valid @RequestBody SlotRequest request, Authentication authentication) {
        var before = slots.list(null, true).stream().filter(slot -> slot.id() == id).findFirst().orElse(null);
        var after = slots.update(id, request);
        audit.record((AppUserPrincipal) authentication.getPrincipal(), "slots", "UPDATE", id, before, after);
        return ApiResponse.success(after);
    }

    @PutMapping("/api/admin/booking-days/{date}/status")
    @Transactional
    public ApiResponse<?> updateDay(@PathVariable LocalDate date, @RequestBody BookingDayStatus request,
                                    Authentication authentication) {
        var before = slots.bookingDay(date);
        var after = slots.updateBookingDay(date, request.enabled());
        audit.record((AppUserPrincipal) authentication.getPrincipal(), "booking-days", "STATUS", null, before, after);
        return ApiResponse.success(after);
    }

    public record BookingDayStatus(boolean enabled) { }

    @GetMapping("/api/admin/booking-days/{date}")
    public ApiResponse<?> day(@PathVariable LocalDate date){return ApiResponse.success(slots.bookingDay(date));}

    @PostMapping("/api/admin/slots/copy")
    @Transactional
    public ApiResponse<?> copy(@Valid @RequestBody CopyRequest request,Authentication auth){
        var result=slots.copy(request.source(),request.targets());
        audit.record((AppUserPrincipal)auth.getPrincipal(),"slots","COPY",null,null,request);
        return ApiResponse.success(result);
    }
    public record CopyRequest(@jakarta.validation.constraints.NotNull LocalDate source,
                              @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(min=1,max=31) java.util.List<@jakarta.validation.constraints.NotNull LocalDate> targets){}
}
