package com.example.datn_meta.dto;

import java.util.Map;

public class PaymentResponse {
    private String paymentUrl;
    private String qrCodeUrl;
    private String paymentMethod;
    private String status;
    private String message;
    private Long invoiceId;
    private Map<String, String> bankInfo;
    private Long amount;
    private String invoiceCode;

    public PaymentResponse() {}

    public PaymentResponse(String paymentUrl, String qrCodeUrl, String paymentMethod, String status, String message, Long invoiceId) {
        this.paymentUrl = paymentUrl;
        this.qrCodeUrl = qrCodeUrl;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.message = message;
        this.invoiceId = invoiceId;
    }
    
    public PaymentResponse(String paymentUrl, String qrCodeUrl, String paymentMethod, String status, String message, Long invoiceId, Map<String, String> bankInfo) {
        this.paymentUrl = paymentUrl;
        this.qrCodeUrl = qrCodeUrl;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.message = message;
        this.invoiceId = invoiceId;
        this.bankInfo = bankInfo;
    }
    
    public PaymentResponse(String paymentUrl, String qrCodeUrl, String paymentMethod, String status, String message, Long invoiceId, Map<String, String> bankInfo, Long amount, String invoiceCode) {
        this.paymentUrl = paymentUrl;
        this.qrCodeUrl = qrCodeUrl;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.message = message;
        this.invoiceId = invoiceId;
        this.bankInfo = bankInfo;
        this.amount = amount;
        this.invoiceCode = invoiceCode;
    }

    // Getters and Setters
    public String getPaymentUrl() {
        return paymentUrl;
    }

    public void setPaymentUrl(String paymentUrl) {
        this.paymentUrl = paymentUrl;
    }

    public String getQrCodeUrl() {
        return qrCodeUrl;
    }

    public void setQrCodeUrl(String qrCodeUrl) {
        this.qrCodeUrl = qrCodeUrl;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(Long invoiceId) {
        this.invoiceId = invoiceId;
    }

    public Map<String, String> getBankInfo() {
        return bankInfo;
    }

    public void setBankInfo(Map<String, String> bankInfo) {
        this.bankInfo = bankInfo;
    }

    public Long getAmount() {
        return amount;
    }

    public void setAmount(Long amount) {
        this.amount = amount;
    }

    public String getInvoiceCode() {
        return invoiceCode;
    }

    public void setInvoiceCode(String invoiceCode) {
        this.invoiceCode = invoiceCode;
    }
}