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
                   o.created_at, o.maker_id, o.category_id, o.pay_status, o.expires_at, o.completed_at, o.cancel_reason, maker.nickname AS maker_name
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
        lockActor(customer);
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
        var quote=quoteLocked(new QuoteRequest(request.cakeId(),request.sizeOptionId(),request.optionIds()));
        if(!quote.hash().equals(request.quoteHash()))throw new ResponseStatusException(CONFLICT,"商品规格或价格已变化，请重新确认报价");

        var dayIds=jdbc.queryForList("SELECT day_id FROM pickup_slot WHERE id=?",Long.class,request.slotId());
        if(dayIds.isEmpty())throw new ResponseStatusException(CONFLICT,"预约时段不存在");
        jdbc.queryForObject("SELECT id FROM booking_day WHERE id=? FOR UPDATE",Long.class,dayIds.get(0));
        var slot = jdbc.query("SELECT s.id, s.day_id, d.biz_date, d.enabled AS day_enabled, s.start_time, s.end_time, s.enabled, s.capacity, s.used_count FROM pickup_slot s JOIN booking_day d ON d.id = s.day_id WHERE s.id = ? FOR UPDATE",
                (rs, row) -> new SlotData(rs.getLong("id"), rs.getLong("day_id"), rs.getDate("biz_date").toLocalDate(), rs.getBoolean("day_enabled"), rs.getTime("start_time").toLocalTime(), rs.getTime("end_time").toLocalTime(), rs.getBoolean("enabled"), rs.getInt("capacity"), rs.getInt("used_count")), request.slotId())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(CONFLICT, "Booking slot is unavailable"));
        if(slot.dayId()!=dayIds.get(0))throw new ResponseStatusException(CONFLICT,"时段已经变化，请刷新后重试");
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
                        slot_id, pickup_date, start_time, end_time, contact, phone, greeting, note, amount, status, pay_status, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING_PAY', 'UNPAID', DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 15 MINUTE))
                    """, new String[]{"id"});
            ps.setString(1, orderNo); ps.setLong(2, customer.id()); ps.setLong(3, cake.id()); ps.setLong(4, cake.categoryId());
            ps.setString(5, cake.name()); ps.setString(6, cake.coverUrl()); ps.setLong(7, slot.id());
            ps.setObject(8, slot.date()); ps.setTime(9, java.sql.Time.valueOf(slot.startTime())); ps.setTime(10, java.sql.Time.valueOf(slot.endTime()));
            ps.setString(11, request.contact().trim()); ps.setString(12, request.phone()); ps.setString(13, trimToNull(request.greeting()));
            ps.setString(14, trimToNull(request.note())); ps.setBigDecimal(15, quote.amount()); return ps;
        }, keys);
        long orderId = keys.getKey().longValue();
        for(var option:quote.options())jdbc.update("INSERT INTO order_option (order_id, option_id, kind, name, price) VALUES (?, ?, ?, ?, ?)", orderId, option.optionId(), option.kind(), option.name(), option.price());
        jdbc.update("UPDATE request_key SET order_id = ? WHERE user_id = ? AND action = 'CREATE_ORDER' AND request_no = ?", orderId, customer.id(), request.requestNo());
        jdbc.update("INSERT INTO order_event (order_id, actor_id, action, to_status, remark) VALUES (?, ?, 'BOOKED', 'PENDING_PAY', '预约已创建，15分钟内支付有效')", orderId, customer.id());
        jdbc.update("UPDATE app_user SET pickup_name = ?, pickup_phone = ? WHERE id = ?", request.contact().trim(), request.phone(), customer.id());
        return findOwned(orderId, customer.id());
    }

    public List<OrderView> customerOrders(AppUserPrincipal customer) {
        return jdbc.query(ORDER_SELECT + " WHERE o.customer_id = ? ORDER BY o.created_at DESC, o.id DESC",
                (rs, row) -> mapOrder(rs, customer.id(), true), customer.id());
    }

    public OrderView customerOrder(long id, AppUserPrincipal customer) { return findOwned(id, customer.id()); }

    public java.util.Map<String,Object> page(Long customerId,LocalDate date,String status,int page,int size){
        int safePage=Math.max(0,page),safeSize=Math.max(1,Math.min(100,size));
        var where=new StringBuilder(" WHERE 1=1");var args=new java.util.ArrayList<Object>();
        if(customerId!=null){where.append(" AND o.customer_id=?");args.add(customerId);}
        if(date!=null){where.append(" AND o.pickup_date=?");args.add(date);}
        if(status!=null&&!status.isBlank()){where.append(" AND o.status=?");args.add(status);}
        long total=jdbc.queryForObject("SELECT COUNT(*) FROM cake_order o"+where,Long.class,args.toArray());
        args.add(safeSize);args.add((long)safePage*safeSize);
        var items=jdbc.query(ORDER_SELECT+where+" ORDER BY o.created_at DESC,o.id DESC LIMIT ? OFFSET ?",(rs,n)->mapOrder(rs,customerId,customerId!=null),args.toArray());
        return java.util.Map.of("items",items,"total",total,"page",safePage,"size",safeSize);
    }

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
        lockActor(actor);
        var locked=lockOrder(orderId);
        if (customerAction && locked.customerId()!=actor.id())throw new ResponseStatusException(NOT_FOUND,"订单不存在");
        if(locked.status().equals("CANCELLED"))return findOrder(orderId,actor.id(),customerAction);
        if(!java.util.Set.of("PENDING_PAY","PENDING_ACCEPT").contains(locked.status()))throw new ResponseStatusException(CONFLICT,"订单已开始制作，不能取消");
        if(!customerAction&&!locked.status().equals("PENDING_ACCEPT"))throw new ResponseStatusException(CONFLICT,"只能拒绝待接单订单");
        cancelLocked(locked,actor.id(),customerAction?"CANCEL":"REJECT",reason.trim());
        return findOrder(orderId, actor.id(), customerAction);
    }

    @Transactional
    public OrderView accept(long orderId, AppUserPrincipal staff) {
        lockActor(staff);
        var locked = lockOrder(orderId);
        if (!locked.status().equals("PENDING_ACCEPT")) throw new ResponseStatusException(CONFLICT, "Order is no longer waiting for acceptance");
        jdbc.update("UPDATE cake_order SET status = 'IN_PROGRESS', maker_id = ?, started_at = CURRENT_TIMESTAMP WHERE id = ?", staff.id(), orderId);
        event(orderId, staff.id(), "ACCEPT", "PENDING_ACCEPT", "IN_PROGRESS", null);
        return findOrder(orderId, staff.id(), false);
    }

    @Transactional
    public OrderView markReady(long orderId, AppUserPrincipal staff) {
        lockActor(staff);
        var locked = lockOrder(orderId);
        if (!locked.status().equals("IN_PROGRESS")) throw new ResponseStatusException(CONFLICT, "Only an order in production can be marked ready");
        if(!java.util.Objects.equals(locked.makerId(),staff.id()))throw new ResponseStatusException(FORBIDDEN,"只有当前制作人可以完成制作");
        String code = String.format("%06d", new java.security.SecureRandom().nextInt(1_000_000));
        jdbc.update("UPDATE cake_order SET status = 'READY_FOR_PICKUP', ready_at = CURRENT_TIMESTAMP WHERE id = ?", orderId);
        jdbc.update("INSERT INTO pickup_token (order_id, code_cipher) VALUES (?, ?)", orderId, pickupCodeCipher.encrypt(code));
        event(orderId, staff.id(), "READY", "IN_PROGRESS", "READY_FOR_PICKUP", null);
        return findOrder(orderId, staff.id(), false);
    }

    @Transactional
    public OrderView confirmPickup(String orderNo, String code, AppUserPrincipal staff) {
        lockActor(staff);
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
                rs.getString("phone"), rs.getString("greeting"), rs.getString("note"), options, pickupCode, createdAt, rs.getString("maker_name"),rs.getObject("maker_id",Long.class),rs.getLong("category_id"),rs.getString("pay_status"),
                timestamp(rs,"expires_at"),timestamp(rs,"completed_at"),rs.getString("cancel_reason"),
                jdbc.queryForObject("SELECT COUNT(*) FROM review WHERE order_id=?",Integer.class,id)>0);
    }

    private String decryptCodeForCustomer(byte[] encrypted) {
        return pickupCodeCipher.decrypt(encrypted);
    }

    private LockedOrder lockOrder(long id) {
        return jdbc.query("SELECT id, customer_id, slot_id, status, pay_status, amount, expires_at, maker_id FROM cake_order WHERE id = ? FOR UPDATE",
                (rs, row) -> new LockedOrder(rs.getLong("id"), rs.getLong("customer_id"), rs.getLong("slot_id"), rs.getString("status"),rs.getString("pay_status"),rs.getBigDecimal("amount"),timestamp(rs,"expires_at"),rs.getObject("maker_id",Long.class)), id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
    }

    private void event(long orderId, long actorId, String action, String from, String to, String remark) {
        jdbc.update("INSERT INTO order_event (order_id, actor_id, action, from_status, to_status, remark) VALUES (?, ?, ?, ?, ?, ?)", orderId, actorId, action, from, to, remark);
    }

    private RequestKey previousRequest(long userId, String requestNo) {
        try {
            return jdbc.queryForObject("SELECT body_hash, order_id FROM request_key WHERE user_id = ? AND action = 'CREATE_ORDER' AND request_no = ? FOR UPDATE",
                    (rs, row) -> new RequestKey(rs.getString("body_hash"), rs.getObject("order_id", Long.class)), userId, requestNo);
        } catch (EmptyResultDataAccessException ignored) { return null; }
    }

    private String hash(Object request) {
        try {
            String canonical = mapper.writeValueAsString(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not hash order request", exception);
        }
    }

    @Transactional
    public QuoteView quote(QuoteRequest request) { return quoteLocked(request); }

    private QuoteView quoteLocked(QuoteRequest request) {
        var cakes=jdbc.queryForList("SELECT c.id,c.name,c.category_id,c.on_sale,cat.enabled FROM cake c JOIN category cat ON cat.id=c.category_id WHERE c.id=? FOR UPDATE",request.cakeId());
        if(cakes.isEmpty() || !Boolean.TRUE.equals(cakes.get(0).get("on_sale")) || !Boolean.TRUE.equals(cakes.get(0).get("enabled")))
            throw new ResponseStatusException(CONFLICT,"商品或分类已下架");
        var ids=new java.util.ArrayList<Long>(); ids.add(request.sizeOptionId());
        if(request.optionIds()!=null)ids.addAll(request.optionIds());
        if(new java.util.HashSet<>(ids).size()!=ids.size())throw new ResponseStatusException(BAD_REQUEST,"不能重复选择规格");
        var available=jdbc.query("SELECT id,kind,name,price,enabled FROM cake_option WHERE cake_id=? ORDER BY id FOR UPDATE",
                (rs,n)->new OptionData(rs.getLong("id"),rs.getString("kind"),rs.getString("name"),rs.getBigDecimal("price"),rs.getBoolean("enabled")),request.cakeId());
        var selected=new java.util.ArrayList<OrderOption>();
        for(long id:ids){
            var option=available.stream().filter(o->o.id()==id && o.enabled()).findFirst().orElseThrow(()->new ResponseStatusException(CONFLICT,"所选规格已停用或不属于该蛋糕"));
            if((id==request.sizeOptionId()) != option.kind().equals("SIZE"))throw new ResponseStatusException(BAD_REQUEST,"请选择一个有效尺寸");
            selected.add(new OrderOption(id,option.kind(),option.name(),option.price()));
        }
        long flavors=selected.stream().filter(o->o.kind().equals("FLAVOR")).count();
        if(flavors>1 || (flavors==0 && available.stream().anyMatch(o->o.enabled()&&o.kind().equals("FLAVOR"))))
            throw new ResponseStatusException(BAD_REQUEST,"请选择一种口味");
        if(selected.get(0).price().signum()<=0)throw new ResponseStatusException(CONFLICT,"尺寸价格无效");
        selected.sort(java.util.Comparator.comparingLong(OrderOption::optionId));
        var amount=selected.stream().map(OrderOption::price).reduce(BigDecimal.ZERO,BigDecimal::add);
        return new QuoteView(amount,hash(java.util.List.of(cakes.get(0),selected,available)),selected);
    }

    @Transactional
    public OrderView pay(long id, PaymentRequest request, AppUserPrincipal customer) {
        lockActor(customer);
        var order=lockOrder(id);
        if(order.customerId()!=customer.id())throw new ResponseStatusException(NOT_FOUND,"订单不存在");
        String requestHash=hash(java.util.List.of(id,request.success()));
        var keys=jdbc.queryForList("SELECT body_hash FROM request_key WHERE user_id=? AND action='PAY' AND request_no=? FOR UPDATE",customer.id(),request.requestNo());
        if(!keys.isEmpty()){
            if(!requestHash.equals(keys.get(0).get("body_hash")))throw new ResponseStatusException(CONFLICT,"支付请求编号重复");
            return findOwned(id,customer.id());
        }
        if(!order.status().equals("PENDING_PAY"))throw new ResponseStatusException(CONFLICT,"订单当前不可支付");
        if(order.expiresAt()!=null&&!order.expiresAt().isAfter(LocalDateTime.now())){
            cancelLocked(order,null,"EXPIRED","支付超时，预约名额已释放");
            return findOwned(id,customer.id());
        }
        jdbc.update("INSERT INTO request_key(user_id,action,request_no,body_hash,order_id) VALUES(?,'PAY',?,?,?)",customer.id(),request.requestNo(),requestHash,id);
        jdbc.update("INSERT INTO payment_record(order_id,trade_no,action,amount,result,success_key) VALUES(?,?,'PAY',?,?,?)",
                id,UUID.randomUUID().toString(),order.amount(),request.success()?"SUCCESS":"FAILED",request.success()?"PAY:"+id:null);
        if(request.success())jdbc.update("UPDATE cake_order SET status='PENDING_ACCEPT',pay_status='PAID' WHERE id=?",id);
        event(id,customer.id(),request.success()?"PAID":"PAY_FAILED","PENDING_PAY",request.success()?"PENDING_ACCEPT":"PENDING_PAY",request.success()?"模拟支付成功":"模拟支付失败，可重试");
        return findOwned(id,customer.id());
    }

    private void cancelLocked(LockedOrder order,Long actorId,String action,String reason){
        boolean paid=order.payStatus().equals("PAID");
        jdbc.update("UPDATE cake_order SET status='CANCELLED',pay_status=?,cancel_reason=? WHERE id=?",paid?"REFUNDED":order.payStatus(),reason,order.id());
        jdbc.update("UPDATE pickup_slot SET used_count=used_count-1 WHERE id=? AND used_count>0",order.slotId());
        if(paid)jdbc.update("INSERT INTO payment_record(order_id,trade_no,action,amount,result,success_key) VALUES(?,?,'REFUND',?,'SUCCESS',?)",
                order.id(),UUID.randomUUID().toString(),order.amount(),"REFUND:"+order.id());
        jdbc.update("INSERT INTO order_event(order_id,actor_id,action,from_status,to_status,remark) VALUES(?,?,?,?,'CANCELLED',?)",order.id(),actorId,action,order.status(),reason);
    }

    @Transactional
    public void expire(long id){
        var order=lockOrder(id);
        if(order.status().equals("PENDING_PAY")&&order.expiresAt()!=null&&!order.expiresAt().isAfter(LocalDateTime.now()))
            cancelLocked(order,null,"EXPIRED","支付超时，预约名额已释放");
    }

    @Transactional
    public OrderView transfer(long id,TransferRequest request,AppUserPrincipal staff){
        lockActor(staff);
        var target=jdbc.queryForList("SELECT id FROM app_user WHERE id=? AND role='STAFF' AND enabled=1 FOR UPDATE",request.staffId());
        if(target.isEmpty())throw new ResponseStatusException(BAD_REQUEST,"请选择有效店员");
        var order=lockOrder(id);
        if(!order.status().equals("IN_PROGRESS")||!java.util.Objects.equals(order.makerId(),staff.id()))throw new ResponseStatusException(FORBIDDEN,"只有当前制作人可以转交制作中的订单");
        if(staff.id()==request.staffId())throw new ResponseStatusException(BAD_REQUEST,"请选择其他店员");
        jdbc.update("UPDATE cake_order SET maker_id=? WHERE id=?",request.staffId(),id);
        String name=jdbc.queryForObject("SELECT nickname FROM app_user WHERE id=?",String.class,request.staffId());
        event(id,staff.id(),"TRANSFER","IN_PROGRESS","IN_PROGRESS","转交给 "+name+"："+request.reason().trim());
        return findOrder(id,null,false);
    }

    @Transactional
    public OrderView addNote(long id,String note,AppUserPrincipal staff){
        lockActor(staff);var order=lockOrder(id);
        event(id,staff.id(),"STAFF_NOTE",order.status(),order.status(),note.trim());
        return findOrder(id,null,false);
    }

    @Transactional
    public OrderView review(long id,ReviewRequest request,AppUserPrincipal customer){
        lockActor(customer);var order=lockOrder(id);
        if(order.customerId()!=customer.id())throw new ResponseStatusException(NOT_FOUND,"订单不存在");
        if(!order.status().equals("COMPLETED"))throw new ResponseStatusException(CONFLICT,"领取蛋糕后才能评价");
        if(jdbc.queryForObject("SELECT COUNT(*) FROM review WHERE order_id=?",Integer.class,id)>0)throw new ResponseStatusException(CONFLICT,"该订单已经评价");
        jdbc.update("INSERT INTO review(order_id,score,content) VALUES(?,?,?)",id,request.score(),trimToNull(request.content()));
        event(id,customer.id(),"REVIEW","COMPLETED","COMPLETED","顾客已评价");return findOwned(id,customer.id());
    }

    public java.util.Map<String,Object> timeline(long id,AppUserPrincipal actor){
        if(actor.role().equals("CUSTOMER"))findOwned(id,actor.id());else findOrder(id,null,false);
        return java.util.Map.of("events",jdbc.queryForList("SELECT e.id,e.action,e.from_status AS fromStatus,e.to_status AS toStatus,e.remark,e.created_at AS createdAt,u.nickname AS actor FROM order_event e LEFT JOIN app_user u ON u.id=e.actor_id WHERE e.order_id=? ORDER BY e.id",id),
                "payments",jdbc.queryForList("SELECT trade_no AS tradeNo,action,amount,result,created_at AS createdAt FROM payment_record WHERE order_id=? ORDER BY id",id),
                "reviews",jdbc.queryForList("SELECT score,content,created_at AS createdAt FROM review WHERE order_id=?",id));
    }

    public OrderView checkPickup(String orderNo,String code){
        var ids=jdbc.queryForList("SELECT id FROM cake_order WHERE order_no=? AND status='READY_FOR_PICKUP'",Long.class,orderNo);
        if(ids.isEmpty())throw new ResponseStatusException(CONFLICT,"订单不存在或不是待取货状态");
        byte[] encrypted=jdbc.query("SELECT code_cipher FROM pickup_token WHERE order_id=? AND used_at IS NULL",(rs,n)->rs.getBytes(1),ids.get(0)).stream().findFirst().orElse(null);
        if(!pickupCodeCipher.matches(encrypted,code))throw new ResponseStatusException(CONFLICT,"取货码错误或已使用");
        return findOrder(ids.get(0),null,false);
    }

    private void lockActor(AppUserPrincipal actor){
        var rows=jdbc.queryForList("SELECT id FROM app_user WHERE id=? AND enabled=1 AND session_version=? FOR UPDATE",actor.id(),actor.sessionVersion());
        if(rows.isEmpty())throw new ResponseStatusException(UNAUTHORIZED,"登录已失效，请重新登录");
    }
    private LocalDateTime timestamp(java.sql.ResultSet rs,String column)throws java.sql.SQLException{
        var value=rs.getTimestamp(column);return value==null?null:value.toLocalDateTime();
    }
    private String trimToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private record CakeData(long id, long categoryId, String name, boolean onSale, boolean categoryEnabled, String coverUrl) { }
    private record OptionData(long id, String kind, String name, BigDecimal price, boolean enabled) { }
    private record SlotData(long id, long dayId, LocalDate date, boolean dayEnabled, LocalTime startTime, LocalTime endTime, boolean enabled, int capacity, int usedCount) { }
    private record LockedOrder(long id, long customerId, long slotId, String status, String payStatus, BigDecimal amount, LocalDateTime expiresAt, Long makerId) { }
    private record OrderLockView(long id, long cakeId, String status, long unused) { }
    private record RequestKey(String bodyHash, Long orderId) { }
}
