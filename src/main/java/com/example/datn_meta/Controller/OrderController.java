package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.*;
import com.example.datn_meta.Service.*;
import com.example.datn_meta.inventory.InventoryTxFacade;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
@RequestMapping("/orders")
public class OrderController {
    private final InvoiceRepository invoiceRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final PaymentRepository paymentRepo;
    private final UserDao userDao;
    private final CustomerService customerService;
    private final VoucherService voucherService;
    private final InventoryTxFacade inventoryTxFacade;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    @GetMapping
    public String account(@AuthenticationPrincipal Object principal,
                          @RequestParam(defaultValue="0") int page,
                          @RequestParam(required=false) String tab, HttpServletRequest req,
                          Model model) {
        Users u = resolveUser(principal);
        if (u == null) return "redirect:/auth/login";
        Customers c = customerService.getOrCreateFor(u);
        CsrfToken token = (CsrfToken) req.getAttribute("_csrf");
        if (token != null) {
            model.addAttribute("_csrf", token);
        }

        model.addAttribute("user", u);
        Page<Invoice> orders = invoiceRepo.findAllByCustomer_Id(
                c.getId(),
                PageRequest.of(page, 10, Sort.by(Sort.Direction.DESC, "id"))
        );
        model.addAttribute("orders", orders);
        return "App/account_orders";
    }

    @GetMapping("/{id}")
    public String view(@PathVariable Long id,
                       @AuthenticationPrincipal Object principal,
                       Model model) {
        Users u = resolveUser(principal);
        if (u == null) return "redirect:/auth/login";

        Invoice inv = invoiceRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!inv.getCustomer().getUser().getUserId().equals(u.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        var details = invoiceDetailRepo.findByInvoice_Id(id);
        var payment = paymentRepo.findByInvoice_Id(id).orElse(null);

        // Lấy thông tin khuyến mãi cho từng biến thể sản phẩm (product_detail)
        // Promotion chỉ áp dụng cho các biến thể được chọn trong Promotion_Detail
        java.util.Map<Long, java.util.Map<String, Object>> promotionInfoMap = new java.util.HashMap<>();

        // Lấy promotion info cho từng detail
        for (com.example.datn_meta.Entity.InvoiceDetail detail : details) {
            Long productDetailId = detail.getProductDetail().getId();
            System.out.println("=== Checking promotion for product_detail_id: " + productDetailId + " ===");

            try {
                // Kiểm tra xem có bản ghi trong Promotion_Detail không
                String checkQuery = "SELECT COUNT(*) FROM Promotion_Detail WHERE id_product_detail = ?";
                Long count = ((Number) entityManager.createNativeQuery(checkQuery)
                        .setParameter(1, productDetailId)
                        .getSingleResult()).longValue();
                System.out.println("Promotion_Detail count for product_detail_id " + productDetailId + ": " + count);

                if (count > 0) {
                    // Lấy promotion đang active và trong thời gian hiệu lực
                    String promoQuery =
                            "SELECT TOP 1 p.promotion_id, p.promotion_type, p.discount_value, p.description, p.promotion_name " +
                                    "FROM Promotion_Detail pd " +
                                    "JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                                    "WHERE pd.id_product_detail = ? " +
                                    "AND p.status = 'active' " +
                                    "AND GETDATE() >= p.start_date " +
                                    "AND GETDATE() <= p.end_date " +
                                    "ORDER BY p.start_date DESC";

                    System.out.println("Executing query: " + promoQuery);
                    System.out.println("With parameter: product_detail_id = " + productDetailId);

                    @SuppressWarnings("unchecked")
                    java.util.List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                            .setParameter(1, productDetailId)
                            .getResultList();

                    System.out.println("Query returned " + (promoResults != null ? promoResults.size() : 0) + " results");

                    // Nếu không tìm thấy promotion đang active, thử lấy promotion gần nhất (không check ngày)
                    if (promoResults == null || promoResults.isEmpty()) {
                        System.out.println("No active promotion found, trying fallback query...");
                        String fallbackQuery =
                                "SELECT TOP 1 p.promotion_id, p.promotion_type, p.discount_value, p.description, p.promotion_name " +
                                        "FROM Promotion_Detail pd " +
                                        "JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                                        "WHERE pd.id_product_detail = ? " +
                                        "AND p.status = 'active' " +
                                        "ORDER BY p.start_date DESC";

                        @SuppressWarnings("unchecked")
                        java.util.List<Object[]> fallbackResults = entityManager.createNativeQuery(fallbackQuery)
                                .setParameter(1, productDetailId)
                                .getResultList();
                        promoResults = fallbackResults;
                        System.out.println("Fallback query returned " + (fallbackResults != null ? fallbackResults.size() : 0) + " results");
                    }

                    if (promoResults != null && !promoResults.isEmpty()) {
                        Object[] prow = promoResults.get(0);
                        java.util.Map<String, Object> promoInfo = new java.util.HashMap<>();
                        promoInfo.put("id", prow[0]);
                        String promoType = prow[1] != null ? prow[1].toString() : null;
                        promoInfo.put("type", promoType);
                        promoInfo.put("value", prow[2]);
                        promoInfo.put("description", prow[3] != null ? prow[3].toString() : null);
                        promoInfo.put("name", prow[4] != null ? prow[4].toString() : null);

                        // Format display text cho buy_x_get_y: "Mua X được Tặng Y"
                        if ("buy_x_get_y".equalsIgnoreCase(promoType)) {
                            java.math.BigDecimal xValue = (java.math.BigDecimal) prow[2];
                            int x = xValue != null ? xValue.intValue() : 0;
                            String desc = prow[3] != null ? prow[3].toString().trim() : "Tặng 1";

                            // Extract Y từ description (ví dụ: "Tặng 1" -> "1", "Tặng 2" -> "2")
                            String y = "1"; // Default
                            if (desc != null && !desc.isEmpty()) {
                                // Tìm số trong description sau từ "Tặng"
                                java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("(?i)Tặng\\s*(\\d+)");
                                java.util.regex.Matcher matcher = pattern.matcher(desc);
                                if (matcher.find()) {
                                    y = matcher.group(1);
                                }
                            }

                            promoInfo.put("displayText", "Mua " + x + " được Tặng " + y);
                            System.out.println("Formatted buy_x_get_y: X=" + x + ", Y=" + y + ", displayText=" + promoInfo.get("displayText"));
                        }

                        // Tính giá khuyến mãi cho percentage và fixed_amount
                        if (detail.getProductDetail() != null && detail.getProductDetail().getPrice() != null) {
                            java.math.BigDecimal originalPrice = detail.getProductDetail().getPrice();
                            java.math.BigDecimal discountValue = (java.math.BigDecimal) prow[2];

                            promoInfo.put("originalPrice", originalPrice);

                            if ("percentage".equalsIgnoreCase(promoType) && discountValue != null) {
                                java.math.BigDecimal hundred = new java.math.BigDecimal("100");
                                java.math.BigDecimal factor = hundred.subtract(discountValue).max(java.math.BigDecimal.ZERO)
                                        .divide(hundred, 2, java.math.RoundingMode.HALF_UP);
                                java.math.BigDecimal discountedPrice = originalPrice.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
                                promoInfo.put("discountedPrice", discountedPrice);
                            } else if ("fixed_amount".equalsIgnoreCase(promoType) && discountValue != null) {
                                java.math.BigDecimal discountedPrice = originalPrice.subtract(discountValue);
                                // Chỉ lưu nếu giá sau giảm >= 100k
                                java.math.BigDecimal minimumPrice = new java.math.BigDecimal("100000");
                                if (discountedPrice.compareTo(minimumPrice) >= 0) {
                                    promoInfo.put("discountedPrice", discountedPrice.setScale(2, java.math.RoundingMode.HALF_UP));
                                } else {
                                    // Không áp dụng khuyến mãi (giá sau giảm < 100k)
                                    promoInfo.put("discountedPrice", null);
                                }
                            } else {
                                // buy_x_get_y hoặc loại khác - không giảm giá
                                promoInfo.put("discountedPrice", null);
                            }
                        }

                        promotionInfoMap.put(productDetailId, promoInfo);
                        System.out.println("✅ Found promotion for product detail " + productDetailId + ": " + promoInfo);
                    } else {
                        System.out.println("❌ No promotion found for product detail " + productDetailId);
                    }
                } else {
                    System.out.println("❌ No Promotion_Detail record found for product_detail_id " + productDetailId);
                }
            } catch (Exception e) {
                System.err.println("❌ Error getting promotion info for product detail " + productDetailId + ": " + e.getMessage());
                e.printStackTrace();
            }
        }

        System.out.println("=== Total promotions found: " + promotionInfoMap.size() + " ===");

        // Tính toán subtotal và discount giống như InvoiceController
        java.math.BigDecimal subtotal = inv.getLineTotal();
        if (subtotal == null) {
            subtotal = details.stream()
                    .map(com.example.datn_meta.Entity.InvoiceDetail::getLineTotal)
                    .filter(java.util.Objects::nonNull)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        }

        java.math.BigDecimal shipping = inv.getShippingFee() == null ? java.math.BigDecimal.ZERO : inv.getShippingFee();
        java.math.BigDecimal total = inv.getTotalAmount() == null ? java.math.BigDecimal.ZERO : inv.getTotalAmount();

        // Tính toán discount từ voucher nếu có
        java.math.BigDecimal discount = java.math.BigDecimal.ZERO;
        if (inv.getVoucher() != null && subtotal != null) {
            // Nếu voucher là freeship, không tính discount
            if (inv.getVoucher().getType() != null && inv.getVoucher().getType().name().equalsIgnoreCase("freeship")) {
                discount = java.math.BigDecimal.ZERO;
            } else {
                discount = voucherService.calcDiscount(inv.getVoucher(), subtotal);
            }
        } else {
            // Nếu không có voucher, tính discount từ công thức: subtotal - total + shipping
            discount = subtotal.subtract(total).add(shipping);
            if (discount.signum() < 0) discount = java.math.BigDecimal.ZERO;
        }

        // Tính toán shipping fee ban đầu (trước khi giảm) để hiển thị freeship discount
        java.math.BigDecimal originalShipping = java.math.BigDecimal.ZERO;
        if (inv.getOrderType() == Invoice.OrderType.online && subtotal != null) {
            // Shipping fee ban đầu: 30,000 nếu subtotal < 2,000,000, ngược lại là 0
            originalShipping = subtotal.compareTo(new java.math.BigDecimal("2000000")) >= 0
                    ? java.math.BigDecimal.ZERO
                    : new java.math.BigDecimal("30000");
        }

        // Tính số tiền giảm shipping (nếu có)
        java.math.BigDecimal shippingDiscount = originalShipping.subtract(shipping);
        if (shippingDiscount.signum() < 0) shippingDiscount = java.math.BigDecimal.ZERO;

        model.addAttribute("invoice", inv);
        model.addAttribute("details", details);
        model.addAttribute("payment", payment);
        model.addAttribute("subtotal", subtotal);
        model.addAttribute("discount", discount);
        model.addAttribute("shipping", shipping);
        model.addAttribute("originalShipping", originalShipping);
        model.addAttribute("shippingDiscount", shippingDiscount);
        model.addAttribute("promotionInfoMap", promotionInfoMap);
        model.addAttribute("voucher", inv.getVoucher());
        return "App/invoice";
    }

    @PostMapping("/cancel")
    @Transactional
    public String cancel(@RequestParam Long invoiceId,
                         @RequestParam String reason,
                         @AuthenticationPrincipal Object principal,
                         RedirectAttributes ra) {
        Users u = resolveUser(principal);
        if (u == null) return "redirect:/auth/login";

        Invoice inv = invoiceRepo.findById(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!inv.getCustomer().getUser().getUserId().equals(u.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        // Chỉ cho hủy ở pending/confirmed/shipping/user_confirm
        Invoice.InvoiceStatus cur = inv.getStatus();
        if (!(cur == Invoice.InvoiceStatus.pending
                || cur == Invoice.InvoiceStatus.confirmed
                || cur == Invoice.InvoiceStatus.shipping
        )) {
            ra.addFlashAttribute("message", "Đơn không thể hủy ở trạng thái hiện tại.");
            return "redirect:/orders";
        }

        var p = paymentRepo.findByInvoice_Id(invoiceId).orElse(null);

        // ==== Quyết định có cần + kho? (3 trường hợp) ====
        String note = inv.getNote();
        boolean didMinus = note != null && note.contains("[STOCK-]");
        boolean didPlus  = note != null && note.contains("[STOCK+]");

        boolean wasConfirmed = (cur == Invoice.InvoiceStatus.confirmed
                || cur == Invoice.InvoiceStatus.shipping
        );

        boolean isCOD    = (p != null && p.getMethod() == com.example.datn_meta.Entity.Payments.PaymentMethod.cash);
        boolean isWallet = (p != null && p.getMethod() == com.example.datn_meta.Entity.Payments.PaymentMethod.e_wallet);
        boolean paid     = (p != null && p.getStatus() == com.example.datn_meta.Entity.Payments.PaymentStatus.completed);

        boolean needRestock;
        if (isCOD) {
            // COD: + kho nếu đã xác nhận (đã trừ kho)
            needRestock = !didPlus && (didMinus || wasConfirmed);
            // COD vẫn còn pending, chưa xác nhận, không có marker trừ kho -> không + kho
            if (cur == Invoice.InvoiceStatus.pending && !didMinus) needRestock = false;
        } else if (isWallet) {
            // Ví: + kho nếu đã thanh toán hoặc đã xác nhận
            needRestock = !didPlus && (didMinus || paid || wasConfirmed);
        } else {
            // dự phòng: theo marker
            needRestock = !didPlus && didMinus;
        }

        if (needRestock) {
            // + kho trong TX mới để an toàn (Facade khuyến nghị @REQUIRES_NEW)
            inventoryTxFacade.restockInvoice(inv.getId());
            inv.setNote(append(inv.getNote(), "[STOCK+]"));
            invoiceRepo.save(inv);
        }

        // ==== CHỈNH SỬA TẠI ĐÂY: cập nhật trạng thái payment theo yêu cầu ====
        if (p != null) {
            // Trường hợp là ví điện tử
            if (isWallet) {
                if (p.getStatus() == com.example.datn_meta.Entity.Payments.PaymentStatus.completed) {
                    // [YÊU CẦU] e_wallet ĐÃ thanh toán -> chuyển về pending (chờ hoàn tiền)
                    if (p.getStatus() != com.example.datn_meta.Entity.Payments.PaymentStatus.pending) {
                        p.setStatus(com.example.datn_meta.Entity.Payments.PaymentStatus.pending);
                        p.setNote(append(p.getNote(), "[User cancel] e_wallet completed → pending (chờ hoàn tiền)"));
                        paymentRepo.save(p);
                    }
                } else {
                    // [YÊU CẦU] e_wallet CHƯA thanh toán (pending/failed/khác) -> failed
                    if (p.getStatus() != com.example.datn_meta.Entity.Payments.PaymentStatus.failed) {
                        p.setStatus(com.example.datn_meta.Entity.Payments.PaymentStatus.failed);
                        p.setNote(append(p.getNote(), "[User cancel] e_wallet not-completed → failed"));
                        paymentRepo.save(p);
                    }
                }
            } else {
                // Các phương thức khác (ví dụ COD): đặt failed để không “đã thanh toán”
                if (p.getStatus() != com.example.datn_meta.Entity.Payments.PaymentStatus.failed) {
                    p.setStatus(com.example.datn_meta.Entity.Payments.PaymentStatus.failed);
                    p.setNote(append(p.getNote(), "[User cancel] non e_wallet → failed"));
                    paymentRepo.save(p);
                }
            }
        }
        // ==== HẾT PHẦN CHỈNH SỬA PAYMENT ====

        // Đổi trạng thái đơn → cancelled (idempotent)
        if (inv.getStatus() != Invoice.InvoiceStatus.cancelled) {
            inv.setStatus(Invoice.InvoiceStatus.cancelled);
            inv.setNote(append(inv.getNote(), "[User cancel] " + reason));
            invoiceRepo.save(inv);
        }

        ra.addFlashAttribute("info", "Đã hủy đơn #" + inv.getCode());
        return "redirect:/orders";
    }

    private Users resolveUser(Object principal) {
        if (principal == null) return null;

        if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            return userDao.findByEmail(ud.getUsername())
                    .orElseGet(() -> userDao.findByEmailOrPhone(ud.getUsername()).orElse(null));
        }

        if (principal instanceof org.springframework.security.oauth2.core.user.OAuth2User ou) {
            String email = ou.getAttribute("email");
            if (email != null) {
                return userDao.findByEmail(email).orElse(null);
            }
        }
        return null;
    }
    private String append(String old, String extra) {
        if (extra == null || extra.isBlank()) return old;
        return (old == null || old.isBlank()) ? extra : old + "\n" + extra;
    }
}

