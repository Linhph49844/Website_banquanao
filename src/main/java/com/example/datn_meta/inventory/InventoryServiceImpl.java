package com.example.datn_meta.inventory;

import com.example.datn_meta.Repository.InvoiceDetailRepository;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Service.InvoiceService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class InventoryServiceImpl implements InventoryService {
    private final InvoiceService invoiceService;
    private final ProductDetailRepository productdetailRepo;
    private final InvoiceRepository invoiceRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;

    @Transactional
    @Override
    public void decreaseForInvoice(Long invoiceId) {
        var inv = invoiceService.getOrThrow(invoiceId);
        
        // Kiểm tra marker [STOCK-] để tránh trừ kho 2 lần
        boolean alreadyMinus = inv.getNote() != null && inv.getNote().contains("[STOCK-]");
        if (alreadyMinus) {
            // Đã trừ kho rồi, không trừ lại
            log.warn("⚠️ Invoice {} đã có marker [STOCK-], bỏ qua trừ kho", invoiceId);
            return;
        }
        
        // Load details trực tiếp từ repository để tránh lazy loading issues
        var details = invoiceDetailRepo.findByInvoice_Id(invoiceId);
        log.info("📦 Trừ kho cho invoice {}: {} items", invoiceId, details.size());
        
        for (var line : details) {
            Long productDetailId = line.getProductDetail().getId();
            var p = productdetailRepo.findById(productDetailId)
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy ProductDetail: " + productDetailId));
            int currentQty = p.getQuantity() != null ? p.getQuantity() : 0;
            int left = currentQty - line.getQuantity();
            if (left < 0) throw new IllegalStateException("Tồn kho không đủ cho " + p.getId());
            p.setQuantity(left);
            productdetailRepo.save(p); // Lưu ngay để đảm bảo thay đổi được commit
            log.debug("  - ProductDetail {}: {} - {} = {}", p.getId(), currentQty, line.getQuantity(), left);
        }
        
        // Đánh dấu đã trừ kho và lưu invoice
        String oldNote = inv.getNote();
        inv.setNote((oldNote == null || oldNote.isBlank()) ? "[STOCK-]" : oldNote + "\n[STOCK-]");
        invoiceRepo.save(inv);
        log.info("✅ Đã trừ kho và đánh dấu [STOCK-] cho invoice {}", invoiceId);
    }

    @Transactional
    @Override
    public void increaseForInvoice(Long invoiceId) {
        var inv = invoiceService.getOrThrow(invoiceId);
        inv.getDetails().forEach(line -> {
            var p = productdetailRepo.getReferenceById(line.getProductDetail().getId());
            p.setQuantity(p.getQuantity() + line.getQuantity());
        });
    }
}

