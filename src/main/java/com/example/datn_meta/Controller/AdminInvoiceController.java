package com.example.datn_meta.Controller;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.InvoiceDetail;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Entity.Users;

import com.example.datn_meta.Entity.Promotion;
import com.example.datn_meta.Entity.PromotionDetail;
import com.example.datn_meta.Repository.PromotionDetailRepository;

import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.EmailService;
import com.example.datn_meta.Service.InvoiceService;
import com.example.datn_meta.Service.VoucherService;
import com.example.datn_meta.inventory.InventoryService;

import jakarta.persistence.criteria.JoinType;
import lombok.RequiredArgsConstructor;

import java.security.Principal;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

import static com.example.datn_meta.Entity.Invoice.InvoiceStatus.*;

@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/invoices")
public class AdminInvoiceController {

    private final InvoiceRepository invoiceRepo;
    private final PaymentRepository paymentRepo;
    private final InvoiceService invoiceService;
    private final InventoryService inventoryService;
    private final UserDao userDao;
    private final EmailService emailService;
    private final VoucherService voucherService;

    // ✅ repo KM theo sản phẩm
    private final PromotionDetailRepository promotionDetailRepo;

    @GetMapping({"", "/"})
    public String list(@RequestParam(required = false) String q,
                       @RequestParam(required = false) Invoice.InvoiceStatus status,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "10") int size,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                       @RequestParam(required = false) Payments.PaymentMethod payMethod,
                       @RequestParam(required = false) Payments.PaymentStatus payStatus, // ✅ THÊM DÒNG NÀY
                       @RequestParam(required = false) String tab,
                       Model model,
                       Principal principal) {

        Specification<Invoice> spec = Specification.allOf();

        if (tab == null || tab.isEmpty()) tab = "online";

        if ("online".equalsIgnoreCase(tab)) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("orderType"), Invoice.OrderType.online));
        } else if ("offline".equalsIgnoreCase(tab)) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("orderType"), Invoice.OrderType.offline));
        }

        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase() + "%";
            spec = spec.and((root, cq, cb) -> cb.or(
                    cb.like(cb.lower(root.get("code")), like),
                    cb.like(cb.lower(root.get("recipientName")), like),
                    cb.like(cb.lower(root.get("customer").get("name")), like)
            ));
        }

        if (status != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
        }

        if (from != null || to != null) {
            LocalDate start = (from != null) ? from : LocalDate.of(1970, 1, 1);
            LocalDate endExcl = (to != null) ? to.plusDays(1) : LocalDate.of(3000, 1, 1);
            spec = spec.and((root, cq, cb) -> cb.and(
                    cb.greaterThanOrEqualTo(root.get("deliveryDate"), start),
                    cb.lessThan(root.get("deliveryDate"), endExcl)
            ));
        } else if (month != null) {
            LocalDate start = month.atDay(1);
            LocalDate endExcl = month.plusMonths(1).atDay(1);
            spec = spec.and((root, cq, cb) -> cb.and(
                    cb.greaterThanOrEqualTo(root.get("deliveryDate"), start),
                    cb.lessThan(root.get("deliveryDate"), endExcl)
            ));
        }

        // ✅ Lọc theo phương thức thanh toán (giữ nguyên)
        if (payMethod != null) {
            spec = spec.and((root, cq, cb) -> {
                var payJoin = root.join("payments", JoinType.LEFT);
                cq.distinct(true);
                return cb.equal(payJoin.get("method"), payMethod);
            });
        }

        // ✅ THÊM: Lọc theo TRẠNG THÁI thanh toán (refunded/pending/completed/failed)
        if (payStatus != null) {
            spec = spec.and((root, cq, cb) -> {
                var payJoin = root.join("payments", JoinType.LEFT);
                cq.distinct(true);
                return cb.equal(payJoin.get("status"), payStatus);
            });
        }

        Pageable pageable = PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "deliveryDate")
                        .and(Sort.by(Sort.Direction.DESC, "id")));

        Page<Invoice> invoices = invoiceRepo.findAll(spec, pageable);

        if (principal != null) {
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) model.addAttribute("fullName", user.getFullName());
        }

        model.addAttribute("invoices", invoices);
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("month", month);
        model.addAttribute("payMethod", payMethod);

        // ✅ THÊM model để view bind dropdown
        model.addAttribute("payStatus", payStatus);
        model.addAttribute("allPaymentStatuses", Payments.PaymentStatus.values());

        model.addAttribute("allStatuses", Invoice.InvoiceStatus.values());
        model.addAttribute("paymentMethods", Payments.PaymentMethod.values());
        model.addAttribute("tab", tab != null && !tab.isEmpty() ? tab : "online");

        return "admin/invoice-online";
    }


    @PostMapping("/{id}/status")
    @Transactional
    public String changeStatus(@PathVariable Long id,
                               @RequestParam("toStatus") Invoice.InvoiceStatus toStatus,
                               @RequestParam(required = false) String reason,
                               RedirectAttributes ra) {
        Invoice inv = invoiceRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hóa đơn #" + id));

        Invoice.InvoiceStatus from = inv.getStatus();
        if (!isAllowed(from, toStatus)) {
            ra.addFlashAttribute("message", "Không thể chuyển từ " + from + " sang " + toStatus);
            return "redirect:/admin/invoices/" + id;
        }

        if (toStatus == Invoice.InvoiceStatus.cancelled &&
                (from == Invoice.InvoiceStatus.confirmed || from == Invoice.InvoiceStatus.shipping)) {
            inventoryService.increaseForInvoice(inv.getId());
        }

        if (from == Invoice.InvoiceStatus.shipping &&
                toStatus == Invoice.InvoiceStatus.returned) {
            inventoryService.increaseForInvoice(inv.getId());
        }

        inv.setStatus(toStatus);
        if (reason != null && !reason.isBlank()) {
            inv.setNote(append(inv.getNote(), "[Admin] Đổi trạng thái → " + toStatus + " — " + reason));
        }
        syncPaymentWithInvoice(inv, toStatus, null);
        invoiceRepo.save(inv);

        ra.addFlashAttribute("info", "Đã cập nhật trạng thái đơn #" + inv.getCode() + " → " + toStatus);
        return "redirect:/admin/invoices/" + id;
    }

    /**
     * ✅ Quan trọng: để tránh lỗi lazy + giúp view ổn định khi có join data,
     * mình để @Transactional(readOnly=true) cho detail.
     */
    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public String detail(@PathVariable Long id,
                         @RequestParam(required = false) String q,
                         @RequestParam(required = false) Invoice.InvoiceStatus status,
                         @RequestParam(defaultValue = "0") int page,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                         @RequestParam(required = false) Payments.PaymentMethod payMethod,
                         @RequestParam(required = false) String tab,
                         Model model, Principal principal) {

        Invoice inv = invoiceRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hóa đơn #" + id));

        Payments latest = paymentRepo.findByInvoice_Id(id).orElse(null);

        boolean canConfirmRefund = latest != null
                && latest.getMethod() == Payments.PaymentMethod.e_wallet
                && latest.getStatus() == Payments.PaymentStatus.completed
                && inv.getStatus() == Invoice.InvoiceStatus.cancelled;

        if (principal != null) {
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) model.addAttribute("fullName", user.getFullName());
        }

        // 1) details
        List<InvoiceDetail> details = (inv.getDetails() != null) ? inv.getDetails() : Collections.emptyList();

        // 2) subtotal
        BigDecimal subtotal = inv.getLineTotal();
        if (subtotal == null) {
            subtotal = details.stream()
                    .map(InvoiceDetail::getLineTotal)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        if (subtotal == null) subtotal = BigDecimal.ZERO;

        // 3) shipping + total
        BigDecimal shipping = inv.getShippingFee() == null ? BigDecimal.ZERO : inv.getShippingFee();
        BigDecimal total = inv.getTotalAmount() == null ? BigDecimal.ZERO : inv.getTotalAmount();

        // 4) thời gian tạo
        LocalDateTime createdAt = null;
        try { createdAt = inv.getTransactionDate(); } catch (Exception ignore) {}
        if (createdAt == null) {
            createdAt = details.stream()
                    .map(InvoiceDetail::getCreateDate)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(null);
        }

        // 5) voucherDiscount
        BigDecimal voucherDiscount = BigDecimal.ZERO;
        try {
            if (inv.getVoucher() != null) {
                if (inv.getVoucher().getType() != null
                        && "freeship".equalsIgnoreCase(inv.getVoucher().getType().name())) {
                    voucherDiscount = BigDecimal.ZERO;
                } else {
                    voucherDiscount = voucherService.calcDiscount(inv.getVoucher(), subtotal);
                    if (voucherDiscount == null) voucherDiscount = BigDecimal.ZERO;
                    if (voucherDiscount.signum() < 0) voucherDiscount = BigDecimal.ZERO;
                }
            }
        } catch (Exception e) {
            voucherDiscount = BigDecimal.ZERO;
            System.out.println("⚠️ Voucher calc error: " + e.getMessage());
        }

        // 6) shipping gốc + shippingDiscount
        BigDecimal originalShipping = BigDecimal.ZERO;
        try {
            if (inv.getOrderType() == Invoice.OrderType.online) {
                originalShipping = subtotal.compareTo(new BigDecimal("2000000")) >= 0
                        ? BigDecimal.ZERO
                        : new BigDecimal("30000");
            }
        } catch (Exception ignore) {}

        BigDecimal shippingDiscount = originalShipping.subtract(shipping);
        if (shippingDiscount.signum() < 0) shippingDiscount = BigDecimal.ZERO;

        // =========================
        // ✅ KHUYẾN MÃI THEO SẢN PHẨM (TÍNH THẬT) - KHÔNG CRASH VIEW
        // =========================
        PromotionMaps promoMaps = buildPromotionMaps(details, createdAt);

        // =========================
        // ADD MODEL
        // =========================
        model.addAttribute("invoice", inv);
        model.addAttribute("details", details);
        model.addAttribute("payment", latest);
        model.addAttribute("canConfirmRefund", canConfirmRefund);
        model.addAttribute("allStatus", Invoice.InvoiceStatus.values());
        model.addAttribute("allStatuses", Invoice.InvoiceStatus.values());

        model.addAttribute("subtotal", subtotal);
        model.addAttribute("shipping", shipping);
        model.addAttribute("total", total);

        model.addAttribute("voucher", inv.getVoucher());
        model.addAttribute("voucherDiscount", voucherDiscount);

        model.addAttribute("originalShipping", originalShipping);
        model.addAttribute("shippingDiscount", shippingDiscount);

        // ✅ promotions map cho HTML
        model.addAttribute("promotionInfoMap", promoMaps.promotionInfoMap);
        model.addAttribute("promotionDiscountMap", promoMaps.promotionDiscountMap);
        model.addAttribute("totalPromotionDiscount", promoMaps.totalPromotionDiscount);

        model.addAttribute("transactionDate", createdAt);

        model.addAttribute("backQ", q);
        model.addAttribute("backStatus", status);
        model.addAttribute("backPage", page);
        model.addAttribute("backFrom", from);
        model.addAttribute("backTo", to);
        model.addAttribute("backMonth", month);
        model.addAttribute("backPayMethod", payMethod);
        model.addAttribute("backTab", tab);

        return "admin/invoiceDetail-online";
    }

    @PostMapping("/bulk")
    @Transactional
    public String bulk(@RequestParam("actionType") String action,
                       @RequestParam("invoiceIds") List<Long> ids,
                       @RequestParam(value = "amount", required = false) BigDecimal amount,
                       @RequestParam(value = "paymentMethod", required = false) Payments.PaymentMethod method,
                       @RequestParam(value = "note", required = false) String note,
                       RedirectAttributes ra) {
        final String actor = getActorName();
        int ok = 0, fail = 0;
        if (ids == null || ids.isEmpty()) {
            ra.addFlashAttribute("message", "Chưa chọn hóa đơn.");
            return "redirect:/admin/invoicesDetail";
        }

        for (Long id : ids) {
            Invoice inv = invoiceRepo.findById(id).orElse(null);
            if (inv == null) continue;

            try {
                switch (action) {
                    case "confirm_paid" -> confirmOrderOnly(inv, note, actor);

                    case "ship" -> {
                        if (isAllowed(inv.getStatus(), shipping)) {
                            inv.setStatus(shipping);
                            inv.setNote(append(inv.getNote(), "[" + actor + "] Chuyển giao hàng"));
                            invoiceRepo.save(inv);
                        }
                    }

                    case "deliver" -> {
                        if (isAllowed(inv.getStatus(), Invoice.InvoiceStatus.delivered)) {
                            inv.setStatus(Invoice.InvoiceStatus.delivered);
                            inv.setNote(append(inv.getNote(), "[" + actor + "] Giao thành công!"));

                            Payments p = getPayment(inv.getId());
                            if (p == null) {
                                p = Payments.builder()
                                        .invoice(inv)
                                        .amount(inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO)
                                        .method(Payments.PaymentMethod.cash)
                                        .status(Payments.PaymentStatus.completed)
                                        .note("[Sync] Delivered (COD) → completed")
                                        .build();
                                paymentRepo.save(p);
                            } else if (p.getMethod() == Payments.PaymentMethod.cash) {
                                setPaymentStatus(p, Payments.PaymentStatus.completed, "[Sync] Delivered (COD) → completed");
                            }

                            invoiceRepo.save(inv);
                        }
                    }

                    case "cancel" -> {
                        if (isAllowed(inv.getStatus(), cancelled)) {
                            Invoice.InvoiceStatus prev = inv.getStatus();

                            if (prev == Invoice.InvoiceStatus.confirmed || prev == Invoice.InvoiceStatus.shipping) {
                                inventoryService.increaseForInvoice(inv.getId());
                            }

                            inv.setStatus(cancelled);
                            inv.setNote(append(inv.getNote(),
                                    "[" + actor + "] Hủy đơn" + (note != null && !note.isBlank() ? ": " + note : "")));

                            Payments p = getPayment(inv.getId());
                            if (p == null) {
                                p = Payments.builder()
                                        .invoice(inv)
                                        .amount(inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO)
                                        .method(Payments.PaymentMethod.cash)
                                        .status(Payments.PaymentStatus.failed)
                                        .note("[Sync] Cancelled (assume COD, no payment existed) → failed")
                                        .build();
                                paymentRepo.save(p);
                            } else if (isCOD(p)) {
                                setPaymentStatus(p, Payments.PaymentStatus.failed, "[Sync] Cancelled (COD) → failed");
                            } else if (isEWallet(p)) {
                                setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Cancelled (e_wallet) → pending");
                            } else {
                                setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Cancelled (prepaid) → pending");
                            }

                            invoiceRepo.save(inv);
                        }
                    }

                    case "fail_delivery" -> {
                        if (isAllowed(inv.getStatus(), returned)) {
                            inventoryService.increaseForInvoice(inv.getId());

                            inv.setStatus(returned);
                            inv.setNote(append(inv.getNote(),
                                    "[" + actor + "] Giao hàng thất bại" + (note != null && !note.isBlank() ? ": " + note : "")));

                            Payments p = getPayment(inv.getId());
                            if (p == null) {
                                p = Payments.builder()
                                        .invoice(inv)
                                        .amount(inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO)
                                        .method(Payments.PaymentMethod.cash)
                                        .status(Payments.PaymentStatus.failed)
                                        .note("[Sync] Delivery failed (assume COD) → failed")
                                        .build();
                                paymentRepo.save(p);
                            } else if (isCOD(p)) {
                                setPaymentStatus(p, Payments.PaymentStatus.failed, "[Sync] Delivery failed (COD) → failed");
                            } else {
                                setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Delivery failed (prepaid) → pending");
                            }

                            invoiceRepo.save(inv);
                        }
                    }

                    case "confirm_refund" -> {
                        Payments p = getPayment(inv.getId());
                        boolean okStatus = inv.getStatus() == Invoice.InvoiceStatus.cancelled
                                || inv.getStatus() == Invoice.InvoiceStatus.returned;

                        if (p != null
                                && p.getMethod() == Payments.PaymentMethod.e_wallet
                                && okStatus
                                && p.getStatus() == Payments.PaymentStatus.pending) {

                            setPaymentStatus(p, Payments.PaymentStatus.refunded,
                                    "[" + actor + "] Xác nhận hoàn tiền" + (note != null && !note.isBlank() ? ": " + note : ""));
                            invoiceRepo.save(inv);
                        }
                    }

                    default -> { }
                }

                ok++;
            } catch (Exception ignored) {
                fail++;
            }
        }

        if (ok > 0) ra.addFlashAttribute("success", "Đã thực hiện \"" + action + "\" cho " + ok + "/" + ids.size() + " hóa đơn.");
        if (fail > 0) ra.addFlashAttribute("error", "Lỗi " + fail + "/" + ids.size() + " hóa đơn. Vui lòng kiểm tra.");
        Long firstId = ids.get(0);
        return "redirect:/admin/invoices/" + firstId;
    }
// hiển thị tên người xác nhận đơn
private String getActorName() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated()) return "Admin";

    String loginId = auth.getName(); // có thể là email hoặc phone

    Users u = userDao.findByEmailOrPhone(loginId).orElse(null);
    if (u == null) return loginId;

    String fullName = u.getFullName();
    return (fullName != null && !fullName.isBlank()) ? fullName : loginId;
}

    private String appendUser(String oldNote, String extra) {
        String base = (oldNote == null) ? "" : oldNote.trim();
        if (!base.isEmpty() && !base.endsWith(" ")) base += " ";
        return base + extra;
    }


    // kết thúc



    // =========================================================
    // ✅ KHUYẾN MÃI THEO SẢN PHẨM: 2 HÀM RIÊNG BIỆT
    // =========================================================

    /**
     * (A) Build map KM theo productDetailId.
     * - ✅ Lấy từ InvoiceDetail đã lưu (giữ lịch sử khuyến mãi)
     * - Map value là PromoVm (có getCode()) để HTML dùng ${promo.code} không bị lỗi/không bị trắng.
     */
    private PromotionMaps buildPromotionMaps(List<InvoiceDetail> details, LocalDateTime at) {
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
                Promotion promo = d.getPromotion();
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
                        lineDiscount = promotionDiscountValue;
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

                PromoVm vm = new PromoVm(code);

                promotionInfoMap.put(pdid, vm);
                promotionDiscountMap.put(pdid, lineDiscount);
                totalPromotionDiscount = totalPromotionDiscount.add(lineDiscount);

            } catch (Exception e) {
                // ✅ không crash view
                System.out.println("⚠️ Promotion map error: " + e.getMessage());
            }
        }

        return new PromotionMaps(promotionInfoMap, promotionDiscountMap, totalPromotionDiscount);
    }

    /**
     * (B) Tính tiền giảm cho 1 dòng theo Promotion.
     * - An toàn enum type: percentage / fixed_amount (hoặc các biến thể).
     */
    private BigDecimal calcPromotionDiscount(PromotionDetail pd, InvoiceDetail line) {
        if (pd == null || line == null) return BigDecimal.ZERO;

        BigDecimal unitPrice = line.getUnitPrice() == null ? BigDecimal.ZERO : line.getUnitPrice();
        int qty = line.getQuantity() == null ? 0 : line.getQuantity();
        if (qty <= 0) return BigDecimal.ZERO;

        BigDecimal base = unitPrice.multiply(BigDecimal.valueOf(qty));

        Promotion promo = pd.getPromotion();
        if (promo == null) return BigDecimal.ZERO;

        String type = "";
        try {
            type = (promo.getPromotionType() == null) ? "" : promo.getPromotionType().name().toLowerCase();
        } catch (Exception ignore) {}

        BigDecimal value = BigDecimal.ZERO;
        try {
            value = (promo.getDiscountValue() == null) ? BigDecimal.ZERO : promo.getDiscountValue();
        } catch (Exception ignore) {}

        BigDecimal discount = BigDecimal.ZERO;

        if (type.contains("percent")) {
            // percentage
            discount = base.multiply(value).divide(BigDecimal.valueOf(100));
        } else if (type.contains("fixed")) {
            // fixed_amount
            discount = value;
        } else {
            // chưa xử lý buy_x_get_y
            discount = BigDecimal.ZERO;
        }

        if (discount.signum() < 0) discount = BigDecimal.ZERO;
        if (discount.compareTo(base) > 0) discount = base;
        return discount;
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

    // =========================================================

    private static final Map<Invoice.InvoiceStatus, Set<Invoice.InvoiceStatus>> ALLOWED =
            new EnumMap<>(Invoice.InvoiceStatus.class);

    static {
        ALLOWED.put(Invoice.InvoiceStatus.pending, Set.of(confirmed, shipping, cancelled));
        ALLOWED.put(Invoice.InvoiceStatus.confirmed, Set.of(shipping, cancelled));
        ALLOWED.put(shipping, Set.of(delivered, returned));
        ALLOWED.put(Invoice.InvoiceStatus.delivered, Set.of());
        ALLOWED.put(returned, Set.of());
        ALLOWED.put(cancelled, Set.of());
    }

    private void confirmOrderOnly(Invoice inv, String note, String actor) {
        if (inv.getStatus() != Invoice.InvoiceStatus.pending) return;

        inv.setStatus(Invoice.InvoiceStatus.confirmed);
        inv.setNote(append(inv.getNote(),
                "[" + actor + "] Xác nhận đơn" + (note != null && !note.isBlank() ? ": " + note : "")));

        boolean alreadyMinus = inv.getNote() != null && inv.getNote().contains("[STOCK-]");
        Payments p = getPayment(inv.getId());
        boolean isCOD = (p == null) || p.getMethod() == Payments.PaymentMethod.cash;

        if (isCOD && !alreadyMinus) {
            inventoryService.decreaseForInvoice(inv.getId());
            inv.setNote(append(inv.getNote(), "[STOCK-]"));
            if (p != null) setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Confirmed (COD) → pending");
        }

        invoiceRepo.save(inv);

        try {
            if (p != null && p.getStatus() == Payments.PaymentStatus.completed) {
                sendOrderSuccessEmail(inv.getId(), p.getMethod());
            }
        } catch (Exception e) {
            System.err.println("Lỗi khi gửi email thông báo đơn hàng: " + e.getMessage());
            e.printStackTrace();
        }
    }


    private void sendOrderSuccessEmail(Long invoiceId, Payments.PaymentMethod paymentMethod) {
        try {
            Invoice inv = invoiceRepo.findById(invoiceId).orElse(null);
            if (inv == null) return;

            String invoiceCode = inv.getCode();
            BigDecimal totalAmount = inv.getTotalAmount();
            if (totalAmount == null) totalAmount = BigDecimal.ZERO;

            String customerName = "Khách lẻ";
            if (inv.getCustomer() != null && inv.getCustomer().getName() != null) {
                customerName = inv.getCustomer().getName();
            } else if (inv.getRecipientName() != null) {
                customerName = inv.getRecipientName();
            }

            String totalAmountFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", totalAmount.longValue());

            LocalDateTime createdAt = LocalDateTime.now();
            Payments p = getPayment(inv.getId());
            if (p != null && p.getCreatedAt() != null) {
                createdAt = p.getCreatedAt();
            }
            var formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.forLanguageTag("vi-VN"));
            String orderDate = createdAt.format(formatter);

            String paymentMethodStr = paymentMethod != null ? paymentMethod.name() : "cash";

            List<InvoiceDetail> details = inv.getDetails();
            if (details == null) details = new ArrayList<>();

            StringBuilder itemsHtml = new StringBuilder();
            for (InvoiceDetail detail : details) {
                String productName = detail.getProductDetail().getProduct().getName();
                Integer quantity = detail.getQuantity();
                BigDecimal unitPrice = detail.getUnitPrice();
                BigDecimal lineTotal = detail.getLineTotal();

                if (unitPrice == null) unitPrice = BigDecimal.ZERO;
                if (lineTotal == null) lineTotal = BigDecimal.ZERO;

                String color = detail.getProductDetail().getColor() != null ? detail.getProductDetail().getColor().getName() : null;
                String size = detail.getProductDetail().getSize() != null ? detail.getProductDetail().getSize().getName() : null;

                StringBuilder productNameFull = new StringBuilder(productName);
                if (color != null && !color.trim().isEmpty()) productNameFull.append(" - ").append(color);
                if (size != null && !size.trim().isEmpty()) productNameFull.append(" - Size ").append(size);

                String unitPriceFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", unitPrice.longValue());
                String lineTotalFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", lineTotal.longValue());

                itemsHtml.append("<div class='item-row'>")
                        .append("<strong>").append(escapeHtml(productNameFull.toString())).append("</strong><br>")
                        .append("Số lượng: ").append(quantity)
                        .append(" × ").append(unitPriceFormatted)
                        .append(" = <strong style='color: #28a745;'>").append(lineTotalFormatted).append("</strong>")
                        .append("</div>");
            }

            emailService.sendOrderSuccessNotification(
                    "meta.shop.officia@gmail.com",
                    invoiceCode,
                    customerName,
                    totalAmountFormatted,
                    paymentMethodStr,
                    orderDate,
                    itemsHtml.toString()
            );

            System.out.println("✅ Đã gửi email thông báo đơn hàng " + invoiceCode + " thành công đến shop");
        } catch (Exception e) {
            System.err.println("❌ Lỗi khi gửi email thông báo đơn hàng " + invoiceId + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private Payments getPayment(Long invoiceId) {
        return paymentRepo.findByInvoice_Id(invoiceId).orElse(null);
    }

    private void setPaymentStatus(Payments p, Payments.PaymentStatus st, String note) {
        if (p == null) return;
        p.setStatus(st);
        if (note != null && !note.isBlank()) p.setNote(append(p.getNote(), note));
        paymentRepo.save(p);
    }

    private boolean isCOD(Payments p) {
        return p != null && p.getMethod() == Payments.PaymentMethod.cash;
    }

    private boolean isEWallet(Payments p) {
        return p != null && p.getMethod() == Payments.PaymentMethod.e_wallet;
    }

    private boolean isAllowed(Invoice.InvoiceStatus from, Invoice.InvoiceStatus to) {
        return from != null && to != null && ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    private String append(String old, String extra) {
        if (extra == null || extra.isBlank()) return old;
        return (old == null || old.isBlank()) ? extra : old + "\n" + extra;
    }

    private void syncPaymentWithInvoice(Invoice inv, Invoice.InvoiceStatus toStatus, String extraNote) {
        Payments p = paymentRepo.findByInvoice_Id(inv.getId()).orElse(null);

        switch (toStatus) {
            case confirmed -> {
                if (p != null && p.getMethod() == Payments.PaymentMethod.e_wallet
                        && p.getStatus() == Payments.PaymentStatus.pending) {
                    p.setNote(append(p.getNote(), "[Sync] confirmed → – chờ đối soát"));
                    paymentRepo.save(p);
                }
            }
            case delivered -> {
                Payments pa = paymentRepo.findByInvoice_Id(inv.getId()).orElse(null);

                if (pa == null) {
                    pa = Payments.builder()
                            .invoice(inv)
                            .amount(inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO)
                            .method(Payments.PaymentMethod.cash)
                            .status(Payments.PaymentStatus.completed)
                            .note("[Sync] Delivered (COD) → completed")
                            .build();
                    paymentRepo.save(pa);
                } else if (pa.getMethod() == Payments.PaymentMethod.cash) {
                    setPaymentStatus(pa, Payments.PaymentStatus.completed, "[Sync] Delivered (COD) → completed");
                }
            }
            case cancelled -> {
                if (p == null) {
                    p = Payments.builder()
                            .invoice(inv)
                            .amount(inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO)
                            .method(Payments.PaymentMethod.cash)
                            .status(Payments.PaymentStatus.failed)
                            .note("[Sync] Cancelled (assume COD, no payment existed) → failed")
                            .build();
                    paymentRepo.save(p);
                } else {
                    if (p.getMethod() == Payments.PaymentMethod.cash) {
                        p.setStatus(Payments.PaymentStatus.failed);
                        p.setNote(append(p.getNote(), "[Sync] Cancelled (COD) → failed"));
                    } else if (p.getMethod() == Payments.PaymentMethod.e_wallet) {
                        p.setStatus(Payments.PaymentStatus.pending);
                        p.setNote(append(p.getNote(), "[Sync] Cancelled (e_wallet) → pending"));
                    } else {
                        p.setStatus(Payments.PaymentStatus.pending);
                        p.setNote(append(p.getNote(), "[Sync] Cancelled (prepaid) → pending"));
                    }
                    paymentRepo.save(p);
                }
            }
            case returned -> {
                if (p != null) {
                    p.setStatus(Payments.PaymentStatus.refunded);
                    p.setNote(append(p.getNote(), "[Sync] Returned → refunded"));
                    paymentRepo.save(p);
                }
            }
            default -> { }
        }

        if (extraNote != null && !extraNote.isBlank()) {
            inv.setNote(append(inv.getNote(), extraNote));
        }
    }
}
