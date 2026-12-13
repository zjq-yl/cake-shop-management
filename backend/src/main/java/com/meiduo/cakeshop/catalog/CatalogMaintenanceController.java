package com.meiduo.cakeshop.catalog;

import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.common.AdminAuditService;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin")
public class CatalogMaintenanceController {
    private final JdbcTemplate jdbc;
    private final CatalogService catalog;
    private final AdminAuditService audit;
    public CatalogMaintenanceController(JdbcTemplate jdbc, CatalogService catalog, AdminAuditService audit) {
        this.jdbc=jdbc; this.catalog=catalog; this.audit=audit;
    }

    @PutMapping("/cakes/{id}/cover")
    @Transactional
    public ApiResponse<?> cover(@PathVariable long id, @Valid @RequestBody CoverRequest request, Authentication auth) {
        var before=catalog.cake(id,true);
        jdbc.queryForObject("SELECT id FROM cake WHERE id=? FOR UPDATE",Long.class,id);
        if(jdbc.queryForObject("SELECT COUNT(*) FROM cake_image WHERE url=?",Integer.class,request.url())==0)
            throw new ResponseStatusException(BAD_REQUEST,"请选择已上传的商品图片");
        jdbc.update("UPDATE cake_image SET sort_no=sort_no+1000 WHERE cake_id=? ORDER BY sort_no DESC",id);
        var ids=jdbc.queryForList("SELECT id FROM cake_image WHERE cake_id=? AND url=? ORDER BY id",Long.class,id,request.url());
        if(ids.isEmpty()) jdbc.update("INSERT INTO cake_image(cake_id,url,sort_no) VALUES(?,?,0)",id,request.url());
        else jdbc.update("UPDATE cake_image SET sort_no=0 WHERE id=?",ids.get(0));
        var after=catalog.cake(id,true);
        audit.record((AppUserPrincipal)auth.getPrincipal(),"cakes","COVER",id,before,after);
        return ApiResponse.success(after);
    }

    @DeleteMapping("/cakes/{id}")
    @Transactional
    public ApiResponse<?> deleteCake(@PathVariable long id, Authentication auth) {
        var before=catalog.cake(id,true);
        jdbc.queryForObject("SELECT id FROM cake WHERE id=? FOR UPDATE",Long.class,id);
        if(jdbc.queryForObject("SELECT COUNT(*) FROM cake_order WHERE cake_id=?",Integer.class,id)>0)
            throw new ResponseStatusException(CONFLICT,"商品已有历史订单，请使用下架功能");
        jdbc.update("DELETE FROM cake_image WHERE cake_id=?",id);
        jdbc.update("DELETE FROM cake_option WHERE cake_id=?",id);
        jdbc.update("DELETE FROM cake WHERE id=?",id);
        audit.record((AppUserPrincipal)auth.getPrincipal(),"cakes","DELETE",id,before,null);
        return ApiResponse.success(null);
    }

    @DeleteMapping("/slots/{id}")
    @Transactional
    public ApiResponse<?> deleteSlot(@PathVariable long id, Authentication auth) {
        var rows=jdbc.queryForList("SELECT * FROM pickup_slot WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"预约时段不存在");
        if(jdbc.queryForObject("SELECT COUNT(*) FROM cake_order WHERE slot_id=?",Integer.class,id)>0)
            throw new ResponseStatusException(CONFLICT,"时段已有历史订单，请关闭时段");
        jdbc.update("DELETE FROM pickup_slot WHERE id=?",id);
        audit.record((AppUserPrincipal)auth.getPrincipal(),"slots","DELETE",id,rows.get(0),null);
        return ApiResponse.success(null);
    }

    @PutMapping("/accounts/{id}")
    @Transactional
    public ApiResponse<?> editAccount(@PathVariable long id,@Valid @RequestBody AccountRequest request,Authentication auth) {
        var rows=jdbc.queryForList("SELECT id,phone,nickname,role,enabled FROM app_user WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"账号不存在");
        jdbc.update("UPDATE app_user SET nickname=?,phone=?,session_version=session_version+1 WHERE id=?",request.nickname().trim(),request.phone(),id);
        var after=Map.of("id",id,"nickname",request.nickname().trim(),"phone",request.phone());
        audit.record((AppUserPrincipal)auth.getPrincipal(),"accounts","EDIT",id,rows.get(0),after);
        return ApiResponse.success(after);
    }
    public record CoverRequest(@NotBlank String url){}

    @GetMapping("/cakes/{id}/images")
    public ApiResponse<?> images(@PathVariable long id){catalog.cake(id,true);return ApiResponse.success(jdbc.queryForList("SELECT id,url,sort_no AS sortNo FROM cake_image WHERE cake_id=? ORDER BY sort_no,id",id));}

    @PutMapping("/cakes/{id}/images/order")
    @Transactional
    public ApiResponse<?> reorder(@PathVariable long id,@Valid @RequestBody ImageOrder request,Authentication auth){
        jdbc.queryForObject("SELECT id FROM cake WHERE id=? FOR UPDATE",Long.class,id);
        var current=jdbc.queryForList("SELECT id FROM cake_image WHERE cake_id=? ORDER BY sort_no,id",Long.class,id);
        if(current.size()!=request.ids().size()||!new java.util.HashSet<>(current).equals(new java.util.HashSet<>(request.ids())))throw new ResponseStatusException(CONFLICT,"图片列表已变化，请重新打开商品");
        jdbc.update("UPDATE cake_image SET sort_no=sort_no+1000 WHERE cake_id=? ORDER BY sort_no DESC",id);
        for(int i=0;i<request.ids().size();i++)jdbc.update("UPDATE cake_image SET sort_no=? WHERE id=?",i,request.ids().get(i));
        audit.record((AppUserPrincipal)auth.getPrincipal(),"cake-images","SORT",id,current,request.ids());
        return ApiResponse.success(catalog.cake(id,true));
    }
    public record ImageOrder(@jakarta.validation.constraints.NotNull @Size(max=10) java.util.List<@jakarta.validation.constraints.NotNull Long> ids){}
    public record AccountRequest(@NotBlank @Size(max=40) String nickname,@NotBlank @Pattern(regexp="^1\\d{10}$") String phone){}
}
