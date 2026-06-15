package com.example.datn_meta.dto;

import com.example.datn_meta.Entity.Payments;
import lombok.Data;

@Data
public class CheckoutRequest {
    private Long addressId;
    private Long voucherId;         // có thể null
    private boolean issueVat;
    private Payments.PaymentMethod payMethod; // COD | VNPAY

    private String recipientPhone;
    private String recipientName;
}

