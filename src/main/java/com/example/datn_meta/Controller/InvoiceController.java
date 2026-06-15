package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.InvoiceDetail;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Repository.*;
import com.example.datn_meta.Service.InvoiceService;
import com.example.datn_meta.Service.VoucherService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class InvoiceController {
    private final InvoiceService invoiceService;
    private final PaymentRepository paymentRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final VoucherService voucherService;

    @GetMapping("/invoice/{id}")
    public String viewInvoice(@PathVariable("id") Long id, Model model) {

        // 1) Lấy dữ liệu hóa đơn
        Invoice invoice = invoiceService.getOrThrow(id);
        List<InvoiceDetail> details = invoiceService.getLines(id);
        Payments payment = invoiceService.getPayment(id).orElse(null);

        // 2) Subtotal (lineTotal) fallback nếu invoice chưa lưu sẵn
        BigDecimal subtotal = invoice.getLineTotal();
        if (subtotal == null) {
            subtotal = details.stream()
                    .map(InvoiceDetail::getLineTotal)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        if (subtotal == null) subtotal = BigDecimal.ZERO;

        // 3) Shipping & Total (fallback)
        BigDecimal shipping = invoice.getShippingFee() == null ? BigDecimal.ZERO : invoice.getShippingFee();
        BigDecimal total = invoice.getTotalAmount() == null ? BigDecimal.ZERO : invoice.getTotalAmount();

        // 3) Ngày tạo (ĐÚNG theo entity bạn có): transactionDate -> fallback createDate của detail
        java.time.LocalDateTime createdAt = null;
        try {
            createdAt = invoice.getTransactionDate(); // ✅ có trong entity của bạn
        } catch (Exception ignore) {}

        if (createdAt == null) {
            createdAt = details.stream()
                    .map(InvoiceDetail::getCreateDate)   // ✅ có trong entity InvoiceDetail của bạn
                    .filter(java.util.Objects::nonNull)
                    .min(java.time.LocalDateTime::compareTo)
                    .orElse(null);
        }

        // 5) Voucher discount (dùng đúng voucherService bạn có)
        BigDecimal voucherDiscount = BigDecimal.ZERO;
        try {
            if (invoice.getVoucher() != null && subtotal != null) {

                // freeship => tiền giảm voucher tính riêng (0 ở đây),
                // freeship sẽ thể hiện qua shippingDiscount bên dưới
                if (invoice.getVoucher().getType() != null
                        && invoice.getVoucher().getType().name().equalsIgnoreCase("freeship")) {
                    voucherDiscount = BigDecimal.ZERO;
                } else {
                    voucherDiscount = voucherService.calcDiscount(invoice.getVoucher(), subtotal);
                    if (voucherDiscount == null) voucherDiscount = BigDecimal.ZERO;
                    if (voucherDiscount.signum() < 0) voucherDiscount = BigDecimal.ZERO;
                }
            }
        } catch (Exception e) {
            voucherDiscount = BigDecimal.ZERO;
            System.out.println("⚠️ Voucher calc error: " + e.getMessage());
        }

        // 6) Shipping gốc (để tính freeship discount hiển thị)
        BigDecimal originalShipping = BigDecimal.ZERO;
        try {
            if (invoice.getOrderType() == Invoice.OrderType.online) {
                // Logic shipping gốc của bạn (ví dụ: < 2tr = 30k, >= 2tr = 0)
                originalShipping = subtotal.compareTo(new BigDecimal("2000000")) >= 0
                        ? BigDecimal.ZERO
                        : new BigDecimal("30000");
            }
        } catch (Exception ignore) {}

        BigDecimal shippingDiscount = originalShipping.subtract(shipping);
        if (shippingDiscount.signum() < 0) shippingDiscount = BigDecimal.ZERO;

        // 7) KHUYẾN MÃI THEO SẢN PHẨM: Lấy từ InvoiceDetail đã lưu (giữ lịch sử)
        PromotionMaps promoMaps = buildPromotionMaps(details, createdAt);

        // 8) Đưa dữ liệu ra view
        model.addAttribute("invoice", invoice);
        model.addAttribute("details", details);
        model.addAttribute("payment", payment);

        model.addAttribute("subtotal", subtotal);
        model.addAttribute("shipping", shipping);
        model.addAttribute("total", total);

        // Voucher
        model.addAttribute("voucher", invoice.getVoucher());          // để view dùng voucher.code/type
        model.addAttribute("voucherDiscount", voucherDiscount);

        // freeship / shipping discount
        model.addAttribute("originalShipping", originalShipping);
        model.addAttribute("shippingDiscount", shippingDiscount);

        // Promotions map (lấy từ InvoiceDetail đã lưu)
        model.addAttribute("promotionInfoMap", promoMaps.promotionInfoMap);
        model.addAttribute("promotionDiscountMap", promoMaps.promotionDiscountMap);
        model.addAttribute("totalPromotionDiscount", promoMaps.totalPromotionDiscount);

        // Thời gian tạo (nếu view cần)
        model.addAttribute("transactionDate", createdAt);

        return "App/invoice";
    }



    @GetMapping("/invoice/{id}/status")
    @ResponseBody
    public Map<String, Object> invoiceStatus(@PathVariable Long id, HttpServletResponse resp) {
        resp.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        resp.setHeader("Pragma", "no-cache");

        var inv = invoiceService.getOrThrow(id);
        var paymentOpt = paymentRepo.findByInvoice_Id(id);

        boolean paid = paymentOpt.isPresent()
                && paymentOpt.get().getStatus() == Payments.PaymentStatus.completed;

        Map<String,Object> m = new HashMap<>();
        m.put("paid", paid);
        m.put("status", inv.getStatus());
        m.put("amount", inv.getTotalAmount());
        m.put("method", paymentOpt.map(Payments::getMethod).orElse(null));
        return m;
    }

    /**
     * ✅ Lấy thông tin khuyến mãi từ InvoiceDetail đã lưu (giữ lịch sử khuyến mãi)
     */
    private PromotionMaps buildPromotionMaps(List<InvoiceDetail> details, java.time.LocalDateTime at) {
        Map<Long, PromoVm> promotionInfoMap = new HashMap<>();
        Map<Long, BigDecimal> promotionDiscountMap = new HashMap<>();
        BigDecimal totalPromotionDiscount = BigDecimal.ZERO;

        if (details == null || details.isEmpty()) {
            return new PromotionMaps(promotionInfoMap, promotionDiscountMap, totalPromotionDiscount);
        }

        for (InvoiceDetail d : details) {
            try {
                if (d == null || d.getProductDetail() == null || d.getProductDetail().getId() == null) continue;

                Long pdid = d.getProductDetail().getId();

                // ✅ Lấy thông tin khuyến mãi từ InvoiceDetail (đã lưu khi tạo invoice)
                com.example.datn_meta.Entity.Promotion promo = d.getPromotion();
                String promotionType = d.getPromotionType();
                BigDecimal promotionDiscountValue = d.getPromotionDiscountValue();
                String promotionDescription = d.getPromotionDescription();
                BigDecimal originalPrice = d.getOriginalPrice();
                BigDecimal discountedPrice = d.getDiscountedPrice();

                // Nếu không có promotion info trong InvoiceDetail, bỏ qua
                if (promo == null && (promotionType == null || promotionType.isBlank())) {
                    continue;
                }

                // Tính discount amount
                BigDecimal lineDiscount = BigDecimal.ZERO;
                if (originalPrice != null && discountedPrice != null && 
                    originalPrice.compareTo(discountedPrice) > 0) {
                    // Discount = (originalPrice - discountedPrice) * quantity
                    BigDecimal discountPerUnit = originalPrice.subtract(discountedPrice);
                    int qty = d.getQuantity() != null ? d.getQuantity() : 0;
                    lineDiscount = discountPerUnit.multiply(BigDecimal.valueOf(qty));
                } else if (promotionType != null && promotionDiscountValue != null && d.getQuantity() != null) {
                    // Fallback: tính từ promotion type và value
                    BigDecimal unitPrice = d.getUnitPrice() != null ? d.getUnitPrice() : BigDecimal.ZERO;
                    BigDecimal base = unitPrice.multiply(BigDecimal.valueOf(d.getQuantity()));
                    
                    if (promotionType.toLowerCase().contains("percent")) {
                        lineDiscount = base.multiply(promotionDiscountValue)
                            .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
                    } else if (promotionType.toLowerCase().contains("fixed")) {
                        lineDiscount = promotionDiscountValue.multiply(BigDecimal.valueOf(d.getQuantity()));
                    }
                }

                if (lineDiscount.signum() <= 0) continue;

                // Lấy tên promotion để hiển thị
                String code = "-";
                try {
                    if (promo != null && promo.getName() != null && !promo.getName().isBlank()) {
                        code = promo.getName();
                    } else if (promotionDescription != null && !promotionDescription.isBlank()) {
                        code = promotionDescription;
                    }
                } catch (Exception ignore) {}

                promotionInfoMap.put(pdid, new PromoVm(code));
                promotionDiscountMap.put(pdid, lineDiscount);
                totalPromotionDiscount = totalPromotionDiscount.add(lineDiscount);

            } catch (Exception e) {
                System.out.println("⚠️ Promotion map error: " + e.getMessage());
            }
        }

        return new PromotionMaps(promotionInfoMap, promotionDiscountMap, totalPromotionDiscount);
    }

    // ViewModel để HTML dùng promo.code
    private static class PromoVm {
        private final String code;
        private PromoVm(String code) { this.code = code; }
        public String getCode() { return code; }
    }

    private static class PromotionMaps {
        final Map<Long, PromoVm> promotionInfoMap;
        final Map<Long, BigDecimal> promotionDiscountMap;
        final BigDecimal totalPromotionDiscount;

        private PromotionMaps(Map<Long, PromoVm> promotionInfoMap,
                              Map<Long, BigDecimal> promotionDiscountMap,
                              BigDecimal totalPromotionDiscount) {
            this.promotionInfoMap = promotionInfoMap;
            this.promotionDiscountMap = promotionDiscountMap;
            this.totalPromotionDiscount = totalPromotionDiscount;
        }
    }
}

