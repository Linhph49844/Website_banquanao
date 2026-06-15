package com.example.datn_meta.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PosCheckoutResponse {
    private Long invoiceId;
    private String invoiceCode;
    private LocalDateTime createdAt;
    private BigDecimal lineTotal;
    private BigDecimal voucherDiscount;
    private BigDecimal shippingFee;
    private BigDecimal totalAmount;
    private BigDecimal amountReceived;
    private BigDecimal changeAmount;
    private String paymentMethod;
    private Long voucherId;
    private String voucherCode;
    private String voucherName;
    private String recipientName;
    private String recipientPhone;
    private String recipientEmail;
    private String recipientAddress;
    private boolean delivery;
    private List<Item> items;
    
    // VNPay and payment related fields
    private String paymentUrl;
    private String qrCodeUrl;
    private boolean requiresPayment;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private Long productDetailId;
        private String productName;
        private String color;
        private String size;
        private int quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
    }
}