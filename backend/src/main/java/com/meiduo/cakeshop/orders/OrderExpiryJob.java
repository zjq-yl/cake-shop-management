package com.meiduo.cakeshop.orders;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@EnableScheduling
public class OrderExpiryJob {
    private final JdbcTemplate jdbc;
    private final OrderService orders;
    public OrderExpiryJob(JdbcTemplate jdbc,OrderService orders){this.jdbc=jdbc;this.orders=orders;}
    @Scheduled(fixedDelay=30000,initialDelay=10000)
    public void expire(){
        for(long id:jdbc.queryForList("SELECT id FROM cake_order WHERE status='PENDING_PAY' AND expires_at<=CURRENT_TIMESTAMP ORDER BY id LIMIT 100",Long.class)){
            try{orders.expire(id);}catch(org.springframework.dao.TransientDataAccessException ignored){/* A competing transition will be rechecked next run. */}
        }
    }
}
