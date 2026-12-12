package com.meiduo.cakeshop.booking;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.dao.EmptyResultDataAccessException;

import static org.springframework.http.HttpStatus.*;

@Service
public class SlotService {
    private final JdbcTemplate jdbc;
    public SlotService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<SlotView> list(LocalDate date, boolean includeClosed) {
        String dateClause = date == null ? "" : " AND d.biz_date = ? ";
        String sql = """
                SELECT s.id, d.biz_date, s.start_time, s.end_time, s.capacity, s.used_count, s.enabled, d.enabled AS day_enabled
                FROM pickup_slot s JOIN booking_day d ON d.id = s.day_id
                WHERE (? = 1 OR (d.enabled = 1 AND s.enabled = 1))
                ORDER BY d.biz_date, s.start_time, s.id
                """.replace("ORDER BY", dateClause + " ORDER BY");
        Object[] args = date == null ? new Object[]{includeClosed} : new Object[]{includeClosed, date};
        return jdbc.query(sql, (rs, row) -> new SlotView(rs.getLong("id"), rs.getDate("biz_date").toLocalDate(),
                rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(),
                rs.getInt("capacity"), rs.getInt("used_count"), rs.getBoolean("enabled"), rs.getBoolean("day_enabled")),
                args);
    }

    @Transactional
    public SlotView create(SlotRequest request) {
        validate(request);
        if (request.date().isBefore(LocalDate.now())) throw new ResponseStatusException(BAD_REQUEST, "Booking date cannot be in the past");
        jdbc.update("""
                INSERT INTO booking_day (biz_date, enabled) VALUES (?, 1)
                ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)
                """, request.date());
        Long dayId = jdbc.queryForObject("SELECT id FROM booking_day WHERE biz_date = ?", Long.class, request.date());
        if (dayId == null) throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Could not prepare booking day");
        jdbc.queryForObject("SELECT id FROM booking_day WHERE id = ? FOR UPDATE", Long.class, dayId);
        ensureNoOverlap(dayId, request.startTime(), request.endTime(), null);
        var keys = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("INSERT INTO pickup_slot (day_id, start_time, end_time, capacity, enabled) VALUES (?, ?, ?, ?, ?)", new String[]{"id"});
            ps.setLong(1, dayId); ps.setTime(2, java.sql.Time.valueOf(request.startTime())); ps.setTime(3, java.sql.Time.valueOf(request.endTime()));
            ps.setInt(4, request.capacity()); ps.setBoolean(5, request.enabled()); return ps;
        }, keys);
        return find(keys.getKey().longValue());
    }

    @Transactional
    public SlotView update(long id, SlotRequest request) {
        validate(request);
        var current = find(id);
        if (!current.date().equals(request.date()) || !current.startTime().equals(request.startTime()) || !current.endTime().equals(request.endTime())) {
            if (current.usedCount() > 0) throw new ResponseStatusException(CONFLICT, "A slot with reservations cannot change its date or times");
            jdbc.update("INSERT INTO booking_day (biz_date, enabled) VALUES (?, 1) ON DUPLICATE KEY UPDATE id = id", request.date());
            Long dayId = jdbc.queryForObject("SELECT id FROM booking_day WHERE biz_date = ? FOR UPDATE", Long.class, request.date());
            ensureNoOverlap(dayId, request.startTime(), request.endTime(), id);
            jdbc.update("UPDATE pickup_slot SET day_id = ?, start_time = ?, end_time = ?, capacity = ?, enabled = ? WHERE id = ?",
                    dayId, request.startTime(), request.endTime(), request.capacity(), request.enabled(), id);
        } else {
            if (request.capacity() < current.usedCount()) throw new ResponseStatusException(CONFLICT, "Capacity cannot be lower than current reservations");
            jdbc.update("UPDATE pickup_slot SET capacity = ?, enabled = ? WHERE id = ?", request.capacity(), request.enabled(), id);
        }
        return find(id);
    }

    @Transactional
    public DayView updateBookingDay(LocalDate date, boolean enabled) {
        jdbc.update("INSERT INTO booking_day (biz_date, enabled) VALUES (?, ?) ON DUPLICATE KEY UPDATE enabled = VALUES(enabled)", date, enabled);
        return new DayView(date, enabled);
    }

    public DayView bookingDay(LocalDate date) {
        try {
            Boolean enabled = jdbc.queryForObject("SELECT enabled FROM booking_day WHERE biz_date = ?", Boolean.class, date);
            return new DayView(date, Boolean.TRUE.equals(enabled));
        } catch (EmptyResultDataAccessException ignored) {
            return new DayView(date, true);
        }
    }

    private void ensureNoOverlap(long dayId, LocalTime start, LocalTime end, Long excludeId) {
        Integer overlap = jdbc.queryForObject("""
                SELECT COUNT(*) FROM pickup_slot
                WHERE day_id = ? AND start_time < ? AND end_time > ? AND (? IS NULL OR id <> ?)
                """, Integer.class, dayId, end, start, excludeId, excludeId);
        if (overlap != null && overlap > 0) throw new ResponseStatusException(CONFLICT, "Booking slots cannot overlap");
    }

    private void validate(SlotRequest request) {
        if (request.endTime().compareTo(request.startTime()) <= 0) throw new ResponseStatusException(BAD_REQUEST, "End time must be after start time");
        if (request.capacity() < 1) throw new ResponseStatusException(BAD_REQUEST, "Capacity must be at least one");
    }

    private SlotView find(long id) {
        return jdbc.query("""
                SELECT s.id, d.biz_date, s.start_time, s.end_time, s.capacity, s.used_count, s.enabled, d.enabled AS day_enabled
                FROM pickup_slot s JOIN booking_day d ON d.id = s.day_id WHERE s.id = ? FOR UPDATE
                """, (rs, row) -> new SlotView(rs.getLong("id"), rs.getDate("biz_date").toLocalDate(),
                rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(), rs.getInt("capacity"),
                rs.getInt("used_count"), rs.getBoolean("enabled"), rs.getBoolean("day_enabled")), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Booking slot not found"));
    }

    public record SlotView(long id, LocalDate date, LocalTime startTime, LocalTime endTime, int capacity, int usedCount, boolean enabled, boolean dayEnabled) {
        public int remaining() { return Math.max(0, capacity - usedCount); }
    }
    public record DayView(LocalDate date, boolean enabled) { }
    public record SlotRequest(@jakarta.validation.constraints.NotNull LocalDate date,
                              @jakarta.validation.constraints.NotNull LocalTime startTime,
                              @jakarta.validation.constraints.NotNull LocalTime endTime,
                              @jakarta.validation.constraints.Min(1) int capacity, boolean enabled) { }
}
