package com.example.datn_meta.inventory;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Service.InvoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvoiceStatusService {
    private final InvoiceService invoiceService;
    private final PaymentRepository paymentRepo;
    private final InventoryService inventoryService; // nếu bạn đang trừ/cộng kho ở đây

    @Transactional
    public void changeStatus(Long invoiceId, Invoice.InvoiceStatus newStatus) {
        var inv = invoiceService.getOrThrow(invoiceId);
        var old = inv.getStatus();
        if (old == newStatus) return;

        var paymentOpt = paymentRepo.findByInvoice_Id(invoiceId);
        var pay = paymentOpt.orElse(null);

        // --- Kho: trừ/cộng theo transition (như bạn đã chọn) ---
        if (old != Invoice.InvoiceStatus.shipping && newStatus == Invoice.InvoiceStatus.shipping) {
            inventoryService.decreaseForInvoice(invoiceId); // trừ kho khi bắt đầu giao
        }
        if (old == Invoice.InvoiceStatus.shipping &&
                (newStatus == Invoice.InvoiceStatus.cancelled || newStatus == Invoice.InvoiceStatus.confirmed)) {
            inventoryService.increaseForInvoice(invoiceId); // cộng kho lại
        }

        // --- Payment mapping ---
        if (pay != null) {
            switch (pay.getMethod()) {
                case cash -> { // COD
                    if (newStatus == Invoice.InvoiceStatus.delivered) {
                        // đã giao và thu tiền
                        pay.setStatus(Payments.PaymentStatus.completed);
                    } else if (newStatus == Invoice.InvoiceStatus.cancelled && old != Invoice.InvoiceStatus.delivered) {
                        // hủy trước khi thu tiền
                        pay.setStatus(Payments.PaymentStatus.failed);
                    } else if (newStatus == Invoice.InvoiceStatus.confirmed) {
                        // đã thu tiền nhưng trả hàng
                        pay.setStatus(Payments.PaymentStatus.refunded);
                    }
                    paymentRepo.save(pay);
                }
                case e_wallet -> { // trả trước
                    if (newStatus == Invoice.InvoiceStatus.cancelled && pay.getStatus() != Payments.PaymentStatus.completed) {
                        pay.setStatus(Payments.PaymentStatus.failed); // chưa thu mà hủy
                        paymentRepo.save(pay);
                    } else if ((newStatus == Invoice.InvoiceStatus.cancelled || newStatus == Invoice.InvoiceStatus.confirmed)
                            && pay.getStatus() == Payments.PaymentStatus.completed) {
                        pay.setStatus(Payments.PaymentStatus.refunded); // đã thu -> hoàn
                        paymentRepo.save(pay);
                    }
                    // các trạng thái khác giữ nguyên, đợi IPN/return cập nhật
                }
                default -> {}
            }
        }

        inv.setStatus(newStatus);
    }
}

