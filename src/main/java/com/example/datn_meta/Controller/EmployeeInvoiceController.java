package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Repository.PromotionDetailRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.VoucherService;
import com.example.datn_meta.inventory.InventoryServiceImpl;
import com.example.datn_meta.inventory.InventoryServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import java.time.LocalDateTime;

@Controller
@RequestMapping("/employee/invoices")
public class EmployeeInvoiceController {
    @Autowired
    private VoucherService voucherService;
    @Autowired
    private PromotionDetailRepository promotionDetailRepo;
    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private UserDao userDao;

    @Autowired
    private InventoryServiceImpl inventoryService; // giống admin

    // ================== LIST ==================
    @GetMapping
    public String listInvoices(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Payments.PaymentMethod payMethod,   // ✅ Hình thức thanh toán
            @RequestParam(required = false) Payments.PaymentStatus payStatus,   // ✅ Trạng thái thanh toán
            @RequestParam(required = false) Invoice.InvoiceStatus status,       // ✅ Trạng thái đơn
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month,
            @RequestParam(defaultValue = "0") Integer page,
            Model model,
            Principal principal
    ) {

        // Lấy fullname nhân viên
        if (principal != null) {
            String loginId = principal.getName();
            Users u = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (u != null) model.addAttribute("fullName", u.getFullName());
        }

        // Lấy toàn bộ hóa đơn
        List<Invoice> filtered = invoiceRepository.findAll();

        // Lọc tab
        if (tab == null || tab.isBlank()) tab = "online";
        if ("online".equalsIgnoreCase(tab)) {
            filtered.removeIf(i -> i.getOrderType() != Invoice.OrderType.online);
        } else if ("offline".equalsIgnoreCase(tab)) {
            filtered.removeIf(i -> i.getOrderType() != Invoice.OrderType.offline);
        }

        // Tìm kiếm
        if (q != null && !q.isBlank()) {
            String keyword = q.trim().toLowerCase();
            filtered.removeIf(i -> {
                String code = (i.getCode() == null) ? "" : i.getCode().toLowerCase();
                String name = (i.getRecipientName() == null) ? "" : i.getRecipientName().toLowerCase();
                return !(code.contains(keyword) || name.contains(keyword));
            });
        }

        // ✅ Lọc hình thức thanh toán (cash / e_wallet / ...)
        // Giống admin: join payments, có ít nhất 1 payment có method đúng thì giữ lại
        if (payMethod != null) {
            filtered.removeIf(inv ->
                    inv.getPayments() == null || inv.getPayments().isEmpty()
                            || inv.getPayments().stream().noneMatch(p -> p != null && p.getMethod() == payMethod)
            );
        }

        // ✅ Lọc trạng thái thanh toán (pending/completed/refunded)
        // Bạn đang dùng inv.getPaymentStatus() (computed) nên giữ nguyên
        if (payStatus != null) {
            filtered.removeIf(i -> i.getPaymentStatus() != payStatus);
        }

        // Lọc trạng thái hóa đơn
        if (status != null) {
            filtered.removeIf(i -> i.getStatus() != status);
        }

        // Lọc ngày
        try {
            if (from != null && !from.isBlank()) {
                LocalDate f = LocalDate.parse(from);
                filtered.removeIf(i ->
                        i.getTransactionDate() == null ||
                                i.getTransactionDate().toLocalDate().isBefore(f));
            }

            if (to != null && !to.isBlank()) {
                LocalDate t = LocalDate.parse(to);
                filtered.removeIf(i ->
                        i.getTransactionDate() == null ||
                                i.getTransactionDate().toLocalDate().isAfter(t));
            }
        } catch (Exception ignored) { }

        // Lọc tháng yyyy-MM
        if (month != null && !month.isBlank()) {
            filtered.removeIf(inv -> {
                if (inv.getTransactionDate() == null) return true;
                String mm = inv.getTransactionDate().toLocalDate().toString().substring(0, 7);
                return !mm.equals(month);
            });
        }

        // ===== SẮP XẾP ĐƠN MỚI NHẤT LÊN TRÊN =====
        filtered.sort((i1, i2) -> {
            if (i1.getTransactionDate() == null && i2.getTransactionDate() == null) return 0;
            if (i1.getTransactionDate() == null) return 1;  // null xuống dưới
            if (i2.getTransactionDate() == null) return -1;
            return i2.getTransactionDate().compareTo(i1.getTransactionDate()); // DESC
        });

        // Phân trang thủ công
        Pageable pageable = PageRequest.of(page, 10, Sort.by("id").descending());
        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), filtered.size());

        List<Invoice> subList = start >= filtered.size() ? List.of() : filtered.subList(start, end);
        Page<Invoice> pageData = new PageImpl<>(subList, pageable, filtered.size());

        // Trả dữ liệu ra view
        model.addAttribute("invoices", pageData);
        model.addAttribute("tab", tab);
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        model.addAttribute("payStatus", payStatus);
        model.addAttribute("payMethod", payMethod); // ✅ thêm để view giữ selected
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("month", month);

        model.addAttribute("allStatuses", Invoice.InvoiceStatus.values());
        model.addAttribute("allPaymentStatuses", Payments.PaymentStatus.values());
        model.addAttribute("paymentMethods", Payments.PaymentMethod.values()); // ✅ giống admin

        return "employee/invoices";
    }




    // ================== DETAIL ==================
    @GetMapping("/detail/{id}")
    @Transactional(readOnly = true)
    public String detail(@PathVariable Long id, Model model, Principal principal) {

        Invoice inv = invoiceRepository.findById(id).orElse(null);
        if (inv == null) return "redirect:/employee/invoices";

        // fullname staff
        if (principal != null) {
            String login = principal.getName();
            Users u = userDao.findByEmailOrPhone(login).orElse(null);
            if (u != null) model.addAttribute("fullName", u.getFullName());
        }

        // payment
        Payments latest = paymentRepository.findByInvoice_Id(id).orElse(null);
        model.addAttribute("payment", latest);

        // details
        List<InvoiceDetail> details = (inv.getDetails() != null) ? inv.getDetails() : Collections.emptyList();
        model.addAttribute("details", details);

        // subtotal
        BigDecimal subtotal = inv.getLineTotal();
        if (subtotal == null) {
            subtotal = details.stream()
                    .map(InvoiceDetail::getLineTotal)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        if (subtotal == null) subtotal = BigDecimal.ZERO;

        // shipping + total
        BigDecimal shipping = inv.getShippingFee() == null ? BigDecimal.ZERO : inv.getShippingFee();
        BigDecimal total = inv.getTotalAmount() == null ? BigDecimal.ZERO : inv.getTotalAmount();

        // createdAt
        LocalDateTime createdAt = null;
        try { createdAt = inv.getTransactionDate(); } catch (Exception ignore) {}
        if (createdAt == null) {
            createdAt = details.stream()
                    .map(InvoiceDetail::getCreateDate)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(LocalDateTime.now());
        }

        // voucherDiscount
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
                    if (voucherDiscount.compareTo(subtotal) > 0) voucherDiscount = subtotal;
                }
            }
        } catch (Exception ignore) { voucherDiscount = BigDecimal.ZERO; }

        // originalShipping + shippingDiscount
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

        // promotion maps
        PromotionMaps promoMaps = buildPromotionMaps(details, createdAt);

        // ✅ add model cho view staff
        model.addAttribute("invoice", inv);
        model.addAttribute("subtotal", subtotal);
        model.addAttribute("shipping", shipping);
        model.addAttribute("total", total);

        model.addAttribute("voucher", inv.getVoucher());
        model.addAttribute("voucherDiscount", voucherDiscount);
        model.addAttribute("originalShipping", originalShipping);
        model.addAttribute("shippingDiscount", shippingDiscount);

        model.addAttribute("promotionInfoMap", promoMaps.promotionInfoMap);
        model.addAttribute("promotionDiscountMap", promoMaps.promotionDiscountMap);
        model.addAttribute("totalPromotionDiscount", promoMaps.totalPromotionDiscount);

        model.addAttribute("transactionDate", createdAt);

        return "employee/invoice-detail";
    }




    // ================== UPDATE (EMPLOYEE) – dùng chung logic với ADMIN ==================
    @PostMapping("/update/{id}")
    @Transactional
    public String updateStatus(
            @PathVariable Long id,
            @RequestParam("action") String action,
            @RequestParam(required = false) String note,
            RedirectAttributes ra
    ) {
        // 1) lấy hóa đơn trước
        Invoice inv = invoiceRepository.findById(id).orElse(null);
        if (inv == null) {
            ra.addFlashAttribute("error", "Không tìm thấy hóa đơn.");
            return "redirect:/employee/invoices";
        }

        // 2) map action -> actionType (giống admin)
        String actionType = switch (action) {
            case "confirm"        -> "confirm_paid";
            case "shipping"       -> "ship";
            case "completed"      -> "deliver";
            case "cancel"         -> "cancel";
            case "fail_delivery"  -> "fail_delivery";
            case "confirm_refund" -> "confirm_refund";
            default -> "";
        };

        if (actionType.isBlank()) {
            ra.addFlashAttribute("error", "Hành động không hợp lệ.");
            return "redirect:/employee/invoices/detail/" + id;
        }

        // 3) lấy tên người thao tác
        String actor = getActorName();

        // 4) xử lý 1 lần duy nhất
        boolean ok = handleInvoiceAction(actionType, inv, null, null, note, actor);

        if (ok) ra.addFlashAttribute("success", "Đã cập nhật trạng thái đơn hàng.");
        else ra.addFlashAttribute("error", "Không thể cập nhật trạng thái. Vui lòng kiểm tra lại.");

        return "redirect:/employee/invoices/detail/" + id;
    }


    // ========================================================================
    //  PHẦN DƯỚI: COPY LOGIC GIỐNG ADMININVOICECONTROLLER (TRẠNG THÁI + PAYMENT + KHO)
    // ========================================================================

    private static final Map<Invoice.InvoiceStatus, Set<Invoice.InvoiceStatus>> ALLOWED =
            new EnumMap<>(Invoice.InvoiceStatus.class);

    static {
        // giống hệt admin
        ALLOWED.put(Invoice.InvoiceStatus.pending,
                Set.of(Invoice.InvoiceStatus.confirmed, Invoice.InvoiceStatus.shipping, Invoice.InvoiceStatus.cancelled));
        ALLOWED.put(Invoice.InvoiceStatus.confirmed,
                Set.of(Invoice.InvoiceStatus.shipping, Invoice.InvoiceStatus.cancelled));
        ALLOWED.put(Invoice.InvoiceStatus.shipping,
                Set.of(Invoice.InvoiceStatus.delivered, Invoice.InvoiceStatus.returned));
        ALLOWED.put(Invoice.InvoiceStatus.delivered, Set.of());
        ALLOWED.put(Invoice.InvoiceStatus.returned, Set.of());
        ALLOWED.put(Invoice.InvoiceStatus.cancelled, Set.of());
    }

    private boolean isAllowed(Invoice.InvoiceStatus from, Invoice.InvoiceStatus to) {
        Set<Invoice.InvoiceStatus> set = ALLOWED.get(from);
        return set != null && set.contains(to);
    }

    /** Hàm xử lý 1 hóa đơn – giống switch trong /admin/invoices/bulk */
    private boolean handleInvoiceAction(String action,
                                        Invoice inv,
                                        BigDecimal amount,
                                        Payments.PaymentMethod method,
                                        String note,
                                        String actor) {
        try {
            switch (action) {
                case "confirm_paid" -> confirmOrderOnly(inv, note, actor);

                case "ship" -> {
                    if (isAllowed(inv.getStatus(), Invoice.InvoiceStatus.shipping)) {
                        inv.setStatus(Invoice.InvoiceStatus.shipping);
                        inv.setNote(append(inv.getNote(), "[" + actor + "] Chuyển giao hàng"));
                        invoiceRepository.save(inv);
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
                            paymentRepository.save(p);
                        } else if (p.getMethod() == Payments.PaymentMethod.cash) {
                            setPaymentStatus(p, Payments.PaymentStatus.completed, "[Sync] Delivered (COD) → completed");
                        }

                        invoiceRepository.save(inv);
                    }
                }

                case "cancel" -> {
                    if (isAllowed(inv.getStatus(), Invoice.InvoiceStatus.cancelled)) {
                        Invoice.InvoiceStatus prev = inv.getStatus();

                        if (prev == Invoice.InvoiceStatus.confirmed || prev == Invoice.InvoiceStatus.shipping) {
                            inventoryService.increaseForInvoice(inv.getId());
                        }

                        inv.setStatus(Invoice.InvoiceStatus.cancelled);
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
                            paymentRepository.save(p);
                        } else if (isCOD(p)) {
                            setPaymentStatus(p, Payments.PaymentStatus.failed, "[Sync] Cancelled (COD) → failed");
                        } else if (isEWallet(p)) {
                            setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Cancelled (e_wallet) → pending");
                        } else {
                            setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Cancelled (prepaid) → pending");
                        }

                        invoiceRepository.save(inv);
                    }
                }

                case "fail_delivery" -> {
                    if (isAllowed(inv.getStatus(), Invoice.InvoiceStatus.returned)) {
                        inventoryService.increaseForInvoice(inv.getId());

                        inv.setStatus(Invoice.InvoiceStatus.returned);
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
                            paymentRepository.save(p);
                        } else if (isCOD(p)) {
                            setPaymentStatus(p, Payments.PaymentStatus.failed, "[Sync] Delivery failed (COD) → failed");
                        } else {
                            setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Delivery failed (prepaid) → pending");
                        }

                        invoiceRepository.save(inv);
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
                        invoiceRepository.save(inv);
                    }
                }

                default -> { }
            }

            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private String getActorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return "Employee";

        String loginId = auth.getName(); // email hoặc phone
        Users u = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (u == null) return loginId;

        String fullName = u.getFullName();
        return (fullName != null && !fullName.isBlank()) ? fullName : loginId;
    }

    // ============= CÁC HÀM PHỤ TRỢ GIỐNG ADMIN =============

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
            if (p != null) {
                setPaymentStatus(p, Payments.PaymentStatus.pending, "[Sync] Confirmed (COD) → pending");
            }
        }

        invoiceRepository.save(inv);
    }


    private Payments getPayment(Long invoiceId) {
        // tùy repo của bạn, điều chỉnh cho đúng
        return paymentRepository.findByInvoice_Id(invoiceId).orElse(null);
    }

    private boolean isCOD(Payments p) {
        return p != null && p.getMethod() == Payments.PaymentMethod.cash;
    }

    private boolean isEWallet(Payments p) {
        return p != null && p.getMethod() == Payments.PaymentMethod.e_wallet;
    }

    private void setPaymentStatus(Payments p, Payments.PaymentStatus status, String noteAppend) {
        if (p == null) return;
        p.setStatus(status);
        p.setNote(append(p.getNote(), noteAppend));
        paymentRepository.save(p);
    }

    private String append(String oldNote, String extra) {
        if (extra == null || extra.isBlank()) return oldNote;
        return (oldNote == null || oldNote.isBlank()) ? extra : oldNote + "\n" + extra;
    }

    // Stub cho employee – nếu admin đã có service gửi email thì bạn có thể inject vào dùng chung
    private void sendOrderSuccessEmail(Long invoiceId, Payments.PaymentMethod method) {
        // TODO: nếu cần có thể implement giống Admin ở đây
    }

    /**
     * ✅ Lấy thông tin khuyến mãi từ InvoiceDetail đã lưu (giữ lịch sử khuyến mãi)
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

    private BigDecimal calcPromotionDiscount(PromotionDetail pd, InvoiceDetail line) {
        if (pd == null || line == null) return BigDecimal.ZERO;

        BigDecimal unitPrice = line.getUnitPrice() == null ? BigDecimal.ZERO : line.getUnitPrice();
        int qty = line.getQuantity() == null ? 0 : line.getQuantity();
        if (qty <= 0) return BigDecimal.ZERO;

        BigDecimal base = unitPrice.multiply(BigDecimal.valueOf(qty));

        Promotion promo = pd.getPromotion();
        if (promo == null) return BigDecimal.ZERO;

        String type = "";
        try { type = (promo.getPromotionType() == null) ? "" : promo.getPromotionType().name().toLowerCase(); }
        catch (Exception ignore) {}

        BigDecimal value = BigDecimal.ZERO;
        try { value = (promo.getDiscountValue() == null) ? BigDecimal.ZERO : promo.getDiscountValue(); }
        catch (Exception ignore) {}

        BigDecimal discount = BigDecimal.ZERO;

        if (type.contains("percent")) {
            discount = base.multiply(value).divide(BigDecimal.valueOf(100));
        } else if (type.contains("fixed")) {
            // ✅ thường fixed là giảm theo 1 SP => nhân qty
            discount = value.multiply(BigDecimal.valueOf(qty));
        } else {
            discount = BigDecimal.ZERO;
        }

        if (discount.signum() < 0) discount = BigDecimal.ZERO;
        if (discount.compareTo(base) > 0) discount = base;
        return discount;
    }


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
