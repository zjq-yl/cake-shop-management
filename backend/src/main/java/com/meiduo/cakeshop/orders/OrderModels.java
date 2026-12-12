package com.meiduo.cakeshop.orders;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class OrderModels {
    private OrderModels() { }

    public record CreateOrderRequest(@NotBlank @Size(max = 64) String requestNo,
                                     @NotNull Long cakeId,
                                     @NotNull Long slotId,
                                     @NotNull Long sizeOptionId,
                                     @NotBlank @Size(max = 40) String contact,
                                     @NotBlank @Pattern(regexp = "^1\\d{10}$") String phone,
                                     @Size(max = 20) String greeting,
                                     @Size(max = 200) String note) { }
    public record OrderOption(long optionId, String kind, String name, BigDecimal price) { }
    public record OrderView(String id, String orderNo, long cakeId, String cakeName, String image,
                            BigDecimal price, String status, LocalDate date, LocalTime startTime,
                            LocalTime endTime, String customer, String phone, String greeting,
                            String note, List<OrderOption> options, String pickupCode,
                            LocalDateTime createdAt, String maker) { }
    public record CancelRequest(@NotBlank @Size(max = 200) String reason) { }
    public record PickupVerifyRequest(@NotBlank @Size(max = 32) String orderNo,
                                      @NotBlank @Pattern(regexp = "^\\d{6}$") String code) { }
}
