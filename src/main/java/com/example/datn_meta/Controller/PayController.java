package com.example.datn_meta.Controller;
import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import com.example.datn_meta.Service.*;
import com.example.datn_meta.dto.CheckoutRequest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.datn_meta.session.CheckoutSession;

@Controller
@RequiredArgsConstructor
@SessionAttributes("checkout")
@RequestMapping("/payment")
public class PayController {
    private final CartService cartService;
    private final UserDao userDao;              // lấy Users từ email/username
    private final CartRepository cartRepo;
    private final CustomerService customerService;
    private final CartDetailsRepository cartDetailsRepo;
    private final AddressRepository addressRepo;
    private final InvoiceService invoiceService;
    private final PaymentService paymentService;
    private final VNPayService vnpayService;
    private final PersonalWalletService personalWalletService;
    private final PaymentRepository paymentsRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final ProductDetailRepository productDetailRepo;
    private final InvoiceRepository invoiceRepo;
    private final VoucherRepository voucherRepo;
    private final VoucherService voucherService;
    private final com.example.datn_meta.inventory.InventoryTxFacade inventoryTxFacade;

    @PersistenceContext
    private EntityManager entityManager;

    @ModelAttribute("checkout")
    public CheckoutSession checkoutSession() {
        return new CheckoutSession();
    }

    @GetMapping("/checkout")
    public String checkoutGet() { return "redirect:/payment"; }

    @PostMapping("/checkout/cod")
    public String checkout(@AuthenticationPrincipal Object principal,
                           @ModelAttribute("checkout") CheckoutSession cs,
                           @ModelAttribute CheckoutRequest req,
                           HttpServletRequest http,
                           RedirectAttributes ra,HttpServletResponse response,Model model) {

        response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate"); // HTTP/1.1
        response.setHeader("Pragma", "no-cache");                                   // HTTP/1.0
        response.setDateHeader("Expires", 0);                                       // Proxies

        // Ghi log để xác thực đã vào POST và giá trị bind
        System.out.println("[CHECKOUT] req.addressId=" + req.getAddressId()
                + ", cs.addressId=" + cs.getAddressId()
                + ", method=" + req.getPayMethod());

        Users user = resolveUser(principal);
        if (user == null) return "redirect:/auth/login";

        var customer = customerService.getOrCreateFor(user);

        if (cs == null) cs = new CheckoutSession();
        // addressId fallback
        if (req.getAddressId() == null && cs.getAddressId() != null) {
            req.setAddressId(cs.getAddressId());
        }

        if (req.getAddressId() == null ) {
            ra.addFlashAttribute("message", "Vui lòng chọn địa chỉ giao hàng.");
            return "redirect:" + buildPaymentRedirectUrl(cs);
        }

        // voucher fallback: ưu tiên discountVoucherId từ session, nếu không có thì dùng voucherId cũ
        if (req.getVoucherId() == null) {
            // Ưu tiên discountVoucherId từ session (voucher giảm giá)
            if (cs.getDiscountVoucherId() != null) {
                req.setVoucherId(cs.getDiscountVoucherId());
            } else if (cs.getVoucherId() != null) {
                // Legacy: dùng voucherId cũ nếu không phải free ship
                var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                if (v != null && v.getType() != null && !v.getType().name().equalsIgnoreCase("freeship")) {
                    req.setVoucherId(cs.getVoucherId());
                }
            }
        }

        // TÊN/ĐIỆN THOẠI: hợp nhất – không để null
        if (req.getRecipientName() == null || req.getRecipientName().isBlank()) {           // sửa sang code này
            req.setRecipientName(cs.getRecipientName() != null && !cs.getRecipientName().isBlank()
                    ? cs.getRecipientName() : customer.getName());                           // sửa sang code này
        }
        if (req.getRecipientPhone() == null || req.getRecipientPhone().isBlank()) {         // sửa sang code này
            req.setRecipientPhone(cs.getRecipientPhone() != null && !cs.getRecipientPhone().isBlank()
                    ? cs.getRecipientPhone() : customer.getPhone());                         // sửa sang code này
        }

        // sync lại cs để lần sau còn giữ
        cs.setAddressId(req.getAddressId());
        cs.setRecipientName(req.getRecipientName());
        cs.setRecipientPhone(req.getRecipientPhone());
        if (req.getVoucherId() != null) cs.setVoucherId(req.getVoucherId());

        try {
            // Lấy danh sách cartDetailIds đã chọn từ session
            java.util.List<Long> selectedIds = (cs != null && cs.getSelectedCartDetailIds() != null)
                    ? cs.getSelectedCartDetailIds()
                    : java.util.List.of();

            // Kiểm tra xem có phải buyNow không qua giỏ hàng không
            if (selectedIds.isEmpty() && cs.getIsBuyNow() != null && cs.getIsBuyNow() && cs.getBuyNowProductDetailId() != null) {
                // Mua ngay không qua giỏ: gọi checkoutBuyNow
                System.out.println("[CHECKOUT COD] BuyNow mode (no cart): productDetailId=" + cs.getBuyNowProductDetailId() + ", quantity=" + cs.getBuyNowQuantity());
                return checkoutBuyNow(cs, req, http, ra, user, customer, model);
            }

            System.out.println("[CHECKOUT COD] Cart checkout mode: selectedIds=" + selectedIds);

            // Lấy freeShipVoucherId từ session (ưu tiên freeShipVoucherId, nếu không có thì kiểm tra voucherId cũ)
            Long freeShipVoucherId = cs.getFreeShipVoucherId();
            if (freeShipVoucherId == null && cs.getVoucherId() != null) {
                var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                if (v != null && v.getType() != null && v.getType().name().equalsIgnoreCase("freeship")) {
                    freeShipVoucherId = cs.getVoucherId();
                }
            }

            var result = paymentService.checkout(
                    user,                                                             // 1
                    customer,                                                         // 2
                    req.getAddressId(),                                               // 3
                    req.getVoucherId(),                                               // 4 discountVoucherId
                    freeShipVoucherId,                                                // 5 freeShipVoucherId
                    req.getRecipientPhone(),                                          // 6
                    req.getRecipientName(),                                           // 7
                    req.isIssueVat(),                                                 // 8 issueVat
                    req.getPayMethod(),                                               // 9 PaymentMethod
                    http.getRemoteAddr(),                                             // 10 clientIp
                    selectedIds                                                       // 11 selectedCartDetailIds
            );


            if (result.isRequiresRedirect()) {
                return "redirect:" + result.getRedirectUrl(); // VNPay
            }
            return "redirect:/thank-you?invoiceId=" + result.getInvoiceId();  // COD

        } catch (Exception e) {
            e.printStackTrace();
            ra.addFlashAttribute("message", "Không thể thanh toán: " + e.getMessage());
            return "redirect:" + buildPaymentRedirectUrl(cs);
        }
    }

    @PostMapping("/e_wallet/create")  // GIỮ NGUYÊN URL, nhưng thực chất là VietQR STK cá nhân
    public String ewalletCreate(@AuthenticationPrincipal Object principal,
                                @ModelAttribute("checkout") CheckoutSession cs,
                                @ModelAttribute CheckoutRequest req,
                                HttpServletRequest http,
                                RedirectAttributes ra,
                                Model model) {
        try {
            Users user = resolveUser(principal);
            if (user == null) {
                ra.addFlashAttribute("message", "Vui lòng đăng nhập.");
                return "redirect:/auth/login";
            }

            var customer = customerService.getOrCreateFor(user);

            if (cs == null) cs = new CheckoutSession();

            // Validate addressId - QUAN TRỌNG!
            if (req.getAddressId() == null && cs.getAddressId() != null) {
                req.setAddressId(cs.getAddressId());
            }

            if (req.getAddressId() == null) {
                ra.addFlashAttribute("message", "Vui lòng chọn địa chỉ giao hàng.");
                return "redirect:" + buildPaymentRedirectUrl(cs);
            }

            // Validate recipient info
            if (req.getRecipientName() == null || req.getRecipientName().isBlank()) {
                req.setRecipientName(cs.getRecipientName() != null && !cs.getRecipientName().isBlank()
                        ? cs.getRecipientName() : customer.getName());
            }
            if (req.getRecipientPhone() == null || req.getRecipientPhone().isBlank()) {
                req.setRecipientPhone(cs.getRecipientPhone() != null && !cs.getRecipientPhone().isBlank()
                        ? cs.getRecipientPhone() : customer.getPhone());
            }

            // voucher fallback: ưu tiên discountVoucherId từ session, nếu không có thì dùng voucherId cũ
            if (req.getVoucherId() == null) {
                // Ưu tiên discountVoucherId từ session (voucher giảm giá)
                if (cs.getDiscountVoucherId() != null) {
                    req.setVoucherId(cs.getDiscountVoucherId());
                } else if (cs.getVoucherId() != null) {
                    // Legacy: dùng voucherId cũ nếu không phải free ship
                    var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                    if (v != null && v.getType() != null && !v.getType().name().equalsIgnoreCase("freeship")) {
                        req.setVoucherId(cs.getVoucherId());
                    }
                }
            }

            // Kiểm tra xem có phải buyNow không (mua ngay không qua giỏ hàng)
            Invoice inv;
            // Lấy danh sách cartDetailIds đã chọn từ session
            java.util.List<Long> selectedIds = (cs != null && cs.getSelectedCartDetailIds() != null)
                    ? cs.getSelectedCartDetailIds()
                    : java.util.List.of();

            // Nếu có selectedIds, dùng flow từ giỏ hàng (kể cả khi isBuyNow=true, vì đã có trong giỏ)
            if (selectedIds.isEmpty() && cs.getIsBuyNow() != null && cs.getIsBuyNow() && cs.getBuyNowProductDetailId() != null) {
                // Mua ngay không qua giỏ: gọi checkoutBuyNow và lấy Invoice ID
                System.out.println("[EWALLET_CREATE] BuyNow mode (no cart): productDetailId=" + cs.getBuyNowProductDetailId() + ", quantity=" + cs.getBuyNowQuantity());
                String result = checkoutBuyNow(cs, req, http, ra, user, customer, model);
                // checkoutBuyNow đã trả về view, nên không cần xử lý gì thêm
                return result;
            }

            // Tạo invoice PENDING từ giỏ hàng
            // Lưu ý: Với e_wallet, PaymentService sẽ return requiresRedirect=true
            // nhưng endpoint này không redirect, mà hiển thị QR VietQR
            System.out.println("[EWALLET_CREATE] Cart checkout mode: selectedIds=" + selectedIds);

            // Lấy freeShipVoucherId từ session (ưu tiên freeShipVoucherId, nếu không có thì kiểm tra voucherId cũ)
            Long freeShipVoucherId = cs.getFreeShipVoucherId();
            if (freeShipVoucherId == null && cs.getVoucherId() != null) {
                var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                if (v != null && v.getType() != null && v.getType().name().equalsIgnoreCase("freeship")) {
                    freeShipVoucherId = cs.getVoucherId();
                }
            }

            var result = paymentService.checkout(
                    user,
                    customer,
                    req.getAddressId(),
                    req.getVoucherId(), // discountVoucherId
                    freeShipVoucherId,  // freeShipVoucherId
                    req.getRecipientPhone(),
                    req.getRecipientName(),
                    req.isIssueVat(), // lấy từ form
                    Payments.PaymentMethod.e_wallet, // vẫn dùng e_wallet theo enum
                    http.getRemoteAddr(),
                    selectedIds  // Danh sách cartDetailIds đã chọn
            );

            // Bỏ qua requiresRedirect vì endpoint này hiển thị QR VietQR, không redirect đến VNPay gateway

            inv = invoiceService.getOrThrow(result.getInvoiceId());
            long amountVnd = inv.getTotalAmount()
                    .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();

            // Tạo/lấy bản ghi Payments theo invoice
            Payments payment = paymentsRepo.findByInvoice_Id(inv.getId())
                    .orElseGet(() -> {
                        Payments p = new Payments();
                        p.setInvoice(inv);
                        p.setAmount(inv.getTotalAmount());
                        p.setStatus(Payments.PaymentStatus.pending);
                        return p;
                    });

            // Sinh mã đối soát và NHÉT vào note
            String payCode = personalWalletService.genPayCode(inv.getCode());
            payment.setMethod(Payments.PaymentMethod.e_wallet);
            payment.setNote("PAYCODE:" + payCode);
            paymentsRepo.save(payment);

            // Tạo URL ảnh VietQR cho STK cá nhân
            String qrUrl = personalWalletService.buildQrUrl(amountVnd, payCode);

            // Log để debug
            System.out.println("[EWALLET_CREATE] InvoiceId=" + inv.getId() +
                    ", Amount=" + amountVnd +
                    ", PayCode=" + payCode +
                    ", QRUrl=" + qrUrl);

            // Đổ sang view
            model.addAttribute("qrUrl", qrUrl);
            model.addAttribute("txnRef", inv.getId());   // id giao dịch/đơn
            model.addAttribute("payCode", payCode);      // nội dung CK
            model.addAttribute("amountVnd", amountVnd);

            return "App/quetMa"; // view mới

        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("[EWALLET_CREATE ERROR] " + e.getMessage());
            e.printStackTrace();
            ra.addFlashAttribute("message", "Không thể tạo QR chuyển khoản: " + e.getMessage());
            return "redirect:" + buildPaymentRedirectUrl(cs);
        }
    }


    @Transactional
    @PostMapping("/invoice/{id}/user-user_confirmed")
    public String userConfirm(@PathVariable Long id, RedirectAttributes ra) {
        Payments p = paymentsRepo.findByInvoice_Id(id).orElseThrow();

        if (p.getStatus() == Payments.PaymentStatus.completed) {
            ra.addFlashAttribute("info", "Đơn đã được đối soát thành công.");
            return "redirect:/App/homePage";
        }

        // Không thay đổi status vì DB CHECK constraint không cho phép user_confirmed
        // Thay vào đó, lưu thông tin xác nhận vào note
        if (p.getStatus() != Payments.PaymentStatus.completed) {
            // Lưu thông tin xác nhận vào note thay vì thay đổi status
            String currentNote = p.getNote() != null ? p.getNote() : "";
            if (!currentNote.contains("USER_CONFIRMED")) {
                String userConfirmedNote = currentNote.isEmpty()
                        ? "[USER_CONFIRMED] Người dùng đã xác nhận chuyển khoản"
                        : currentNote + "\n[USER_CONFIRMED] Người dùng đã xác nhận chuyển khoản";
                p.setNote(userConfirmedNote);
                paymentsRepo.save(p);
            }

            // XOÁ GIỎ Ở ĐÂY - Chỉ xóa các items đã thanh toán
            Invoice inv = p.getInvoice();
            Customers customer = inv.getCustomer();

            Cart cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                    .orElse(null);

            if (cart != null) {
                List<InvoiceDetail> invoiceDetails = invoiceDetailRepo.findByInvoice_Id(id);
                List<CartDetail> allCartItems = cartDetailsRepo.findAllByCartFetch(cart);

                // Tạo map để track số lượng cần xóa cho mỗi productDetail
                java.util.Map<Long, Integer> toDeleteMap = new java.util.HashMap<>();
                for (InvoiceDetail invDetail : invoiceDetails) {
                    Long pdId = invDetail.getProductDetail().getId();
                    toDeleteMap.put(pdId, toDeleteMap.getOrDefault(pdId, 0) + invDetail.getQuantity());
                }

                // Xóa các CartDetail tương ứng với InvoiceDetail
                for (CartDetail cartItem : allCartItems) {
                    Long pdId = cartItem.getProductDetail().getId();
                    Integer quantityToDelete = toDeleteMap.get(pdId);

                    if (quantityToDelete != null && quantityToDelete > 0) {
                        int cartQty = cartItem.getQuantity();
                        if (cartQty <= quantityToDelete) {
                            // Xóa toàn bộ item nếu số lượng giỏ <= số lượng cần xóa
                            cartDetailsRepo.deleteById(cartItem.getId());
                            toDeleteMap.put(pdId, quantityToDelete - cartQty);
                        } else {
                            // Giảm số lượng nếu còn dư
                            cartItem.setQuantity(cartQty - quantityToDelete);
                            cartDetailsRepo.save(cartItem);
                            toDeleteMap.put(pdId, 0);
                        }
                    }
                }
            }

            ra.addFlashAttribute("info","Bạn đã xác nhận chuyển khoản. Đơn đang chờ cửa hàng đối soát.");
        }

        return "redirect:/thank-you?invoiceId=" + id + "&uc=1";
    }

    @PostMapping("/invoice/{id}/cancel-pending")
    @Transactional
    @ResponseBody
    public Map<String, Object> cancelPending(@PathVariable Long id) {
        System.out.println("[CANCEL USER] Hit PayController.cancelPending id=" + id);

        Invoice inv = invoiceRepo.findById(id).orElse(null);
        if (inv == null) return Map.of("ok", false, "reason", "no-invoice");

        Payments p = paymentsRepo.findByInvoice_Id(id).orElse(null);

        // ====== NEW 1: XÓA SẢN PHẨM TRÙNG ID KHỎI CART (nếu còn) ======
        try {
            Customers customer = inv.getCustomer();
            if (customer != null) {
                Cart cart = cartRepo
                        .findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                        .orElse(null);

                if (cart != null) {
                    // Lấy các dòng hàng trong hóa đơn
                    List<InvoiceDetail> invoiceDetails = invoiceDetailRepo.findByInvoice_Id(id);
                    List<CartDetail> allCartItems = cartDetailsRepo.findAllByCartFetch(cart);

                    // Map productDetailId -> quantity cần xóa
                    Map<Long, Integer> toDeleteMap = new HashMap<>();
                    for (InvoiceDetail invDetail : invoiceDetails) {
                        Long pdId = invDetail.getProductDetail().getId();
                        toDeleteMap.put(pdId,
                                toDeleteMap.getOrDefault(pdId, 0) + invDetail.getQuantity());
                    }

                    // Xóa / giảm số lượng trong giỏ
                    for (CartDetail cartItem : allCartItems) {
                        Long pdId = cartItem.getProductDetail().getId();
                        Integer quantityToDelete = toDeleteMap.get(pdId);

                        if (quantityToDelete != null && quantityToDelete > 0) {
                            int cartQty = cartItem.getQuantity();
                            if (cartQty <= quantityToDelete) {
                                // Xóa luôn item khỏi cart
                                cartDetailsRepo.deleteById(cartItem.getId());
                                toDeleteMap.put(pdId, quantityToDelete - cartQty);
                            } else {
                                // Giảm số lượng trong giỏ
                                cartItem.setQuantity(cartQty - quantityToDelete);
                                cartDetailsRepo.save(cartItem);
                                toDeleteMap.put(pdId, 0);
                            }
                        }
                    }
                    System.out.println("[CANCEL USER] Removed items from cart for invoice " + id);
                }
            }
        } catch (Exception ex) {
            // Không để hủy đơn bị fail chỉ vì lỗi xóa cart
            System.out.println("[CANCEL USER] Error while clearing cart: " + ex.getMessage());
            ex.printStackTrace();
        }
        // ====== END NEW 1 ======

        // giữ trạng thái TRƯỚC khi đổi (tránh bị tính nhầm sau khi set cancelled)
        Invoice.InvoiceStatus prev = inv.getStatus();

        // 1) Payment pending -> failed (idempotent)
        if (p != null && p.getStatus() == Payments.PaymentStatus.pending) {
            p.setStatus(Payments.PaymentStatus.failed);
            p.setNote(append(p.getNote(), "[Wallet] User cancel → failed"));
            paymentsRepo.save(p);
        }

        // 2) Quyết định có cần + kho không (IDEMPOTENT)
        String note = inv.getNote();
        boolean didMinus = note != null && note.contains("[STOCK-]");
        boolean didPlus  = note != null && note.contains("[STOCK+]");

        boolean payCompleted = (p != null && p.getStatus() == Payments.PaymentStatus.completed);

        boolean looksMinusByStatus =
                prev == Invoice.InvoiceStatus.confirmed
                        || prev == Invoice.InvoiceStatus.shipping;


        boolean needRestock =
                !didPlus && (
                        didMinus
                                || payCompleted
                                || looksMinusByStatus
                );

        if (needRestock) {
            inventoryTxFacade.restockInvoice(inv.getId());
            inv.setNote(append(inv.getNote(), "[STOCK+]"));
            invoiceRepo.saveAndFlush(inv);
            System.out.println("[CANCEL USER] Restocked (+) via facade");
        } else {
            System.out.println("[CANCEL USER] No restock (didMinus=" + didMinus + ", payCompleted=" + payCompleted + ", prev=" + prev + ")");
        }

        // 3) Đưa đơn → cancelled (idempotent)
        if (inv.getStatus() != Invoice.InvoiceStatus.cancelled) {
            inv.setStatus(Invoice.InvoiceStatus.cancelled);
            inv.setNote(append(inv.getNote(), "[Wallet] User cancel → cancelled"));
            invoiceRepo.saveAndFlush(inv);
        }

        return Map.of(
                "ok", true,
                "restocked", needRestock,
                "invoiceStatus", inv.getStatus().name().toLowerCase(),
                "paymentStatus", (p != null ? p.getStatus().name().toLowerCase() : "none")
        );
    }


    private String append(String old, String extra) {
        if (extra == null || extra.isBlank()) return old;
        return (old == null || old.isBlank()) ? extra : old + "\n" + extra;
    }

    @PostMapping("/e_wallet/ipn")
    @ResponseBody
    public Map<String,String> vnpayIpn(HttpServletRequest req) {

        // 0) Chuẩn bị response theo format yêu cầu của VNPay
        Map<String,String> respBody = new HashMap<>();
        respBody.put("RspCode", "99");
        respBody.put("Message", "Unhandled");

        try {
            // 1) Nhặt params & tách hash
            Map<String,String> p = new HashMap<>();
            req.getParameterMap().forEach((k,v) -> p.put(k, v[0]));
            String received = p.remove("vnp_SecureHash");
            p.remove("vnp_SecureHashType");

            // 2) Verify chữ ký
            boolean okSig = vnpayService.validateReturn(p, received);
            if (!okSig) {
                respBody.put("RspCode", "97");
                respBody.put("Message", "Invalid signature");
                return respBody;
            }

            // 3) Kiểm tra số tiền
            long invoiceId = Long.parseLong(p.getOrDefault("vnp_TxnRef","0"));
            var invoice    = invoiceService.getOrThrow(invoiceId);

            long amount   = Long.parseLong(p.getOrDefault("vnp_Amount","0")); // VND * 100
            long expected = invoice.getTotalAmount()
                    .setScale(0, RoundingMode.HALF_UP).longValueExact() * 100L;

            if (amount != expected) {
                respBody.put("RspCode", "04"); // Amount invalid
                respBody.put("Message", "Invalid amount");
                return respBody;
            }

            // 4) Trạng thái giao dịch từ VNPay
            String resp = p.get("vnp_ResponseCode");
            String stat = p.get("vnp_TransactionStatus");
            boolean success = "00".equals(resp) && "00".equals(stat);

            // 5) Idempotent: chốt đơn nếu thành công
            if (success) {
                paymentService.markPaid(invoiceId, p.get("vnp_TransactionNo"));
                respBody.put("RspCode", "00");
                respBody.put("Message", "Confirm Success");
            } else {
                respBody.put("RspCode", "01");
                respBody.put("Message", "Transaction Failed");
            }
            return respBody;

        } catch (Exception e) {
            e.printStackTrace();
            respBody.put("RspCode", "99");
            respBody.put("Message", "Exception");
            return respBody;
        }
    }


    /*=========== VNPAY: HIỂN THỊ LẠI QR (idempotent) ===========*/
    @GetMapping("/e_wallet/qr/{invoiceId}")
    public String vnpayQr(@PathVariable Long invoiceId, Model model, HttpServletRequest req) {
        var inv = invoiceService.getOrThrow(invoiceId);
        long amountVnd = inv.getTotalAmount()
                .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
        // Nếu đã có payUrl lưu trong Payments thì lấy; nếu không, build lại (tuỳ bạn)
        String payUrl = vnpayService.buildPayUrl(invoiceId, amountVnd, req.getRemoteAddr());

        model.addAttribute("payUrl", payUrl);
        model.addAttribute("txnRef", invoiceId);
        model.addAttribute("amountVnd", amountVnd);
        return "App/quetMa";
    }






    @GetMapping("/e_wallet/return")
    public String VnpayReturn(HttpServletRequest req, RedirectAttributes ra,Model model) {

        // Gom params + tách hash
        Map<String,String> p = new HashMap<>();
        req.getParameterMap().forEach((k,v) -> p.put(k, v[0]));
        String received = p.remove("vnp_SecureHash");
        p.remove("vnp_SecureHashType");

        // 1) Verify chữ ký
        boolean okSig = vnpayService.validateReturn(p, received);

        // 2) Đọc invoice + tính số tiền kỳ vọng (VND * 100)
        long invoiceId = Long.parseLong(p.getOrDefault("vnp_TxnRef","0"));
        var invoice    = invoiceService.getOrThrow(invoiceId);

        long amount    = Long.parseLong(p.getOrDefault("vnp_Amount","0")); // VNĐ*100 từ VNPAY
        long expected  = invoice.getTotalAmount()                           // BigDecimal
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact() * 100L;

        boolean amountOk = (amount == expected);

        // 3) Kết quả giao dịch
        String resp = p.get("vnp_ResponseCode");
        String stat = p.get("vnp_TransactionStatus");
        boolean success = okSig && amountOk && "00".equals(resp) && "00".equals(stat);

        // 4) Chốt đơn (idempotent)
        if (success) {
            paymentService.markPaid(invoiceId, p.get("vnp_TransactionNo"));
            return "redirect:/thank-you?invoiceId=" + invoiceId;
        }

        // 5) Trả view kết quả
        model.addAttribute("invoiceId", invoiceId);
        model.addAttribute("success", success);
        model.addAttribute("resp", resp);
        model.addAttribute("stat", stat);
        return "App/payment_result"; // đổi cho khớp đường dẫn template của bạn
    }

    /**
     * API endpoint để test gửi email thông báo đơn hàng cho thanh toán online
     * Cách dùng: GET /payment/api/test-email/{invoiceId} hoặc POST /payment/api/test-email/{invoiceId}
     */
    @GetMapping("/api/test-email/{invoiceId}")
    @ResponseBody
    public Map<String, Object> testEmailGet(@PathVariable("invoiceId") Long invoiceId) {
        return testEmail(invoiceId);
    }

    @PostMapping("/api/test-email/{invoiceId}")
    @ResponseBody
    public Map<String, Object> testEmail(@PathVariable("invoiceId") Long invoiceId) {
        Map<String, Object> result = new HashMap<>();
        try {
            System.out.println("========================================");
            System.out.println("🧪 TEST GỬI EMAIL CHO THANH TOÁN ONLINE");
            System.out.println("🧪 InvoiceId: " + invoiceId);
            System.out.println("========================================");

            // Lấy payment để có payment method
            var payment = paymentsRepo.findByInvoice_Id(invoiceId).orElse(null);
            if (payment == null) {
                result.put("success", false);
                result.put("message", "Không tìm thấy payment cho invoiceId: " + invoiceId);
                return result;
            }

            // Gọi method test email trong PaymentService
            paymentService.testSendOrderSuccessEmail(invoiceId);

            result.put("success", true);
            result.put("message", "Đã gửi email test. Kiểm tra log và inbox của shop: meta.shop.officia@gmail.com");
            result.put("invoiceId", invoiceId);
            result.put("paymentMethod", payment.getMethod());
            result.put("paymentStatus", payment.getStatus());

        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "Lỗi: " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    private Map<String,String> extract(HttpServletRequest req){
        Map<String,String> m = new HashMap<>();
        req.getParameterMap().forEach((k,v) -> m.put(k, v[0]));
        return m;
    }

    // Helper method để build redirect URL về payment với selectedIds từ session
    private String buildPaymentRedirectUrl(CheckoutSession cs) {
        String redirectUrl = "/payment";
        System.out.println("[buildPaymentRedirectUrl] cs=" + cs + ", selectedCartDetailIds=" + (cs != null ? cs.getSelectedCartDetailIds() : "null"));
        if (cs != null && cs.getSelectedCartDetailIds() != null && !cs.getSelectedCartDetailIds().isEmpty()) {
            String selectedIdsStr = cs.getSelectedCartDetailIds().stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(","));
            redirectUrl += "?selectedIds=" + selectedIdsStr;
            System.out.println("[buildPaymentRedirectUrl] Built URL: " + redirectUrl);
        } else {
            System.out.println("[buildPaymentRedirectUrl] No selectedIds, returning: " + redirectUrl);
        }
        return redirectUrl;
    }

    private String checkoutBuyNow(CheckoutSession cs, CheckoutRequest req, HttpServletRequest http,
                                  RedirectAttributes ra, Users user, Customers customer, Model model) {
        try {
            // Lấy productDetail và quantity từ session
            ProductDetail pd = productDetailRepo.fetchById(cs.getBuyNowProductDetailId())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy sản phẩm"));

            int quantity = cs.getBuyNowQuantity();
            if (quantity <= 0) quantity = 1;

            // addressId fallback - lấy từ session nếu không có trong request
            if (req.getAddressId() == null && cs.getAddressId() != null) {
                req.setAddressId(cs.getAddressId());
            }

            // Validate addressId
            if (req.getAddressId() == null) {
                ra.addFlashAttribute("message", "Vui lòng chọn địa chỉ giao hàng.");
                return "redirect:" + buildPaymentRedirectUrl(cs);
            }

            // Lấy địa chỉ
            Addresses addr = addressRepo.findByIdAndCustomer_Id(req.getAddressId(), customer.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Địa chỉ không hợp lệ"));

            // Lấy thông tin promotion và xử lý Mua X tặng Y
            int actualQuantity = quantity; // Số lượng thực tế sẽ giao
            int freeQuantity = 0; // Số lượng được tặng

            java.util.Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
            if (promotionInfo != null && "buy_x_get_y".equalsIgnoreCase((String) promotionInfo.get("type"))) {
                // Lấy giá trị X từ promotion (discount_value)
                Object valueObj = promotionInfo.get("value");
                Object descObj = promotionInfo.get("description");

                if (valueObj != null) {
                    int buyX = ((java.math.BigDecimal) valueObj).intValue();
                    // Extract Y từ description (ví dụ: "Tặng 1" -> Y = 1, "Tặng 2" -> Y = 2)
                    int getY = extractYFromDescription(descObj != null ? descObj.toString() : "Tặng 1");

                    // Tính số lượng được tặng: (quantity / buyX) * getY
                    // Ví dụ: Mua 2 tặng 1, mua 4 → (4/2) * 1 = 2
                    // Ví dụ: Mua 2 tặng 2, mua 4 → (4/2) * 2 = 4
                    int times = quantity / buyX; // Số lần được tặng
                    freeQuantity = times * getY; // Tổng số lượng được tặng
                    actualQuantity = quantity + freeQuantity;

                    System.out.println("[BUYNOW] Promotion buy_x_get_y: buy=" + quantity + ", buyX=" + buyX + ", getY=" + getY + ", times=" + times + ", free=" + freeQuantity + ", actual=" + actualQuantity);
                }
            }

            // Kiểm tra tồn kho với số lượng thực tế (bao gồm cả sản phẩm tặng)
            if (pd.getQuantity() < actualQuantity) {
                ra.addFlashAttribute("message", "Không đủ hàng");
                return "redirect:" + buildPaymentRedirectUrl(cs);
            }

            // Tính giá khuyến mãi nếu có (không bao gồm buy_x_get_y vì nó là tặng sản phẩm, không giảm giá)
            java.math.BigDecimal finalPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
            if (finalPrice == null) {
                finalPrice = pd.getPrice(); // Dùng giá gốc nếu không có khuyến mãi
            }

            // Tính toán subtotal với giá đã khuyến mãi (chỉ tính tiền cho số lượng mua, không tính tiền cho số lượng tặng)
            java.math.BigDecimal subtotal = finalPrice.multiply(java.math.BigDecimal.valueOf(quantity));

            // Voucher fallback: ưu tiên discountVoucherId từ session
            Long discountVoucherId = req.getVoucherId();
            if (discountVoucherId == null) {
                if (cs.getDiscountVoucherId() != null) {
                    discountVoucherId = cs.getDiscountVoucherId();
                } else if (cs.getVoucherId() != null) {
                    var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                    if (v != null && v.getType() != null && !v.getType().name().equalsIgnoreCase("freeship")) {
                        discountVoucherId = cs.getVoucherId();
                    }
                }
            }

            // Xử lý Discount Voucher
            Vouchers voucher = null;
            java.math.BigDecimal discount = java.math.BigDecimal.ZERO;
            if (discountVoucherId != null) {
                voucher = voucherRepo.findById(discountVoucherId).orElse(null);
                if (voucher != null && voucherService.isUsable(voucher, subtotal)) {
                    // Chỉ tính discount nếu không phải free ship voucher
                    if (voucher.getType() == null || !voucher.getType().name().equalsIgnoreCase("freeship")) {
                        discount = voucherService.calcDiscount(voucher, subtotal);
                    }
                }
            }

            // Xử lý Free Ship Voucher
            Long freeShipVoucherId = cs.getFreeShipVoucherId();
            if (freeShipVoucherId == null && cs.getVoucherId() != null && discountVoucherId == null) {
                var v = voucherRepo.findById(cs.getVoucherId()).orElse(null);
                if (v != null && v.getType() != null && v.getType().name().equalsIgnoreCase("freeship")) {
                    freeShipVoucherId = cs.getVoucherId();
                }
            }

            // Tính shipping: nếu có free ship voucher hợp lệ thì giảm shipping tối đa maxValue
            java.math.BigDecimal shipping = subtotal.compareTo(new java.math.BigDecimal("2000000")) >= 0
                    ? java.math.BigDecimal.ZERO : new java.math.BigDecimal("30000");

            if (freeShipVoucherId != null) {
                Vouchers freeShipVoucher = voucherRepo.findById(freeShipVoucherId).orElse(null);
                if (freeShipVoucher != null && voucherService.isUsable(freeShipVoucher, subtotal)) {
                    // Áp dụng free ship voucher: giảm shipping tối đa maxValue
                    java.math.BigDecimal maxValue = freeShipVoucher.getMaxValue();
                    if (maxValue != null && maxValue.compareTo(java.math.BigDecimal.ZERO) > 0) {
                        // Giảm shipping tối đa maxValue: shipping = max(0, shipping - min(maxValue, shipping))
                        java.math.BigDecimal reduction = maxValue.compareTo(shipping) < 0 ? maxValue : shipping;
                        shipping = shipping.subtract(reduction);
                        if (shipping.compareTo(java.math.BigDecimal.ZERO) < 0) {
                            shipping = java.math.BigDecimal.ZERO;
                        }
                    } else {
                        // Nếu không có maxValue, giảm toàn bộ shipping
                        shipping = java.math.BigDecimal.ZERO;
                    }
                }
                // Nếu voucher không hợp lệ, shipping giữ nguyên giá trị ban đầu
            }

            java.math.BigDecimal grand = subtotal.subtract(discount).add(shipping);
            if (grand.compareTo(java.math.BigDecimal.ZERO) < 0) grand = java.math.BigDecimal.ZERO;

            // Tạo Invoice
            Invoice inv = new Invoice();
            inv.setUser(user);
            inv.setCustomer(customer);
            inv.setVoucher(voucher);
            inv.setRecipientName(req.getRecipientName());
            inv.setPhone(req.getRecipientPhone());
            inv.setStatus(Invoice.InvoiceStatus.pending);
            long ts = System.currentTimeMillis();
            inv.setCode("INV" + ts);
            inv.setOrderType(Invoice.OrderType.online);
            inv.setLineTotal(subtotal);
            inv.setShippingFee(shipping);
            inv.setTotalAmount(grand);
            inv.setAddress(addr.getStreet() + ", " + addr.getWard()
                    + (addr.getDistrict() == null || addr.getDistrict().isBlank() ? "" : ", " + addr.getDistrict())
                    + ", " + addr.getCity());
            inv.setDeliveryDate(java.time.LocalDate.now());
            invoiceRepo.save(inv);

            // Tạo InvoiceDetail với giá đã khuyến mãi
            InvoiceDetail line = new InvoiceDetail();
            line.setInvoice(inv);
            line.setProductDetail(pd);
            line.setQuantity(actualQuantity); // Số lượng thực tế (mua + tặng)
            line.setUnitPrice(finalPrice);
            line.setLineTotal(finalPrice.multiply(java.math.BigDecimal.valueOf(quantity))); // Chỉ tính tiền cho số lượng mua
            line.setStatus(InvoiceDetail.Status.pending);
            line.setCreateDate(java.time.LocalDateTime.now());
            invoiceDetailRepo.save(line);

            // KHÔNG trừ kho ở đây - chỉ trừ khi thanh toán thành công (payment status = completed)
            // Kho đã được kiểm tra ở trên

            // Tạo Payment
            Payments pay = new Payments();
            pay.setInvoice(inv);
            pay.setAmount(grand);
            pay.setMethod(req.getPayMethod());
            pay.setStatus(Payments.PaymentStatus.pending);
            pay.setCreatedAt(java.time.LocalDateTime.now());
            paymentsRepo.save(pay);

            // Xử lý theo payment method
            if (req.getPayMethod() == Payments.PaymentMethod.e_wallet) {
                // VietQR - tạo QR code
                long amountVnd = grand.setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
                String payCode = personalWalletService.genPayCode(inv.getCode());
                pay.setNote("PAYCODE:" + payCode);
                paymentsRepo.save(pay);
                String qrUrl = personalWalletService.buildQrUrl(amountVnd, payCode);
                model.addAttribute("qrUrl", qrUrl);
                model.addAttribute("txnRef", inv.getId());
                model.addAttribute("payCode", payCode);
                model.addAttribute("amountVnd", amountVnd);
                return "App/quetMa";
            }

            // COD - không cần làm gì thêm, chỉ redirect
            ra.addFlashAttribute("info", "Đơn hàng đã được đặt thành công!");
            return "redirect:/thank-you?invoiceId=" + inv.getId();

        } catch (Exception e) {
            e.printStackTrace();
            ra.addFlashAttribute("message", "Không thể thanh toán: " + e.getMessage());
            return "redirect:" + buildPaymentRedirectUrl(cs);
        }
    }

    // Helper method để lấy thông tin promotion (bao gồm type và description)
    // Helper method để extract Y từ description (ví dụ: "Tặng 1" -> 1, "Tặng 2" -> 2)
    private int extractYFromDescription(String description) {
        if (description == null || description.trim().isEmpty()) {
            return 1; // Default: tặng 1
        }
        try {
            // Tìm số trong description sau từ "Tặng"
            java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("(?i)Tặng\\s*(\\d+)");
            java.util.regex.Matcher matcher = pattern.matcher(description.trim());
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        } catch (Exception e) {
            System.err.println("Error extracting Y from description: " + description + " - " + e.getMessage());
        }
        return 1; // Default: tặng 1
    }

    private java.util.Map<String, Object> getPromotionInfo(Long productDetailId) {
        try {
            String promoQuery =
                    "SELECT p.promotion_id, p.promotion_type, p.discount_value, p.description " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();

            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                java.util.Map<String, Object> promoInfo = new java.util.HashMap<>();
                promoInfo.put("id", prow[0]);
                promoInfo.put("type", prow[1]);
                promoInfo.put("value", prow[2]);
                promoInfo.put("description", prow[3]);
                return promoInfo;
            }
        } catch (Exception e) {
            System.err.println("Error getting promotion info: " + e.getMessage());
        }
        return null;
    }

    // Helper method để tính discounted price
    private java.math.BigDecimal getDiscountedPrice(Long productDetailId, java.math.BigDecimal basePrice) {
        try {
            String promoQuery =
                    "SELECT p.promotion_type, p.discount_value " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();

            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                String type = (String) prow[0];
                java.math.BigDecimal value = (java.math.BigDecimal) prow[1];
                return computeDiscountedPrice(basePrice, type, value);
            }
        } catch (Exception e) {
            System.err.println("Error computing discounted price: " + e.getMessage());
        }
        return null;
    }

    // Helper to compute discounted price for percentage and fixed_amount
    private java.math.BigDecimal computeDiscountedPrice(java.math.BigDecimal basePrice, String type, java.math.BigDecimal value) {
        try {
            if (basePrice == null || type == null || value == null) return null;

            if ("percentage".equalsIgnoreCase(type)) {
                java.math.BigDecimal hundred = new java.math.BigDecimal("100");
                java.math.BigDecimal factor = hundred.subtract(value).max(java.math.BigDecimal.ZERO).divide(hundred, 2, RoundingMode.HALF_UP);
                return basePrice.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(type)) {
                return basePrice.subtract(value).max(java.math.BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception e) {
            return null;
        }
    }

    private Users resolveUser(Object principal) {
        if (principal == null) return null;

        // Đăng nhập bằng username/password
        if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            // tuỳ dự án bạn -> có thể là email hoặc phone/username
            return userDao.findByEmail(ud.getUsername())
                    .orElseGet(() -> userDao.findByEmailOrPhone(ud.getUsername()).orElse(null));
        }

        // Đăng nhập bằng OAuth2 (Google, v.v.)
        if (principal instanceof org.springframework.security.oauth2.core.user.OAuth2User ou) {
            String email = ou.getAttribute("email");
            if (email != null) {
                return userDao.findByEmail(email).orElse(null);
            }
        }
        return null;
    }
}
