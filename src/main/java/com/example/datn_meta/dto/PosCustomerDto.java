package com.example.datn_meta.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PosCustomerDto {
    private Long customerId;
    private String customerCode;
    private String customerName;
    private String phoneNumber;
    private String email;
    private String fullAddress;
    private String status;
}
