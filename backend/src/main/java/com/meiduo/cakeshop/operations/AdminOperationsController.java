package com.meiduo.cakeshop.operations;

import com.meiduo.cakeshop.common.AdminAuditService;
import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
public class AdminOperationsController {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final AdminAuditService audit;
    private final SecureRandom random = new SecureRandom();

    public AdminOperationsController(JdbcTemplate jdbc, PasswordEncoder passwordEncoder,
                                     AdminAuditService audit) {
        this.jdbc = jdbc; this.passwordEncoder = passwordEncoder; this.audit = audit;
    }

    @GetMapping("/notices")
    public ApiResponse<?> publicNotices() {
        return ApiResponse.success(jdbc.query("""
                SELECT id, title, content, start_at, end_at, pinned, published, updated_at
                FROM notice WHERE published = 1 AND start_at <= CURRENT_TIMESTAMP AND end_at > CURRENT_TIMESTAMP
                ORDER BY pinned DESC, start_at DESC, id DESC
                """, this::noticeRow));
    }

    @GetMapping("/notices/{id}")
    public ApiResponse<?> publicNotice(@PathVariable long id) {
        var item = jdbc.query("""
                SELECT id, title, content, start_at, end_at, pinned, published, updated_at FROM notice
                WHERE id = ? AND published = 1 AND start_at <= CURRENT_TIMESTAMP AND end_at > CURRENT_TIMESTAMP
                """, this::noticeRow, id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Notice not found"));
        return ApiResponse.success(item);
    }

    @GetMapping("/admin/notices")
    public ApiResponse<?> adminNotices() {
        return ApiResponse.success(jdbc.query("SELECT id, title, content, start_at, end_at, pinned, published, updated_at FROM notice ORDER BY updated_at DESC, id DESC", this::noticeRow));
    }

    @PostMapping("/admin/notices")
    @Transactional
    public ApiResponse<?> createNotice(@Valid @RequestBody NoticeRequest request, Authentication authentication) {
        validateNotice(request);
        long actorId = principal(authentication).id();
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("INSERT INTO notice (title, content, start_at, end_at, pinned, published, author_id) VALUES (?, ?, ?, ?, ?, ?, ?)", new String[]{"id"});
            bindNotice(ps, request, actorId); return ps;
        }, key);
        long id = key.getKey().longValue();
        var after = notice(id);
        audit.record(principal(authentication), "notices", "CREATE", id, null, after);
        return ApiResponse.success(after);
    }

    @PutMapping("/admin/notices/{id}")
    @Transactional
    public ApiResponse<?> updateNotice(@PathVariable long id, @Valid @RequestBody NoticeRequest request,
                                       Authentication authentication) {
        validateNotice(request);
        var before = notice(id);
        jdbc.update("UPDATE notice SET title = ?, content = ?, start_at = ?, end_at = ?, pinned = ?, published = ? WHERE id = ?",
                request.title().trim(), request.content().trim(), request.startAt(), request.endAt(), request.pinned(), request.published(), id);
        var after = notice(id);
        audit.record(principal(authentication), "notices", "UPDATE", id, before, after);
        return ApiResponse.success(after);
    }

    @DeleteMapping("/admin/notices/{id}")
    @Transactional
    public ApiResponse<?> deleteNotice(@PathVariable long id, Authentication authentication) {
        var before = notice(id);
        jdbc.update("DELETE FROM notice WHERE id = ?", id);
        audit.record(principal(authentication), "notices", "DELETE", id, before, null);
        return ApiResponse.success(Map.of("id", id, "deleted", true));
    }

    @GetMapping("/admin/accounts")
    public ApiResponse<?> accounts(@RequestParam(required = false) String role,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(page, 0), safeSize = Math.min(100, Math.max(size, 1));
        String filter = role == null || role.isBlank() ? "" : " WHERE role = ?";
        Object[] countArgs = filter.isEmpty() ? new Object[0] : new Object[]{role.toUpperCase()};
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM app_user" + filter, Long.class, countArgs);
        String sql = "SELECT id, phone, nickname, role, enabled, created_at FROM app_user" + filter + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        var args = new java.util.ArrayList<Object>(List.of(countArgs)); args.add(safeSize); args.add((long) safePage * safeSize);
        return ApiResponse.success(new Page<>(jdbc.query(sql, (rs, row) -> new AccountView(rs.getLong("id"), rs.getString("phone"), rs.getString("nickname"), rs.getString("role"), rs.getBoolean("enabled"), rs.getTimestamp("created_at").toLocalDateTime()), args.toArray()), total, safePage, safeSize));
    }

    @PostMapping("/admin/accounts")
    @Transactional
    public ApiResponse<?> createStaff(@Valid @RequestBody StaffRequest request, Authentication authentication) {
        String temporaryPassword = randomPassword();
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("INSERT INTO app_user (phone, password_hash, nickname, role, enabled) VALUES (?, ?, ?, 'STAFF', ?)", new String[]{"id"});
            ps.setString(1, request.phone()); ps.setString(2, passwordEncoder.encode(temporaryPassword)); ps.setString(3, request.nickname().trim()); ps.setBoolean(4, request.enabled()); return ps;
        }, key);
        long id = key.getKey().longValue();
        var account = account(id);
        audit.record(principal(authentication), "accounts", "CREATE_STAFF", id, null, account);
        return ApiResponse.success(new StaffCreated(account, temporaryPassword));
    }

    @PatchMapping("/admin/accounts/{id}/status")
    @Transactional
    public ApiResponse<?> setAccountStatus(@PathVariable long id, @Valid @RequestBody AccountStatusRequest request,
                                           Authentication authentication) {
        var actor = principal(authentication);
        if (actor.id() == id) throw new ResponseStatusException(CONFLICT, "You cannot disable your own account");
        jdbc.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE",Long.class,id);
        var before = account(id);
        if (before.role().equals("ADMIN")) throw new ResponseStatusException(CONFLICT, "Administrator accounts cannot be changed here");
        if (!request.enabled()) {
            Integer activeOrders = jdbc.queryForObject("SELECT COUNT(*) FROM cake_order WHERE maker_id = ? AND status = 'IN_PROGRESS'", Integer.class, id);
            if (activeOrders != null && activeOrders > 0) throw new ResponseStatusException(CONFLICT, "Transfer active production orders before disabling this staff account");
        }
        jdbc.update("UPDATE app_user SET enabled = ?, session_version = session_version + 1 WHERE id = ?", request.enabled(), id);
        var after = account(id);
        audit.record(actor, "accounts", "STATUS", id, before, after, request.reason().trim());
        return ApiResponse.success(after);
    }

    @GetMapping("/admin/orders")
    public ApiResponse<?> orders(@RequestParam(required = false) LocalDate date,
                                 @RequestParam(required = false) String status,
                                 @RequestParam(required = false, name = "q") String query,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(page, 0), safeSize = Math.min(100, Math.max(size, 1));
        var filter = new StringBuilder(" WHERE 1 = 1 "); var args = new java.util.ArrayList<Object>();
        if (date != null) { filter.append(" AND pickup_date = ?"); args.add(date); }
        if (status != null && !status.isBlank()) { filter.append(" AND status = ?"); args.add(status); }
        if (query != null && !query.isBlank()) { filter.append(" AND (order_no LIKE ? OR cake_name LIKE ? OR contact LIKE ? OR phone LIKE ?)"); for (int i = 0; i < 4; i++) args.add("%" + query.trim() + "%"); }
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM cake_order" + filter, Long.class, args.toArray());
        args.add(safeSize); args.add((long) safePage * safeSize);
        var list = jdbc.query("SELECT id, order_no, cake_name, amount, status, pickup_date, start_time, end_time, contact, phone, created_at FROM cake_order" + filter + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, row) -> new AdminOrderView(rs.getLong("id"), rs.getString("order_no"), rs.getString("cake_name"), rs.getBigDecimal("amount"), rs.getString("status"), rs.getDate("pickup_date").toLocalDate(), rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(), rs.getString("contact"), rs.getString("phone"), rs.getTimestamp("created_at").toLocalDateTime()), args.toArray());
        return ApiResponse.success(new Page<>(list, total, safePage, safeSize));
    }

    @GetMapping("/admin/orders/{id}")
    public ApiResponse<?> orderDetail(@PathVariable long id) {
        var detail = jdbc.query("""
                SELECT o.id, o.order_no, o.customer_id, customer.nickname AS customer, o.cake_id, o.cake_name,
                       o.cover_url, o.category_id, c.name AS category, o.amount, o.status, o.pay_status,
                       o.pickup_date, o.start_time, o.end_time, o.contact, o.phone, o.greeting, o.note,
                       o.maker_id, maker.nickname AS maker, o.created_at, o.started_at, o.ready_at,
                       o.completed_at, o.cancel_reason
                FROM cake_order o JOIN app_user customer ON customer.id = o.customer_id
                JOIN category c ON c.id = o.category_id LEFT JOIN app_user maker ON maker.id = o.maker_id
                WHERE o.id = ?
                """, (rs, row) -> {
            var result = new java.util.LinkedHashMap<String, Object>();
            for (String column : List.of("id", "order_no", "customer_id", "customer", "cake_id", "cake_name", "cover_url", "category_id", "category", "amount", "status", "pay_status", "pickup_date", "start_time", "end_time", "contact", "phone", "greeting", "note", "maker_id", "maker", "created_at", "started_at", "ready_at", "completed_at", "cancel_reason")) result.put(column, rs.getObject(column));
            return result;
        }, id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
        detail.put("options", jdbc.queryForList("SELECT kind, name, price FROM order_option WHERE order_id = ? ORDER BY id", id));
        detail.put("events", jdbc.queryForList("SELECT e.action, e.from_status, e.to_status, e.remark, e.created_at, u.nickname AS actor FROM order_event e LEFT JOIN app_user u ON u.id = e.actor_id WHERE e.order_id = ? ORDER BY e.created_at, e.id", id));
        detail.put("payments", jdbc.queryForList("SELECT trade_no, action, amount, result, created_at FROM payment_record WHERE order_id = ? ORDER BY created_at, id", id));
        return ApiResponse.success(detail);
    }

    @GetMapping("/admin/reports/summary")
    public ApiResponse<?> summary(@RequestParam(required = false) LocalDate date) {
        LocalDate day = date == null ? LocalDate.now() : date;
        return ApiResponse.success(jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM cake_order WHERE DATE(created_at)=DATE(?)) AS order_count,
                       COALESCE(SUM(status = 'PENDING_ACCEPT'), 0) AS pending_count,
                       COALESCE(SUM(status = 'IN_PROGRESS'), 0) AS making_count,
                       COALESCE(SUM(status = 'READY_FOR_PICKUP'), 0) AS ready_count,
                       COALESCE(SUM(status = 'COMPLETED'), 0) AS completed_count,
                       (SELECT COALESCE(SUM(amount), 0) FROM cake_order WHERE status = 'COMPLETED' AND completed_at >= ? AND completed_at < ?) AS sales_amount
                FROM cake_order WHERE pickup_date = ?
                """, (rs, row) -> new Summary(day, rs.getLong("order_count"), rs.getLong("pending_count"), rs.getLong("making_count"), rs.getLong("ready_count"), rs.getLong("completed_count"), rs.getBigDecimal("sales_amount")), day, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), day));
    }

    @GetMapping("/admin/reports/sales")
    public ApiResponse<?> sales(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(366))) throw new ResponseStatusException(BAD_REQUEST, "Date range must be ordered and no longer than 367 days");
        return ApiResponse.success(jdbc.query("""
                SELECT DATE(completed_at) AS sales_date, COUNT(*) AS completed_orders, COALESCE(SUM(amount), 0) AS sales_amount
                FROM cake_order WHERE status = 'COMPLETED' AND completed_at >= ? AND completed_at < ?
                GROUP BY DATE(completed_at) ORDER BY sales_date
                """, (rs, row) -> new SalesDay(rs.getDate("sales_date").toLocalDate(), rs.getLong("completed_orders"), rs.getBigDecimal("sales_amount")), from.atStartOfDay(), to.plusDays(1).atStartOfDay()));
    }

    @GetMapping("/admin/logs")
    public ApiResponse<?> logs(@RequestParam(required = false) String module,
                               @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page), safeSize = Math.min(100, Math.max(size, 1));
        var where = new StringBuilder(" WHERE 1=1 "); var args = new java.util.ArrayList<Object>();
        if (module != null && !module.isBlank()) { where.append(" AND l.module = ?"); args.add(module); }
        if (from != null) { where.append(" AND l.created_at >= ?"); args.add(from.atStartOfDay()); }
        if (to != null) { where.append(" AND l.created_at < ?"); args.add(to.plusDays(1).atStartOfDay()); }
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM admin_log l" + where, Long.class, args.toArray());
        args.add(safeSize); args.add((long) safePage * safeSize);
        var items = jdbc.query("SELECT l.id, l.actor_id, u.nickname AS actor, l.module, l.action, l.target_id, l.before_data, l.after_data, l.result, l.reason, l.created_at FROM admin_log l JOIN app_user u ON u.id = l.actor_id" + where + " ORDER BY l.created_at DESC, l.id DESC LIMIT ? OFFSET ?",
                (rs, row) -> new AdminLog(rs.getLong("id"), rs.getLong("actor_id"), rs.getString("actor"), rs.getString("module"), rs.getString("action"), rs.getObject("target_id", Long.class), rs.getString("before_data"), rs.getString("after_data"), rs.getString("result"), rs.getString("reason"), rs.getTimestamp("created_at").toLocalDateTime()), args.toArray());
        return ApiResponse.success(new Page<>(items, total, safePage, safeSize));
    }

    private NoticeView noticeRow(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        boolean published = false;
        try { published = rs.getBoolean("published"); } catch (java.sql.SQLException ignored) { }
        return new NoticeView(rs.getLong("id"), rs.getString("title"), rs.getString("content"), rs.getTimestamp("start_at").toLocalDateTime(), rs.getTimestamp("end_at").toLocalDateTime(), rs.getBoolean("pinned"), published, rs.getTimestamp("updated_at").toLocalDateTime());
    }

    private NoticeView notice(long id) {
        return jdbc.query("SELECT id, title, content, start_at, end_at, pinned, published, updated_at FROM notice WHERE id = ?", this::noticeRow, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Notice not found"));
    }

    private AccountView account(long id) {
        return jdbc.query("SELECT id, phone, nickname, role, enabled, created_at FROM app_user WHERE id = ?", (rs, row) -> new AccountView(rs.getLong("id"), rs.getString("phone"), rs.getString("nickname"), rs.getString("role"), rs.getBoolean("enabled"), rs.getTimestamp("created_at").toLocalDateTime()), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Account not found"));
    }

    private void validateNotice(NoticeRequest request) {
        if (!request.endAt().isAfter(request.startAt())) throw new ResponseStatusException(BAD_REQUEST, "Notice end must be after its start");
    }

    private void bindNotice(java.sql.PreparedStatement ps, NoticeRequest request, long actorId) throws java.sql.SQLException {
        ps.setString(1, request.title().trim()); ps.setString(2, request.content().trim()); ps.setObject(3, request.startAt());
        ps.setObject(4, request.endAt()); ps.setBoolean(5, request.pinned()); ps.setBoolean(6, request.published()); ps.setLong(7, actorId);
    }

    private String randomPassword() {
        byte[] bytes = new byte[18]; random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private AppUserPrincipal principal(Authentication authentication) { return (AppUserPrincipal) authentication.getPrincipal(); }

    public record NoticeRequest(@NotBlank @Size(max = 80) String title, @NotBlank @Size(max = 10000) String content,
                                @NotNull LocalDateTime startAt, @NotNull LocalDateTime endAt,
                                boolean pinned, boolean published) { }
    public record NoticeView(long id, String title, String content, LocalDateTime startAt, LocalDateTime endAt,
                             boolean pinned, boolean published, LocalDateTime updatedAt) { }
    public record StaffRequest(@NotBlank @Size(max = 40) String nickname,
                               @NotBlank @Pattern(regexp = "^1\\d{10}$") String phone, boolean enabled) { }
    public record AccountStatusRequest(boolean enabled, @NotBlank @Size(max = 200) String reason) { }
    public record AccountView(long id, String phone, String nickname, String role, boolean enabled, LocalDateTime createdAt) { }
    public record StaffCreated(AccountView account, String temporaryPassword) { }
    public record AdminOrderView(long id, String orderNo, String cakeName, java.math.BigDecimal amount, String status,
                                 LocalDate pickupDate, java.time.LocalTime startTime, java.time.LocalTime endTime,
                                 String contact, String phone, LocalDateTime createdAt) { }
    public record Summary(LocalDate date, long orderCount, long pendingCount, long makingCount, long readyCount,
                          long completedCount, java.math.BigDecimal salesAmount) { }
    public record SalesDay(LocalDate date, long completedOrders, java.math.BigDecimal salesAmount) { }
    public record AdminLog(long id, long actorId, String actor, String module, String action, Long targetId,
                           String beforeData, String afterData, String result, String reason, LocalDateTime createdAt) { }
    public record Page<T>(List<T> items, long total, int page, int size) { }
}
