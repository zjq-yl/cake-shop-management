package com.meiduo.cakeshop.orders;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static com.meiduo.cakeshop.orders.OrderModels.*;
import static org.springframework.http.HttpStatus.*;

@Service
public class OrderService {
    private static final String ORDER_SELECT = """
            SELECT o.id, o.order_no, o.cake_id, o.cake_name, o.cover_url, o.amount, o.status,
                   o.pickup_date, o.start_time, o.end_time, o.contact, o.phone, o.greeting, o.note,
                   o.created_at, maker.nickname AS maker_name
            FROM cake_order o LEFT JOIN app_user maker ON maker.id = o.maker_id
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final PickupCodeCipher pickupCodeCipher;

    public OrderService(JdbcTemplate jdbc, ObjectMapper mapper, PickupCodeCipher pickupCodeCipher) {
        this.jdbc = jdbc; this.mapper = mapper; this.pickupCodeCipher = pickupCodeCipher;
    }

    @Transactional
    public OrderView create(CreateOrderRequest request, AppUserPrincipal customer) {
        String bodyHash = hash(request);
        var previous = previousRequest(customer.id(), request.requestNo());
        if (previous != null) {
            if (!previous.bodyHash().equals(bodyHash)) throw new ResponseStatusException(CONFLICT, "Request number was already used with different order details");
            if (previous.orderId() != null) return findOwned(previous.orderId(), customer.id());
        }

        var cake = jdbc.query("SELECT c.id, c.category_id, c.name, c.on_sale, cat.enabled, ci.url AS cover_url FROM cake c JOIN category cat ON cat.id = c.category_id LEFT JOIN cake_image ci ON ci.cake_id = c.id AND ci.sort_no = (SELECT MIN(ci2.sort_no) FROM cake_image ci2 WHERE ci2.cake_id = c.id) WHERE c.id = ? FOR UPDATE",
                (rs, row) -> new CakeData(rs.getLong("id"), rs.getLong("category_id"), rs.getString("name"), rs.getBoolean("on_sale"), rs.getBoolean("enabled"), rs.getString("cover_url")), request.cakeId())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Cake not found"));
        if (!cake.onSale() || !cake.categoryEnabled()) throw new ResponseStatusException(CONFLICT, "Cake is no longer available");
        if (cake.coverUrl() == null) throw new ResponseStatusException(CONFLICT, "Cake image is unavailable");
        var option = jdbc.query("SELECT id, kind, name, price, enabled FROM cake_option WHERE id = ? AND cake_id = ? FOR UPDATE",
                (rs, row) -> new OptionData(rs.getLong("id"), rs.getString("kind"), rs.getString("name"), rs.getBigDecimal("price"), rs.getBoolean("enabled")), request.sizeOptionId(), request.cakeId())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(CONFLICT, "Selected size does not belong to this cake"));
        if (!option.kind().equals("SIZE") || !option.enabled() || option.price().compareTo(BigDecimal.ZERO) <= 0) throw new ResponseStatusException(CONFLICT, "Selected size is unavailable");

        var slot = jdbc.query("SELECT s.id, s.day_id, d.biz_date, d.enabled AS day_enabled, s.start_time, s.end_time, s.enabled, s.capacity, s.used_count FROM pickup_slot s JOIN booking_day d ON d.id = s.day_id WHERE s.id = ? FOR UPDATE",
                (rs, row) -> new SlotData(rs.getLong("id"), rs.getLong("day_id"), rs.getDate("biz_date").toLocalDate(), rs.getBoolean("day_enabled"), rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(), rs.getBoolean("enabled"), rs.getInt("capacity"), rs.getInt("used_count")), request.slotId())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(CONFLICT, "Booking slot is unavailable"));
        if (!slot.enabled() || !slot.dayEnabled() || slot.date().isBefore(LocalDate.now())
                || (slot.date().equals(LocalDate.now()) && !slot.startTime().isAfter(LocalTime.now()))) {
            throw new ResponseStatusException(CONFLICT, "Booking slot is closed");
        }

        String orderNo = "MD" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        jdbc.update("""
                INSERT INTO request_key (user_id, action, request_no, body_hash)
                VALUES (?, 'CREATE_ORDER', ?, ?)
                """, customer.id(), request.requestNo(), bodyHash);
        int reserved = jdbc.update("UPDATE pickup_slot SET used_count = used_count + 1 WHERE id = ? AND enabled = 1 AND used_count < capacity", slot.id());
        if (reserved != 1) throw new ResponseStatusException(CONFLICT, "Booking slot is full");
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("""
                    INSERT INTO cake_order (order_no, customer_id, cake_id, category_id, cake_name, cover_url,
                        slot_id, pickup_date, start_time, end_time, contact, phone, greeting, note, amount, status, pay_status)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING_ACCEPT', 'UNPAID')
                    """, new String[]{"id"});
            ps.setString(1, orderNo); ps.setLong(2, customer.id()); ps.setLong(3, cake.id()); ps.setLong(4, cake.categoryId());
            ps.setString(5, cake.name()); ps.setString(6, cake.coverUrl()); ps.setLong(7, slot.id());
            ps.setObject(8, slot.date()); ps.setTime(9, java.sql.Time.valueOf(slot.startTime())); ps.setTime(10, java.sql.Time.valueOf(slot.endTime()));
            ps.setString(11, request.contact().trim()); ps.setString(12, request.phone()); ps.setString(13, trimToNull(request.greeting()));
            ps.setString(14, trimToNull(request.note())); ps.setBigDecimal(15, option.price()); return ps;
        }, keys);
        long orderId = keys.getKey().longValue();
        jdbc.update("INSERT INTO order_option (order_id, option_id, kind, name, price) VALUES (?, ?, 'SIZE', ?, ?)", orderId, option.id(), option.name(), option.price());
        jdbc.update("UPDATE request_key SET order_id = ? WHERE user_id = ? AND action = 'CREATE_ORDER' AND request_no = ?", orderId, customer.id(), request.requestNo());
        jdbc.update("INSERT INTO order_event (order_id, actor_id, action, to_status, remark) VALUES (?, ?, 'BOOKED', 'PENDING_ACCEPT', 'Customer placed reservation')", orderId, customer.id());
        jdbc.update("UPDATE app_user SET pickup_name = ?, pickup_phone = ? WHERE id = ?", request.contact().trim(), request.phone(), customer.id());
        return findOwned(orderId, customer.id());
    }

    public List<OrderView> customerOrders(AppUserPrincipal customer) {
        return jdbc.query(ORDER_SELECT + " WHERE o.customer_id = ? ORDER BY o.created_at DESC, o.id DESC LIMIT 100",
                (rs, row) -> mapOrder(rs, customer.id(), true), customer.id());
    }

    public OrderView customerOrder(long id, AppUserPrincipal customer) { return findOwned(id, customer.id()); }

    public List<OrderView> staffOrders(LocalDate date, String status) {
        StringBuilder sql = new StringBuilder(ORDER_SELECT).append(" WHERE 1=1 ");
        var args = new java.util.ArrayList<Object>();
        if (date != null) { sql.append(" AND o.pickup_date = ? "); args.add(date); }
        if (status != null && !status.isBlank()) { sql.append(" AND o.status = ? "); args.add(status); }
        sql.append(" ORDER BY o.pickup_date, o.start_time, o.created_at");
        return jdbc.query(sql.toString(), (rs, row) -> mapOrder(rs, null, false), args.toArray());
    }

    @Transactional
    public OrderView cancel(long orderId, String reason, AppUserPrincipal actor, boolean customerAction) {
        var locked = jdbc.query("SELECT id, customer_id, slot_id, status FROM cake_order WHERE id = ? FOR UPDATE",
                (rs, row) -> new LockedOrder(rs.getLong("id"), rs.getLong("customer_id"), rs.getLong("slot_id"), rs.getString("status")), orderId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
        if (customerAction && locked.customerId() != actor.id()) throw new ResponseStatusException(NOT_FOUND, "Order not found");
        if (!locked.status().equals("PENDING_ACCEPT")) throw new ResponseStatusException(CONFLICT, "Only orders waiting for acceptance can be cancelled");
        jdbc.update("UPDATE pickup_slot SET used_count = used_count - 1 WHERE id = ? AND used_count > 0", locked.slotId());
        jdbc.update("UPDATE cake_order SET status = 'CANCELLED', cancel_reason = ? WHERE id = ?", reason.trim(), orderId);
        jdbc.update("INSERT INTO order_event (order_id, actor_id, action, from_status, to_status, remark) VALUES (?, ?, 'CANCEL', 'PENDING_ACCEPT', 'CANCELLED', ?)", orderId, actor.id(), reason.trim());
        return findOrder(orderId, actor.id(), customerAction);
    }

    @Transactional
    public OrderView accept(long orderId, AppUserPrincipal staff) {
        var locked = lockOrder(orderId);
        if (!locked.status().equals("PENDING_ACCEPT")) throw new ResponseStatusException(CONFLICT, "Order is no longer waiting for acceptance");
        jdbc.update("UPDATE cake_order SET status = 'IN_PROGRESS', maker_id = ?, started_at = CURRENT_TIMESTAMP WHERE id = ?", staff.id(), orderId);
        event(orderId, staff.id(), "ACCEPT", "PENDING_ACCEPT", "IN_PROGRESS", null);
        return findOrder(orderId, staff.id(), false);
    }

    @Transactional
    public OrderView markReady(long orderId, AppUserPrincipal staff) {
        var locked = lockOrder(orderId);
        if (!locked.status().equals("IN_PROGRESS")) throw new ResponseStatusException(CONFLICT, "Only an order in production can be marked ready");
        String code = String.format("%06d", new java.security.SecureRandom().nextInt(1_000_000));
        jdbc.update("UPDATE cake_order SET status = 'READY_FOR_PICKUP', ready_at = CURRENT_TIMESTAMP WHERE id = ?", orderId);
        jdbc.update("INSERT INTO pickup_token (order_id, code_cipher) VALUES (?, ?)", orderId, pickupCodeCipher.encrypt(code));
        event(orderId, staff.id(), "READY", "IN_PROGRESS", "READY_FOR_PICKUP", null);
        return findOrder(orderId, staff.id(), false);
    }

    @Transactional
    public OrderView confirmPickup(String orderNo, String code, AppUserPrincipal staff) {
        var locked = jdbc.query(ORDER_SELECT + " WHERE o.order_no = ? FOR UPDATE",
                (rs, row) -> new OrderLockView(rs.getLong("id"), rs.getLong("cake_id"), rs.getString("status"), rs.getLong("id")), orderNo)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
        if (!locked.status().equals("READY_FOR_PICKUP")) throw new ResponseStatusException(CONFLICT, "Order is not waiting for pickup");
        byte[] encrypted = jdbc.query("SELECT code_cipher FROM pickup_token WHERE order_id = ? AND used_at IS NULL FOR UPDATE",
                (rs, row) -> rs.getBytes("code_cipher"), locked.id()).stream().findFirst().orElse(null);
        if (!pickupCodeCipher.matches(encrypted, code)) throw new ResponseStatusException(CONFLICT, "Pickup code is incorrect or already used");
        jdbc.update("UPDATE pickup_token SET used_at = CURRENT_TIMESTAMP, verified_by = ? WHERE order_id = ?", staff.id(), locked.id());
        jdbc.update("UPDATE cake_order SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP WHERE id = ?", locked.id());
        event(locked.id(), staff.id(), "PICKUP_CONFIRMED", "READY_FOR_PICKUP", "COMPLETED", null);
        return findOrder(locked.id(), staff.id(), false);
    }

    public OrderView findOrder(long id, Long viewerId, boolean revealPickupCode) {
        return jdbc.query(ORDER_SELECT + " WHERE o.id = ?", (rs, row) -> mapOrder(rs, viewerId, revealPickupCode), id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
    }

    private OrderView findOwned(long id, long customerId) {
        Integer owner = jdbc.queryForObject("SELECT COUNT(*) FROM cake_order WHERE id = ? AND customer_id = ?", Integer.class, id, customerId);
        if (owner == null || owner == 0) throw new ResponseStatusException(NOT_FOUND, "Order not found");
        return findOrder(id, customerId, true);
    }

    private OrderView mapOrder(java.sql.ResultSet rs, Long viewerId, boolean revealCode) throws java.sql.SQLException {
        long id = rs.getLong("id");
        var options = jdbc.query("SELECT option_id, kind, name, price FROM order_option WHERE order_id = ? ORDER BY id",
                (optionRs, row) -> new OrderOption(optionRs.getLong("option_id"), optionRs.getString("kind"), optionRs.getString("name"), optionRs.getBigDecimal("price")), id);
        String pickupCode = null;
        if (revealCode && viewerId != null && rs.getString("status").equals("READY_FOR_PICKUP")) {
            byte[] payload = jdbc.query("SELECT code_cipher FROM pickup_token WHERE order_id = ? AND used_at IS NULL",
                    (tokenRs, row) -> tokenRs.getBytes("code_cipher"), id).stream().findFirst().orElse(null);
            if (payload != null) pickupCode = decryptCodeForCustomer(payload);
        }
        var createdAt = rs.getTimestamp("created_at").toLocalDateTime();
        return new OrderView(String.valueOf(id), rs.getString("order_no"), rs.getLong("cake_id"), rs.getString("cake_name"),
                rs.getString("cover_url"), rs.getBigDecimal("amount"), rs.getString("status"), rs.getDate("pickup_date").toLocalDate(),
                rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(), rs.getString("contact"),
                rs.getString("phone"), rs.getString("greeting"), rs.getString("note"), options, pickupCode, createdAt, rs.getString("maker_name"));
    }

    private String decryptCodeForCustomer(byte[] encrypted) {
        return pickupCodeCipher.decrypt(encrypted);
    }

    private LockedOrder lockOrder(long id) {
        return jdbc.query("SELECT id, customer_id, slot_id, status FROM cake_order WHERE id = ? FOR UPDATE",
                (rs, row) -> new LockedOrder(rs.getLong("id"), rs.getLong("customer_id"), rs.getLong("slot_id"), rs.getString("status")), id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
    }

    private void event(long orderId, long actorId, String action, String from, String to, String remark) {
        jdbc.update("INSERT INTO order_event (order_id, actor_id, action, from_status, to_status, remark) VALUES (?, ?, ?, ?, ?, ?)", orderId, actorId, action, from, to, remark);
    }

    private RequestKey previousRequest(long userId, String requestNo) {
        try {
            return jdbc.queryForObject("SELECT body_hash, order_id FROM request_key WHERE user_id = ? AND action = 'CREATE_ORDER' AND request_no = ?",
                    (rs, row) -> new RequestKey(rs.getString("body_hash"), rs.getObject("order_id", Long.class)), userId, requestNo);
        } catch (EmptyResultDataAccessException ignored) { return null; }
    }

    private String hash(CreateOrderRequest request) {
        try {
            String canonical = mapper.writeValueAsString(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not hash order request", exception);
        }
    }

    private String trimToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private record CakeData(long id, long categoryId, String name, boolean onSale, boolean categoryEnabled, String coverUrl) { }
    private record OptionData(long id, String kind, String name, BigDecimal price, boolean enabled) { }
    private record SlotData(long id, long dayId, LocalDate date, boolean dayEnabled, LocalTime startTime, LocalTime endTime, boolean enabled, int capacity, int usedCount) { }
    private record LockedOrder(long id, long customerId, long slotId, String status) { }
    private record OrderLockView(long id, long cakeId, String status, long unused) { }
    private record RequestKey(String bodyHash, Long orderId) { }
}
