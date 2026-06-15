package com.example.datn_meta.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.PaymentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Service để chủ động kiểm tra giao dịch từ Sepay API
 * Thay vì đợi webhook, service này sẽ gọi API Sepay để kiểm tra xem có giao dịch nào match với invoice không
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SepayService {

    private final PaymentRepository paymentRepo;
    private final InvoiceRepository invoiceRepo;
    private final PaymentService paymentService;
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${sepay.api.url:https://my.sepay.vn/userapi}")
    private String sepayApiUrl;

    @Value("${sepay.api.token:}")
    private String sepayApiToken;

    @Value("${sepay.account.number:}")
    private String accountNumber;

    /** Pattern để match mã hóa đơn trong nội dung chuyển khoản */
    private static final Pattern INVOICE_CODE_PATTERN = Pattern.compile("INV[0-9]{10,}");
    private static final Pattern PAYCODE_PATTERN = Pattern.compile("(?i)\\bINV\\s*([0-9]+)");

    /**
     * Kiểm tra thanh toán cho một invoice bằng cách gọi Sepay API
     * @param invoiceId ID của hóa đơn cần kiểm tra
     * @return Map chứa kết quả kiểm tra (paid, status, amount, ...)
     */
    public Map<String, Object> checkPaymentFromSepay(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();
        result.put("invoiceId", invoiceId);

        try {
            // 1. Lấy thông tin invoice và payment từ DB
            Optional<Invoice> optInvoice = invoiceRepo.findById(invoiceId);
            if (optInvoice.isEmpty()) {
                log.warn("❌ Invoice {} not found", invoiceId);
                result.put("paid", false);
                result.put("error", "Invoice not found");
                return result;
            }

            Invoice invoice = optInvoice.get();
            String invoiceCode = invoice.getCode();
            BigDecimal expectedAmount = invoice.getTotalAmount();

            // 2. Kiểm tra xem đã có payment completed chưa
            Optional<Payments> optPayment = paymentRepo.findByInvoice_Id(invoiceId);
            if (optPayment.isPresent()) {
                Payments payment = optPayment.get();
                if (payment.getStatus() == Payments.PaymentStatus.completed) {
                    log.info("✅ Invoice {} already paid in DB", invoiceId);
                    result.put("paid", true);
                    result.put("status", "completed");
                    result.put("source", "database");
                    return result;
                }
                // Lấy expected amount từ payment nếu có
                if (payment.getAmount() != null) {
                    expectedAmount = payment.getAmount();
                }
            }

            result.put("invoiceCode", invoiceCode);
            result.put("expectedAmount", expectedAmount);

            // 3. Gọi Sepay API để lấy danh sách giao dịch gần đây
            List<Map<String, Object>> transactions = fetchRecentTransactions();
            if (transactions == null || transactions.isEmpty()) {
                log.info("📭 No recent transactions from Sepay");
                result.put("paid", false);
                result.put("status", "pending");
                result.put("message", "No matching transaction found");
                return result;
            }

            // 4. Tìm giao dịch match với invoice
            for (Map<String, Object> txn : transactions) {
                if (isMatchingTransaction(txn, invoiceId, invoiceCode, expectedAmount)) {
                    log.info("✅ Found matching transaction for invoice {}: {}", invoiceId, txn);
                    
                    // 5. Cập nhật payment status thành completed
                    String bankTxnId = String.valueOf(txn.getOrDefault("id", txn.getOrDefault("transaction_number", "")));
                    try {
                        paymentService.markPaid(invoiceId, "sepay-api:" + bankTxnId);
                        log.info("✅ Payment marked as completed for invoice {}", invoiceId);
                    } catch (Exception e) {
                        log.error("⚠️ Error marking payment as paid: {}", e.getMessage());
                    }

                    result.put("paid", true);
                    result.put("status", "completed");
                    result.put("source", "sepay-api");
                    result.put("transaction", txn);
                    return result;
                }
            }

            // Không tìm thấy giao dịch match
            result.put("paid", false);
            result.put("status", "pending");
            result.put("message", "No matching transaction found");
            result.put("transactionsChecked", transactions.size());

        } catch (Exception e) {
            log.error("❌ Error checking payment from Sepay: {}", e.getMessage(), e);
            result.put("paid", false);
            result.put("error", e.getMessage());
        }

        return result;
    }

    /**
     * Gọi Sepay API để lấy danh sách giao dịch gần đây
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchRecentTransactions() {
        try {
            if (sepayApiToken == null || sepayApiToken.isBlank()) {
                log.warn("⚠️ Sepay API token not configured");
                return null;
            }

            String url = sepayApiUrl + "/transactions/list?account_number=" + accountNumber + "&limit=20";
            
            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", "Bearer " + sepayApiToken);
            headers.set("Content-Type", "application/json");

            HttpEntity<String> entity = new HttpEntity<>(headers);
            
            log.info("📡 Calling Sepay API: {}", url);
            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Map<String, Object> body = response.getBody();
                log.info("📥 Sepay API response: status={}", body.get("status"));
                
                // Sepay API trả về { status: 200, transactions: [...] }
                Object transactions = body.get("transactions");
                if (transactions instanceof List) {
                    return (List<Map<String, Object>>) transactions;
                }
            }
        } catch (Exception e) {
            log.error("❌ Error fetching transactions from Sepay: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Kiểm tra xem giao dịch có match với invoice không
     */
    private boolean isMatchingTransaction(Map<String, Object> txn, Long invoiceId, String invoiceCode, BigDecimal expectedAmount) {
        try {
            // Chỉ xét giao dịch "in" (tiền vào)
            String transferType = String.valueOf(txn.getOrDefault("transaction_type", txn.getOrDefault("transferType", "")));
            if (!"in".equalsIgnoreCase(transferType)) {
                return false;
            }

            // Lấy nội dung chuyển khoản
            String content = String.valueOf(txn.getOrDefault("transaction_content", 
                            txn.getOrDefault("content", 
                            txn.getOrDefault("description", ""))));
            
            if (content == null || content.isBlank()) {
                return false;
            }

            log.debug("🔍 Checking transaction: content='{}', amount={}", content, txn.get("amount_in"));

            // Match theo invoice code (INV + timestamp)
            if (invoiceCode != null) {
                Matcher m = INVOICE_CODE_PATTERN.matcher(content.toUpperCase());
                if (m.find() && m.group().equals(invoiceCode.toUpperCase())) {
                    // Kiểm tra số tiền
                    return checkAmount(txn, expectedAmount);
                }
            }

            // Match theo INV{invoiceId}
            Matcher m2 = PAYCODE_PATTERN.matcher(content);
            if (m2.find()) {
                try {
                    Long foundId = Long.parseLong(m2.group(1));
                    if (foundId.equals(invoiceId)) {
                        return checkAmount(txn, expectedAmount);
                    }
                } catch (NumberFormatException ignored) {}
            }

        } catch (Exception e) {
            log.error("Error checking transaction match: {}", e.getMessage());
        }
        return false;
    }

    /**
     * Kiểm tra số tiền giao dịch có khớp với expected amount không
     */
    private boolean checkAmount(Map<String, Object> txn, BigDecimal expectedAmount) {
        try {
            Object amountObj = txn.getOrDefault("amount_in", txn.getOrDefault("amount", 0));
            long txnAmount = 0;
            
            if (amountObj instanceof Number) {
                txnAmount = ((Number) amountObj).longValue();
            } else {
                String amountStr = String.valueOf(amountObj).replaceAll("[^0-9]", "");
                if (!amountStr.isEmpty()) {
                    txnAmount = Long.parseLong(amountStr);
                }
            }

            long expected = expectedAmount.setScale(0, RoundingMode.HALF_UP).longValue();
            
            log.debug("💰 Amount check: transaction={}, expected={}", txnAmount, expected);
            return txnAmount == expected;
            
        } catch (Exception e) {
            log.error("Error checking amount: {}", e.getMessage());
            return false;
        }
    }
}
