package com.example.datn_meta.inventory;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryTxFacade {
    private final com.example.datn_meta.inventory.InventoryService inventoryService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void restockInvoice(Long invoiceId) {
        inventoryService.increaseForInvoice(invoiceId);
    }
}




