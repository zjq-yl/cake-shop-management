package com.meiduo.cakeshop.catalog;

import com.meiduo.cakeshop.common.AdminAuditService;
import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.meiduo.cakeshop.catalog.CatalogModels.*;

@RestController
@RequestMapping("/api/admin")
public class AdminCatalogController {
    private final JdbcTemplate jdbc;
    private final CatalogService catalog;
    private final AdminAuditService audit;
    private final Path uploadDirectory;

    public AdminCatalogController(JdbcTemplate jdbc, CatalogService catalog, AdminAuditService audit,
                                   org.springframework.core.env.Environment environment) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.audit = audit;
        this.uploadDirectory = Path.of(environment.getProperty("app.upload-directory", "./uploads")).toAbsolutePath().normalize();
    }

    @GetMapping("/categories")
    public ApiResponse<?> categories() { return ApiResponse.success(catalog.categories(true)); }

    @PostMapping("/categories")
    @Transactional
    public ApiResponse<?> createCategory(@Valid @RequestBody CategoryRequest request, Authentication authentication) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO category (name, sort_no, enabled) VALUES (?, ?, ?)", new String[]{"id"});
            statement.setString(1, request.name().trim()); statement.setInt(2, request.sortNo()); statement.setBoolean(3, request.enabled());
            return statement;
        }, key);
        long id = key.getKey().longValue();
        var result = new CategoryView(id, request.name().trim(), request.sortNo(), request.enabled());
        audit.record(actor(authentication), "categories", "CREATE", id, null, result);
        return ApiResponse.success(result);
    }

    @PutMapping("/categories/{id}")
    @Transactional
    public ApiResponse<?> updateCategory(@PathVariable long id, @Valid @RequestBody CategoryRequest request,
                                         Authentication authentication) {
        var before = category(id);
        jdbc.update("UPDATE category SET name = ?, sort_no = ?, enabled = ? WHERE id = ?",
                request.name().trim(), request.sortNo(), request.enabled(), id);
        var after = category(id);
        audit.record(actor(authentication), "categories", "UPDATE", id, before, after);
        return ApiResponse.success(after);
    }

    @DeleteMapping("/categories/{id}")
    @Transactional
    public ApiResponse<?> deleteCategory(@PathVariable long id, Authentication authentication) {
        var before = category(id);
        Integer products = jdbc.queryForObject("SELECT COUNT(*) FROM cake WHERE category_id = ?", Integer.class, id);
        if (products != null && products > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Move or remove the category products first");
        jdbc.update("DELETE FROM category WHERE id = ?", id);
        audit.record(actor(authentication), "categories", "DELETE", id, before, null);
        return ApiResponse.success(Map.of("id", id, "deleted", true));
    }

    @GetMapping("/cakes")
    public ApiResponse<?> cakes(@RequestParam(required = false) Long categoryId,
                                @RequestParam(required = false, name = "q") String query,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(catalog.cakes(categoryId, query, true, Math.max(0, page), Math.min(100, Math.max(1, size))));
    }

    @PostMapping("/cakes")
    @Transactional
    public ApiResponse<?> createCake(@Valid @RequestBody CakeRequest request, Authentication authentication) {
        requireCategory(request.categoryId());
        if (request.active()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Create the cake as off sale, add an image and enabled size, then publish it");
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO cake (category_id, name, description, tags, sort_no, on_sale) VALUES (?, ?, ?, ?, ?, ?)", new String[]{"id"});
            bindCake(statement, request);
            return statement;
        }, key);
        long id = key.getKey().longValue();
        var after = catalog.cake(id, true);
        audit.record(actor(authentication), "cakes", "CREATE", id, null, after);
        return ApiResponse.success(after);
    }

    @PutMapping("/cakes/{id}")
    @Transactional
    public ApiResponse<?> updateCake(@PathVariable long id, @Valid @RequestBody CakeRequest request,
                                    Authentication authentication) {
        ensureCakeExists(id);
        var before = catalog.cake(id, true);
        requireCategory(request.categoryId());
        if (request.active()) requirePublishable(id);
        jdbc.update("UPDATE cake SET category_id = ?, name = ?, description = ?, tags = ?, sort_no = ?, on_sale = ? WHERE id = ?",
                request.categoryId(), request.name().trim(), request.description(), request.tags(), request.sortNo(), request.active(), id);
        var after = catalog.cake(id, true);
        audit.record(actor(authentication), "cakes", "UPDATE", id, before, after);
        return ApiResponse.success(after);
    }

    @PatchMapping("/cakes/{id}/status")
    @Transactional
    public ApiResponse<?> updateCakeStatus(@PathVariable long id, @RequestBody StatusRequest request,
                                           Authentication authentication) {
        ensureCakeExists(id);
        var before = catalog.cake(id, true);
        if (request.enabled()) requirePublishable(id);
        jdbc.update("UPDATE cake SET on_sale = ? WHERE id = ?", request.enabled(), id);
        var after = catalog.cake(id, true);
        audit.record(actor(authentication), "cakes", "STATUS", id, before, after);
        return ApiResponse.success(after);
    }

    @PutMapping("/cakes/{id}/options")
    @Transactional
    public ApiResponse<?> updateOptions(@PathVariable long id, @Valid @RequestBody OptionsRequest request,
                                        Authentication authentication) {
        ensureCakeExists(id);
        var before = catalog.options(id);
        ensureCakeExists(id);
        Set<String> kinds = Set.of("SIZE", "FLAVOR", "EXTRA");
        if (request.options().stream().anyMatch(option -> !kinds.contains(option.kind().toUpperCase()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Option kind must be SIZE, FLAVOR, or EXTRA");
        }
        if(request.options().stream().anyMatch(o->o.kind().equalsIgnoreCase("SIZE")&&o.enabled()&&o.price().signum()<=0))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"启用尺寸的价格必须大于零");
        boolean hasEnabledSize = request.options().stream().anyMatch(option -> option.kind().equalsIgnoreCase("SIZE") && option.enabled() && option.price().compareTo(BigDecimal.ZERO) > 0);
        if (!hasEnabledSize) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one enabled, priced size is required");
        Set<String> requested = request.options().stream().map(option -> option.kind().toUpperCase() + "\u0000" + option.name().trim()).collect(java.util.stream.Collectors.toSet());
        if (requested.size() != request.options().size()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Option names must be unique within each kind");
        var oldRows = jdbc.query("SELECT id, kind, name FROM cake_option WHERE cake_id = ?", (rs, row) -> new OptionKey(rs.getLong("id"), rs.getString("kind"), rs.getString("name")), id);
        for (var old : oldRows) {
            if (!requested.contains(old.kind().toUpperCase() + "\u0000" + old.name())) {
                jdbc.update("UPDATE cake_option SET enabled = 0 WHERE id = ?", old.id());
            }
        }
        for (var option : request.options()) {
            jdbc.update("""
                    INSERT INTO cake_option (cake_id, kind, name, price, enabled, sort_no)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE price = VALUES(price), enabled = VALUES(enabled), sort_no = VALUES(sort_no)
                    """, id, option.kind().toUpperCase(), option.name().trim(), option.price(), option.enabled(), option.sortNo());
        }
        jdbc.update("UPDATE cake SET updated_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        var after = catalog.options(id);
        audit.record(actor(authentication), "cake-options", "REPLACE", id, before, after);
        return ApiResponse.success(after);
    }

    @PostMapping(value = "/cakes/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ApiResponse<?> uploadImage(@PathVariable long id, @RequestParam("file") MultipartFile file,
                                      Authentication authentication) throws java.io.IOException {
        ensureCakeExists(id);
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image must be between 1 byte and 10 MB");
        if(jdbc.queryForObject("SELECT COUNT(*) FROM cake_image WHERE cake_id=?",Integer.class,id)>=10)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"每个商品最多保存10张图片");
        String extension = switch (String.valueOf(file.getContentType())) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only JPG, PNG, and WebP images are supported");
        };
        if (!matchesImageSignature(file.getBytes(), extension)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file content does not match its image type");
        }
        Files.createDirectories(uploadDirectory);
        String name = UUID.randomUUID() + extension;
        Path destination = uploadDirectory.resolve(name).normalize();
        if (!destination.startsWith(uploadDirectory)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid file name");
        file.transferTo(destination);
        Integer nextSort = jdbc.queryForObject("SELECT COALESCE(MAX(sort_no), -1) + 1 FROM cake_image WHERE cake_id = ?", Integer.class, id);
        String url = "/uploads/" + name;
        jdbc.update("INSERT INTO cake_image (cake_id, url, sort_no) VALUES (?, ?, ?)", id, url, nextSort);
        var view = new ImageView(jdbc.queryForObject("SELECT id FROM cake_image WHERE cake_id = ? AND url = ?", Long.class, id, url), url, nextSort);
        audit.record(actor(authentication), "cake-images", "UPLOAD", id, null, view);
        return ApiResponse.success(view);
    }

    @DeleteMapping("/cakes/{id}/images/{imageId}")
    @Transactional
    public ApiResponse<?> deleteImage(@PathVariable long id, @PathVariable long imageId, Authentication authentication) {
        ensureCakeExists(id);
        var image = jdbc.query("SELECT id, url, sort_no FROM cake_image WHERE id = ? AND cake_id = ?", (rs, row) -> new ImageView(rs.getLong("id"), rs.getString("url"), rs.getInt("sort_no")), imageId, id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found"));
        Integer imageCount = jdbc.queryForObject("SELECT COUNT(*) FROM cake_image WHERE cake_id = ?", Integer.class, id);
        Integer onSale = jdbc.queryForObject("SELECT on_sale FROM cake WHERE id = ?", Integer.class, id);
        if (imageCount != null && imageCount <= 1 && onSale != null && onSale == 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Add a replacement image or take the cake off sale first");
        }
        jdbc.update("DELETE FROM cake_image WHERE id = ?", imageId);
        audit.record(actor(authentication), "cake-images", "DELETE", id, image, null);
        return ApiResponse.success(Map.of("id", imageId, "deleted", true));
    }

    private CategoryView category(long id) {
        return jdbc.query("SELECT id, name, sort_no, enabled FROM category WHERE id = ?", (rs, row) -> new CategoryView(rs.getLong("id"), rs.getString("name"), rs.getInt("sort_no"), rs.getBoolean("enabled")), id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
    }

    private void requireCategory(long id) {
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM category WHERE id = ?", Integer.class, id);
        if (found == null || found == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category does not exist");
    }

    private void ensureCakeExists(long id) {
        var ids=jdbc.queryForList("SELECT id FROM cake WHERE id=? FOR UPDATE",Long.class,id);
        Integer found=ids.size();
        if (found == null || found == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cake not found");
    }

    private void requirePublishable(long id) {
        Integer images = jdbc.queryForObject("SELECT COUNT(*) FROM cake_image WHERE cake_id = ?", Integer.class, id);
        Integer sizes = jdbc.queryForObject("SELECT COUNT(*) FROM cake_option WHERE cake_id = ? AND kind = 'SIZE' AND enabled = 1 AND price > 0", Integer.class, id);
        if (images == null || images == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Add a product image before publishing");
        if (sizes == null || sizes == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Enable at least one priced size before publishing");
    }

    private void bindCake(java.sql.PreparedStatement statement, CakeRequest request) throws java.sql.SQLException {
        statement.setLong(1, request.categoryId()); statement.setString(2, request.name().trim());
        statement.setString(3, request.description()); statement.setString(4, request.tags());
        statement.setInt(5, request.sortNo()); statement.setBoolean(6, request.active());
    }

    private AppUserPrincipal actor(Authentication authentication) { return (AppUserPrincipal) authentication.getPrincipal(); }
    private boolean matchesImageSignature(byte[] bytes, String extension) {
        if (extension.equals(".jpg")) return bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
        if (extension.equals(".png")) return bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47;
        return extension.equals(".webp") && bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }
    public record StatusRequest(boolean enabled) { }
    public record ImageView(long id, String url, int sortNo) { }
    private record OptionKey(long id, String kind, String name) { }
}
