package com.chloe.dataagent.controller;

import com.chloe.dataagent.entity.Sale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class TestDbController {

    private final JdbcTemplate jdbcTemplate;

    public TestDbController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/db/test")
    public List<Sale> testDb() {
        String sql = "SELECT order_id, product, province, amount, order_date FROM sales";

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Sale sale = new Sale();
            sale.setOrderId(rs.getInt("order_id"));
            sale.setProduct(rs.getString("product"));
            sale.setProvince(rs.getString("province"));
            sale.setAmount(rs.getBigDecimal("amount"));
            sale.setOrderDate(rs.getDate("order_date").toLocalDate());
            return sale;
        });
    }
}