package com.meiduo.cakeshop.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public final class CatalogModels {
    private CatalogModels() { }

    public record CategoryView(long id, String name, int sortNo, boolean enabled) { }
    public record OptionView(long id, String kind, String name, BigDecimal price, boolean enabled, int sortNo) { }
    public record CakeView(long id, long categoryId, String category, String name, String description,
                           List<String> tags, String image, BigDecimal price, boolean active,
                           List<OptionView> variants, List<OptionView> options, List<String> images, int sortNo) { }
    public record Page<T>(List<T> items, long total, int page, int size) { }
    public record CategoryRequest(@NotBlank @Size(max = 40) String name, int sortNo, boolean enabled) { }
    public record CakeRequest(@NotNull Long categoryId, @NotBlank @Size(max = 80) String name,
                              @Size(max = 5000) String description, @Size(max = 200) String tags,
                              int sortNo, boolean active) { }
    public record OptionRequest(@NotBlank String kind, @NotBlank @Size(max = 40) String name,
                                @NotNull @DecimalMin("0.00") BigDecimal price,
                                boolean enabled, int sortNo) { }
    public record OptionsRequest(@NotEmpty List<@Valid OptionRequest> options) { }
}
