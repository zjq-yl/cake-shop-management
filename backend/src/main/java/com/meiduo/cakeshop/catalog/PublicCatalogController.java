package com.meiduo.cakeshop.catalog;

import com.meiduo.cakeshop.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.meiduo.cakeshop.catalog.CatalogModels.*;

@RestController
@RequestMapping("/api")
public class PublicCatalogController {
    private final CatalogService catalog;
    public PublicCatalogController(CatalogService catalog) { this.catalog = catalog; }

    @GetMapping("/categories")
    public ApiResponse<?> categories() { return ApiResponse.success(catalog.categories(false)); }

    @GetMapping("/cakes")
    public ApiResponse<?> cakes(@RequestParam(required = false) Long categoryId,
                                @RequestParam(required = false, name = "q") String query,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        return ApiResponse.success(catalog.cakes(categoryId, query, false, safePage, safeSize));
    }

    @GetMapping("/cakes/{id}")
    public ApiResponse<?> cake(@PathVariable long id) { return ApiResponse.success(catalog.cake(id, false)); }

    @GetMapping("/cakes/{id}/reviews")
    public ApiResponse<?> reviews(@PathVariable long id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(catalog.reviews(id,page,size));}
}
