package com.meiduo.cakeshop.operations;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/staff")
public class StaffHandoverController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public StaffHandoverController(JdbcTemplate jdbc, ObjectMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    @GetMapping("/directory")
    public ApiResponse<?> directory(){return ApiResponse.success(jdbc.queryForList("SELECT id,nickname FROM app_user WHERE role='STAFF' AND enabled=1 ORDER BY nickname,id"));}

    @GetMapping("/summary")
    public ApiResponse<?> summary(@RequestParam(required = false) LocalDate date) {
        LocalDate businessDate = date == null ? LocalDate.now() : date;
        var orderCounts = jdbc.queryForMap("""
                SELECT COALESCE(SUM(status = 'PENDING_ACCEPT'), 0) AS pending,
                       COALESCE(SUM(status = 'IN_PROGRESS'), 0) AS making,
                       COALESCE(SUM(status = 'READY_FOR_PICKUP'), 0) AS ready
                FROM cake_order WHERE pickup_date = ?
                """, businessDate);
        var slotCounts = jdbc.queryForMap("""
                SELECT COALESCE(SUM(s.capacity), 0) AS capacity, COALESCE(SUM(s.used_count), 0) AS used
                FROM pickup_slot s JOIN booking_day d ON d.id = s.day_id
                WHERE d.biz_date = ? AND d.enabled = 1 AND s.enabled = 1
                """, businessDate);
        return ApiResponse.success(new StaffSummary(businessDate, ((Number) orderCounts.get("pending")).longValue(),
                ((Number) orderCounts.get("making")).longValue(), ((Number) orderCounts.get("ready")).longValue(),
                ((Number) slotCounts.get("capacity")).longValue(), ((Number) slotCounts.get("used")).longValue()));
    }

    @GetMapping("/handovers")
    public ApiResponse<?> handovers() {
        return ApiResponse.success(jdbc.query("""
                SELECT h.id, h.staff_id, u.nickname AS staff, h.note, h.checks, h.pending_count,
                       h.in_progress_count, h.ready_count, h.created_at
                FROM staff_handover h JOIN app_user u ON u.id = h.staff_id
                ORDER BY h.created_at DESC, h.id DESC LIMIT 100
                """, (rs, row) -> new HandoverView(rs.getLong("id"), rs.getLong("staff_id"), rs.getString("staff"),
                rs.getString("note"), rs.getString("checks"), rs.getInt("pending_count"), rs.getInt("in_progress_count"),
                rs.getInt("ready_count"), rs.getTimestamp("created_at").toLocalDateTime())));
    }

    @PostMapping("/handovers")
    @Transactional
    public ApiResponse<?> submit(@Valid @RequestBody HandoverRequest request, Authentication authentication) {
        if (!new java.util.HashSet<>(request.checks()).equals(java.util.Set.of("已核对待处理订单","已确认待取货及逾期订单","已整理制作区和交班事项"))) throw new ResponseStatusException(BAD_REQUEST, "请完成全部三项交班检查");
        long staffId = ((AppUserPrincipal) authentication.getPrincipal()).id();
        var counts = jdbc.queryForMap("""
                SELECT COALESCE(SUM(status = 'PENDING_ACCEPT'), 0) AS pending,
                       COALESCE(SUM(status = 'IN_PROGRESS'), 0) AS making,
                       COALESCE(SUM(status = 'READY_FOR_PICKUP'), 0) AS ready
                FROM cake_order WHERE pickup_date = ?
                """, LocalDate.now());
        String checks;
        try { checks = mapper.writeValueAsString(request.checks()); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("Could not serialize handover checks", exception); }
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("INSERT INTO staff_handover (staff_id, note, checks, pending_count, in_progress_count, ready_count) VALUES (?, ?, CAST(? AS JSON), ?, ?, ?)", new String[]{"id"});
            ps.setLong(1, staffId); ps.setString(2, request.note() == null || request.note().isBlank() ? null : request.note().trim());
            ps.setString(3, checks); ps.setLong(4, ((Number) counts.get("pending")).longValue());
            ps.setLong(5, ((Number) counts.get("making")).longValue()); ps.setLong(6, ((Number) counts.get("ready")).longValue());
            return ps;
        }, key);
        return ApiResponse.success(jdbc.query("""
                SELECT h.id, h.staff_id, u.nickname AS staff, h.note, h.checks, h.pending_count,
                       h.in_progress_count, h.ready_count, h.created_at
                FROM staff_handover h JOIN app_user u ON u.id = h.staff_id WHERE h.id = ?
                """, (rs, row) -> new HandoverView(rs.getLong("id"), rs.getLong("staff_id"), rs.getString("staff"),
                rs.getString("note"), rs.getString("checks"), rs.getInt("pending_count"), rs.getInt("in_progress_count"),
                rs.getInt("ready_count"), rs.getTimestamp("created_at").toLocalDateTime()), key.getKey().longValue()).get(0));
    }

    public record StaffSummary(LocalDate date, long pending, long making, long ready, long capacity, long used) { }
    public record HandoverRequest(@Size(max = 500) String note,
                                  @NotNull @Size(min = 3, max = 3) List<@Size(max = 80) String> checks) { }
    public record HandoverView(long id, long staffId, String staff, String note, String checks,
                               int pending, int making, int ready, java.time.LocalDateTime createdAt) { }
}
