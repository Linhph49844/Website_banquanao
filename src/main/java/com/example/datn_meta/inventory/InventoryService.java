package com.example.datn_meta.inventory;

public interface InventoryService {
    void decreaseForInvoice(Long invoiceId);

    void increaseForInvoice(Long invoiceId);

    default void returnAll(Long invoiceId) {
        increaseForInvoice(invoiceId);
    }
}

