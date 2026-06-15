package com.example.datn_meta.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class PosVoucherDto {
    private final Long voucherId;
    private final String code;
    private final String name;
    private final String type;
    private final BigDecimal discountValue;
    private final BigDecimal minOrder;
    private final BigDecimal maxDiscount;
    private final LocalDate startDate;
    private final LocalDate endDate;
    private final String description;

    public PosVoucherDto(Long voucherId,
                         String code,
                         String name,
                         String type,
                         BigDecimal discountValue,
                         BigDecimal minOrder,
                         BigDecimal maxDiscount,
                         LocalDate startDate,
                         LocalDate endDate,
                         String description) {
        this.voucherId = voucherId;
        this.code = code;
        this.name = name;
        this.type = type;
        this.discountValue = discountValue;
        this.minOrder = minOrder;
        this.maxDiscount = maxDiscount;
        this.startDate = startDate;
        this.endDate = endDate;
        this.description = description;
    }

    public Long getVoucherId() {
        return voucherId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public BigDecimal getDiscountValue() {
        return discountValue;
    }

    public BigDecimal getMinOrder() {
        return minOrder;
    }

    public BigDecimal getMaxDiscount() {
        return maxDiscount;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public String getDescription() {
        return description;
    }
}