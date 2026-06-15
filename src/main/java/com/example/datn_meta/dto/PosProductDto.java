package com.example.datn_meta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PosProductDto {
    @JsonProperty("productDetailId")
    private Long productDetailId;

    @JsonProperty("productId")
    private Long productId;

    @JsonProperty("productCode")
    private String productCode;

    @JsonProperty("productName")
    private String productName;

    @JsonProperty("brandName")
    private String brandName;

    @JsonProperty("categoryName")
    private String categoryName;

    @JsonProperty("typeName")
    private String typeName;

    @JsonProperty("colorName")
    private String colorName;

    @JsonProperty("sizeName")
    private String sizeName;

    @JsonProperty("imageUrl")
    private String imageUrl;

    @JsonProperty("price")
    private BigDecimal price;

    @JsonProperty("quantity")
    private Integer quantity; // tồn kho còn lại
}