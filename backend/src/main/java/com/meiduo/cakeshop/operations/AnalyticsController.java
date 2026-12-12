package com.meiduo.cakeshop.operations;

import com.meiduo.cakeshop.common.ApiResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/admin/reports")
public class AnalyticsController {
    private final JdbcTemplate jdbc;
    public AnalyticsController(JdbcTemplate jdbc){this.jdbc=jdbc;}

    @GetMapping("/analytics")
    @Transactional(readOnly=true)
    public ApiResponse<?> report(@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(required=false) Long categoryId){
        if(to.isBefore(from)||to.isAfter(from.plusDays(366)))throw new ResponseStatusException(BAD_REQUEST,"请选择不超过367天的日期范围");
        String category=categoryId==null?"":" AND category_id=?";
        var args=new ArrayList<Object>(List.of(from.atStartOfDay(),to.plusDays(1).atStartOfDay()));if(categoryId!=null)args.add(categoryId);
        var sales=jdbc.queryForList("SELECT DATE(completed_at) AS date,COUNT(*) AS completedOrders,SUM(amount) AS salesAmount FROM cake_order WHERE status='COMPLETED' AND completed_at>=? AND completed_at<?"+category+" GROUP BY DATE(completed_at)",args.toArray());
        var created=jdbc.queryForList("SELECT DATE(created_at) AS date,COUNT(*) AS orderCount FROM cake_order WHERE created_at>=? AND created_at<?"+category+" GROUP BY DATE(created_at)",args.toArray());
        var days=new ArrayList<Map<String,Object>>();
        for(var d=from;!d.isAfter(to);d=d.plusDays(1)){
            String day=d.toString();var row=new LinkedHashMap<String,Object>();row.put("date",day);row.put("salesAmount",BigDecimal.ZERO);row.put("completedOrders",0);row.put("orderCount",0);
            sales.stream().filter(v->v.get("date").toString().equals(day)).findFirst().ifPresent(v->{row.put("salesAmount",v.get("salesAmount"));row.put("completedOrders",v.get("completedOrders"));});
            created.stream().filter(v->v.get("date").toString().equals(day)).findFirst().ifPresent(v->row.put("orderCount",v.get("orderCount")));
            days.add(row);
        }
        var distribution=jdbc.queryForList("SELECT status,COUNT(*) AS count FROM cake_order WHERE created_at>=? AND created_at<?"+category+" GROUP BY status",args.toArray());
        var top=jdbc.queryForList("SELECT cake_id AS cakeId,MAX(cake_name) AS name,COUNT(*) AS quantity,SUM(amount) AS amount FROM cake_order WHERE status='COMPLETED' AND completed_at>=? AND completed_at<?"+category+" GROUP BY cake_id ORDER BY amount DESC,cake_id LIMIT 20",args.toArray());
        var amount=days.stream().map(v->new BigDecimal(v.get("salesAmount").toString())).reduce(BigDecimal.ZERO,BigDecimal::add);
        long completed=days.stream().mapToLong(v->((Number)v.get("completedOrders")).longValue()).sum();
        long total=days.stream().mapToLong(v->((Number)v.get("orderCount")).longValue()).sum();
        var refunds=jdbc.queryForObject("SELECT COALESCE(SUM(p.amount),0) FROM payment_record p JOIN cake_order o ON o.id=p.order_id WHERE p.action='REFUND' AND p.result='SUCCESS' AND p.created_at>=? AND p.created_at<?"+(categoryId==null?"":" AND o.category_id=?"),BigDecimal.class,args.toArray());
        return ApiResponse.success(Map.of("days",days,"distribution",distribution,"top",top,"salesAmount",amount,"completedOrders",completed,"orderCount",total,"refundAmount",refunds));
    }
}
