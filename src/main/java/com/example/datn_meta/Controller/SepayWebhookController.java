package com.example.datn_meta.Controller;

import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Service.PaymentService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(prefix = "sepay.webhook", name = "enabled", havingValue = "true")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/sepay")
public class SepayWebhookController {

    private final PaymentService paymentService;
    private final PaymentRepository paymentRepo;
    private final InvoiceRepository invoiceRepo;

    /** PayCode: INV{invoiceId} hoặc INV{invoiceId}-XXXX (bao dung: dấu -/_/space, lowercase cũng match) */
    private static final Pattern PAYCODE_RE =
            Pattern.compile("(?i)\\bINV\\s*([0-9]+)(?:[\\-_\\s]*([A-Z0-9]{3,12}))?\\b");

    /** InvoiceCode: INV + timestamp (>= 10 chữ số) – trường hợp memo chỉ chứa mã đơn kiểu INV1763... */
    private static final Pattern INVOICE_CODE_RE =
            Pattern.compile("\\bINV[0-9]{10,}\\b");

    /* ===================== ENTRY-POINTS ===================== */

    /** 1) Webhook – FORM (application/x-www-form-urlencoded) */
    @PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @Transactional
    public ResponseEntity<?> webhookForm(@RequestParam Map<String, String> form,
                                         @RequestHeader Map<String, String> headers) {
        return handle(new HashMap<>(form), headers);
    }

    /** 2) Webhook – JSON (application/json) */
    @PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    public ResponseEntity<?> webhookJson(@RequestBody Map<String, Object> json,
                                         @RequestHeader Map<String, String> headers) {
        return handle(new HashMap<>(json), headers);
    }

    /** 3) GET test tiện tay (chỉ để thử nhanh) */
    @GetMapping("/webhook")
    @Transactional
    public ResponseEntity<?> webhookGet(@RequestParam Map<String, String> qs,
                                        @RequestHeader Map<String, String> headers) {
        return handle(new HashMap<>(qs), headers);
    }

    /* ===================== CORE LOGIC ===================== */

    private ResponseEntity<?> handle(Map<String, Object> p, Map<String, String> headers) {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            System.err.println("========================================");
            System.err.println("[SEPAY WEBHOOK] Received payload: " + p);
            System.err.println("[SEPAY WEBHOOK] Headers: " + headers);
            System.err.println("========================================");
            out.put("received", p);

            /* --- 1) Thành công? (Sepay thường có transferType=in khi tiền vào) --- */
            String statusOrType = s(first(p.get("status"), p.get("transferType"), "in"));
            boolean ok = isSuccess(statusOrType);
            out.put("statusField", statusOrType);
            if (!ok) {
                out.put("applied", false);
                out.put("reason", "not-success");
                return ResponseEntity.ok(out);
            }

            /* --- 2) Lấy memo / nội dung CK --- */
            String memo = s(first(p.get("description"), p.get("content"), p.get("remark"), p.get("memo"), ""));
            System.out.println("[SEPAY] Memo: " + memo);
            out.put("memo", memo);

            /* --- 3) Bank Txn Id --- */
            String bankTxn = s(first(p.get("txn_id"), p.get("transId"), p.get("transactionId"),
                    p.get("referenceCode"), p.get("code"), p.get("id")));
            out.put("bankTxn", bankTxn);

            /* --- 4) Số tiền (VND) --- */
            long amountVnd = toLongVnd(first(p.get("amount"), p.get("money"), p.get("total"),
                    p.get("amt"), p.get("transferAmount"), 0));
            out.put("amountVnd", amountVnd);

            /* --- 5) Tìm invoice theo PayCode hoặc InvoiceCode --- */
            Long invoiceId = null;
            String invoiceCode = null;

            // 5a. Ưu tiên match InvoiceCode (INV + timestamp) trước
            if (memo != null) {
                Matcher m2 = INVOICE_CODE_RE.matcher(memo);
                if (m2.find()) {
                    invoiceCode = m2.group(0).toUpperCase(Locale.ROOT);
                    System.out.println("[SEPAY] Matched InvoiceCode: " + invoiceCode);
                    out.put("matchedInvoiceCode", invoiceCode);
                    Optional<Invoice> optInv = invoiceRepo.findByCode(invoiceCode);
                    if (optInv.isPresent()) {
                        invoiceId = optInv.get().getId();
                        System.out.println("[SEPAY] Found invoice ID from DB: " + invoiceId);
                    } else {
                        System.out.println("[SEPAY] Invoice not found in DB for code: " + invoiceCode);
                    }
                }
            }

            // 5b. Nếu chưa có invoiceId, thử match PayCode: INV{id}[-suffix]
            if (invoiceId == null && memo != null) {
                Matcher m = PAYCODE_RE.matcher(memo);
                if (m.find()) {
                    try {
                        invoiceId = Long.parseLong(m.group(1));
                        System.out.println("[SEPAY] Matched PayCode: INV" + invoiceId);
                        out.put("matched", m.group(0));
                    } catch (NumberFormatException e) {
                        System.out.println("[SEPAY] Invalid PayCode ID: " + m.group(1));
                    }
                }
            }

            out.put("invoiceId", invoiceId);
            out.put("invoiceCode", invoiceCode);

            if (invoiceId == null) {
                System.out.println("[SEPAY] ❌ No invoice found - memo: " + memo);
                out.put("applied", false);
                out.put("reason", "no-paycode");
                return ResponseEntity.ok(out);
            }

            /* --- 6) Lấy payment pending của invoice --- */
            var optPay = paymentRepo.findByInvoice_Id(invoiceId);
            if (optPay.isEmpty()) {
                out.put("applied", false);
                out.put("reason", "no-payment");
                return ResponseEntity.ok(out);
            }
            Payments pay = optPay.get();
            out.put("paymentStatus", pay.getStatus().name());

            // Idempotent
            if (pay.getStatus() == Payments.PaymentStatus.completed) {
                out.put("applied", true);
                out.put("idempotent", true);
                return ResponseEntity.ok(out);
            }

            /* --- 7) Kiểm tra số tiền --- */
            long expected = pay.getAmount().setScale(0, RoundingMode.HALF_UP).longValueExact();
            out.put("expected", expected);
            System.out.println("[SEPAY] Amount check - Expected: " + expected + ", Received: " + amountVnd);
            if (amountVnd != expected) {
                System.out.println("[SEPAY] ❌ Amount mismatch!");
                pay.setNote(appendNote(pay.getNote(),
                        "[WEBHOOK] Amount mismatch: got=" + amountVnd + ", expected=" + expected + "; memo=" + memo));
                paymentRepo.save(pay);
                out.put("applied", false);
                out.put("reason", "amount-mismatch");
                return ResponseEntity.ok(out);
            }

            /* --- 8) Ghi dấu vết payCode/invoiceCode vào note (không bắt buộc) --- */
            String seen = (String) out.getOrDefault("matched", out.get("matchedInvoiceCode"));
            if (seen != null) {
                String cur = pay.getNote() == null ? "" : pay.getNote();
                if (!cur.toUpperCase(Locale.ROOT).contains(seen.toUpperCase(Locale.ROOT))) {
                    pay.setNote(appendNote(pay.getNote(), "[WEBHOOK] seen=" + seen));
                    paymentRepo.save(pay);
                }
            }

            /* --- 9) Chốt đơn --- */
            System.out.println("[SEPAY] ✅ All checks passed - Marking as paid for invoice: " + invoiceId);
            paymentService.markPaid(invoiceId, "sepay:" + (bankTxn == null ? "" : bankTxn));
            System.out.println("[SEPAY] ✅ Payment marked as completed!");
            out.put("applied", true);
            out.put("paymentStatusAfter", "completed");

            return ResponseEntity.ok(out);

        } catch (Exception e) {
            e.printStackTrace();
            out.put("applied", false);
            out.put("error", e.getMessage());
            return ResponseEntity.ok(out);
        }
    }

    /* ===================== HELPERS ===================== */

    private static Object first(Object... arr) {
        for (Object o : arr) if (o != null) return o;
        return null;
    }
    private static String s(Object o) { return o == null ? null : String.valueOf(o); }

    /** Parse "100.000", "100,000", "100000.00", … thành 100000 (long) */
    private static long toLongVnd(Object v) {
        try {
            String s = String.valueOf(v);
            if (s == null) return 0L;
            s = s.replaceAll("[^0-9]", "");
            return s.isBlank() ? 0L : Long.parseLong(s);
        } catch (Exception e) { return 0L; }
    }

    /** success nếu status chứa success/completed/"00" hoặc transferType=in */
    private static boolean isSuccess(String status) {
        if (status == null) return false;
        String s = status.toLowerCase(Locale.ROOT);
        return s.contains("success") || s.contains("completed") || s.equals("00") || s.equals("in");
    }

    private static String appendNote(String current, String line) {
        return (current == null || current.isBlank()) ? line : current + "\n" + line;
    }
}




