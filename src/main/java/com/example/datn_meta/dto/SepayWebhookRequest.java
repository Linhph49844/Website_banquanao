package com.example.datn_meta.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SepayWebhookRequest {
    private String id;
    private String gateway;
    private String transactionDate;
    private String accountNumber;
    private String subAccount;
    private String transferType;
    private String transferAmount;
    private Long accumulated;
    private String code;
    private String content;
    private String referenceCode;
    private String description;
    private String bankBrandName;
    private String bankAccountId;
}
