package com.chloe.dataagent.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class Sale {
    private Integer orderId;
    private String product;
    private String province;
    private BigDecimal amount;
    private LocalDate orderDate;
}
