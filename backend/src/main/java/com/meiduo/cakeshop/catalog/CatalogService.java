package com.meiduo.cakeshop.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.meiduo.cakeshop.catalog.CatalogModels.*;

@Service
public class CatalogService {
    private static final String CAKE_SELECT = """
            SELECT c.id, c.category_id, cat.name AS category_name, c.name, c.description, c.tags, c.on_sale, c.sort_no,
                   (SELECT ci.url FROM cake_image ci WHERE ci.cake_id = c.id ORDER BY ci.sort_no, ci.id LIMIT 1) AS cover_url,
                   (SELECT MIN(co.price) FROM cake_option co WHERE co.cake_id = c.id AND co.kind = 'SIZE' AND co.enabled = 1) AS starting_price
            FROM cake c JOIN category cat ON cat.id = c.category_id
            """;

    private final JdbcTemplate jdbc;

    public CatalogService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<CategoryView> categories(boolean includeDisabled) {
        String where = includeDisabled ? "" : "WHERE enabled = 1";
        return jdbc.query("SELECT id, name, sort_no, enabled FROM category " + where + " ORDER BY sort_no, id",
                (rs, row) -> new CategoryView(rs.getLong("id"), rs.getString("name"),
                        rs.getInt("sort_no"), rs.getBoolean("enabled")));
    }

    public Page<CakeView> cakes(Long categoryId, String query, boolean includeOffSale, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        var args = new java.util.ArrayList<Object>();
        if (!includeOffSale) where.append(" AND c.on_sale = 1 AND cat.enabled = 1 ");
        if (categoryId != null) { where.append(" AND c.category_id = ? "); args.add(categoryId); }
        if (query != null && !query.isBlank()) { where.append(" AND (c.name LIKE ? OR c.tags LIKE ?) "); args.add("%" + query.trim() + "%"); args.add("%" + query.trim() + "%"); }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM cake c JOIN category cat ON cat.id = c.category_id" + where, Long.class, args.toArray());
        var pageArgs = new java.util.ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(page * size);
        var cakes = jdbc.query(CAKE_SELECT + where + " ORDER BY c.sort_no, c.id LIMIT ? OFFSET ?",
                (rs, row) -> new CakeRow(rs.getLong("id"), rs.getLong("category_id"), rs.getString("category_name"),
                        rs.getString("name"), rs.getString("description"), rs.getString("tags"), rs.getBoolean("on_sale"),
                        rs.getString("cover_url"), rs.getBigDecimal("starting_price"),rs.getInt("sort_no")), pageArgs.toArray());
        return new Page<>(attachDetails(cakes), total == null ? 0 : total, page, size);
    }

    public CakeView cake(long id, boolean includeOffSale) {
        String visibility = includeOffSale ? "" : " AND c.on_sale = 1 AND cat.enabled = 1";
        var rows = jdbc.query(CAKE_SELECT + " WHERE c.id = ?" + visibility,
                (rs, row) -> new CakeRow(rs.getLong("id"), rs.getLong("category_id"), rs.getString("category_name"),
                        rs.getString("name"), rs.getString("description"), rs.getString("tags"), rs.getBoolean("on_sale"),
                        rs.getString("cover_url"), rs.getBigDecimal("starting_price"),rs.getInt("sort_no")), id);
        if (rows.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Cake not found");
        return attachDetails(rows).get(0);
    }

    public List<OptionView> options(long cakeId) {
        return jdbc.query("SELECT id, kind, name, price, enabled, sort_no FROM cake_option WHERE cake_id = ? ORDER BY kind, sort_no, id",
                (rs, row) -> new OptionView(rs.getLong("id"), rs.getString("kind"), rs.getString("name"),
                        rs.getBigDecimal("price"), rs.getBoolean("enabled"), rs.getInt("sort_no")), cakeId);
    }

    public Map<String,Object> reviews(long id,int page,int size){
        cake(id,false);int safePage=Math.max(0,page),safeSize=Math.max(1,Math.min(100,size));
        var stats=jdbc.queryForMap("SELECT COUNT(*) AS total,COALESCE(AVG(r.score),0) AS average FROM review r JOIN cake_order o ON o.id=r.order_id WHERE o.cake_id=?",id);
        var items=jdbc.queryForList("SELECT r.id,r.score,r.content,r.created_at AS createdAt,u.nickname AS customer FROM review r JOIN cake_order o ON o.id=r.order_id JOIN app_user u ON u.id=o.customer_id WHERE o.cake_id=? ORDER BY r.created_at DESC,r.id DESC LIMIT ? OFFSET ?",id,safeSize,(long)safePage*safeSize);
        return Map.of("items",items,"total",stats.get("total"),"average",stats.get("average"),"page",safePage,"size",safeSize);
    }

    private List<CakeView> attachDetails(List<CakeRow> cakes) {
        if (cakes.isEmpty()) return List.of();
        var ids = cakes.stream().map(CakeRow::id).toList();
        String marks = ids.stream().map(id -> "?").collect(Collectors.joining(","));
        Map<Long, List<OptionView>> options = jdbc.query("SELECT id, cake_id, kind, name, price, enabled, sort_no FROM cake_option WHERE cake_id IN (" + marks + ") ORDER BY kind, sort_no, id",
                (rs, row) -> Map.entry(rs.getLong("cake_id"), new OptionView(rs.getLong("id"), rs.getString("kind"), rs.getString("name"), rs.getBigDecimal("price"), rs.getBoolean("enabled"), rs.getInt("sort_no"))), ids.toArray())
                .stream().collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        Map<Long, List<String>> images = jdbc.query("SELECT cake_id, url FROM cake_image WHERE cake_id IN (" + marks + ") ORDER BY sort_no, id",
                (rs, row) -> Map.entry(rs.getLong("cake_id"), rs.getString("url")), ids.toArray())
                .stream().collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        return cakes.stream().map(cake -> {
            var cakeOptions = options.getOrDefault(cake.id(), List.of());
            return new CakeView(cake.id(), cake.categoryId(), cake.category(), cake.name(),
                cake.description(), cake.tags() == null || cake.tags().isBlank() ? List.of() : Arrays.stream(cake.tags().split(",")).map(String::trim).filter(tag -> !tag.isEmpty()).toList(),
                cake.coverUrl(), cake.price(), cake.active(), cakeOptions.stream().filter(option -> option.kind().equals("SIZE")).toList(),
                cakeOptions, images.getOrDefault(cake.id(), List.of()),cake.sortNo());
        })
                .toList();
    }

    private record CakeRow(long id, long categoryId, String category, String name, String description,
                           String tags, boolean active, String coverUrl, java.math.BigDecimal price,int sortNo) { }
}
