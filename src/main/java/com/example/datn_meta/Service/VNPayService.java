package com.example.datn_meta.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.datn_meta.AppConfig.VNPayConfig;

import jakarta.servlet.http.HttpServletRequest;

@Service
public class VNPayService {

    @Autowired
    private VNPayConfig vnpayConfig;

    @Value("${bank.id}")
    private String bankId;

    @Value("${bank.account-no}")
    private String bankAccountNo;

    @Value("${bank.account-name}")
    private String bankAccountName;

    public String createPaymentUrl(Long invoiceId, long amount, String orderInfo, HttpServletRequest request) {
        Map<String, String> vnpParams = new HashMap<>();
        
        vnpParams.put("vnp_Version", VNPayConfig.VERSION);
        vnpParams.put("vnp_Command", VNPayConfig.COMMAND);
        vnpParams.put("vnp_TmnCode", vnpayConfig.getTmnCode());
        vnpParams.put("vnp_Amount", String.valueOf(amount * 100)); // VNPay requires amount in VND cents
        vnpParams.put("vnp_CurrCode", VNPayConfig.CURRENCY_CODE);
        vnpParams.put("vnp_TxnRef", invoiceId.toString());
        vnpParams.put("vnp_OrderInfo", orderInfo);
        vnpParams.put("vnp_OrderType", VNPayConfig.ORDER_TYPE);
        vnpParams.put("vnp_Locale", VNPayConfig.LOCALE);
        vnpParams.put("vnp_ReturnUrl", vnpayConfig.getReturnUrl());
        vnpParams.put("vnp_IpAddr", VNPayUtil.getIpAddress(request));

        Calendar cld = Calendar.getInstance(TimeZone.getTimeZone("Etc/GMT+7"));
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        String vnp_CreateDate = formatter.format(cld.getTime());
        vnpParams.put("vnp_CreateDate", vnp_CreateDate);

        cld.add(Calendar.MINUTE, VNPayConfig.EXPIRE_MINUTES);
        String vnp_ExpireDate = formatter.format(cld.getTime());
        vnpParams.put("vnp_ExpireDate", vnp_ExpireDate);

        String queryUrl = VNPayUtil.createVNPayPaymentUrl(vnpParams, vnpayConfig.getHashSecret());
        return vnpayConfig.getVnpayUrl() + "?" + queryUrl;
    }

    public Map<String, String> validateReturn(HttpServletRequest request) {
        Map<String, String> fields = new HashMap<>();
        for (Enumeration<String> params = request.getParameterNames(); params.hasMoreElements();) {
            String fieldName = params.nextElement();
            String fieldValue = request.getParameter(fieldName);
            if (fieldValue != null && fieldValue.length() > 0) {
                fields.put(fieldName, fieldValue);
            }
        }

        String vnp_SecureHash = request.getParameter("vnp_SecureHash");
        fields.remove("vnp_SecureHashType");
        fields.remove("vnp_SecureHash");

        boolean isValid = VNPayUtil.validateSignature(fields, vnp_SecureHash, vnpayConfig.getHashSecret());
        
        Map<String, String> result = new HashMap<>();
        result.put("isValid", String.valueOf(isValid));
        result.put("responseCode", fields.get("vnp_ResponseCode"));
        result.put("transactionId", fields.get("vnp_TransactionNo"));
        result.put("invoiceId", fields.get("vnp_TxnRef"));
        result.put("amount", fields.get("vnp_Amount"));
        result.put("bankCode", fields.get("vnp_BankCode"));
        result.put("payDate", fields.get("vnp_PayDate"));
        
        return result;
    }

    public String generateVietQR(String bankId, String accountNo, String accountName, long amount, String content) {
        // VietQR format: https://img.vietqr.io/image/[BANK_ID]-[ACCOUNT_NO]-[TEMPLATE].png?amount=[AMOUNT]&addInfo=[CONTENT]&accountName=[ACCOUNT_NAME]
        try {
            String encodedContent = URLEncoder.encode(content, StandardCharsets.UTF_8.toString());
            String encodedAccountName = URLEncoder.encode(accountName, StandardCharsets.UTF_8.toString());
            
            return String.format("https://img.vietqr.io/image/%s-%s-compact.png?amount=%d&addInfo=%s&accountName=%s",
                    bankId, accountNo, amount, encodedContent, encodedAccountName);
        } catch (Exception e) {
            return "";
        }
    }

    // Overloaded method using default bank config
    public String generateVietQR(long amount, String content) {
        return generateVietQR(this.bankId, this.bankAccountNo, this.bankAccountName, amount, content);
    }

    // Backward compatibility methods for old code that uses buildPayUrl and validateReturn(Map, String)
    public String buildPayUrl(Long invoiceId, long amountVnd, String clientIp) {
        Map<String, String> vnpParams = new HashMap<>();
        
        vnpParams.put("vnp_Version", VNPayConfig.VERSION);
        vnpParams.put("vnp_Command", VNPayConfig.COMMAND);
        vnpParams.put("vnp_TmnCode", vnpayConfig.getTmnCode());
        vnpParams.put("vnp_Amount", String.valueOf(amountVnd * 100));
        vnpParams.put("vnp_CurrCode", VNPayConfig.CURRENCY_CODE);
        vnpParams.put("vnp_TxnRef", invoiceId.toString());
        vnpParams.put("vnp_OrderInfo", "Thanh toan don #" + invoiceId);
        vnpParams.put("vnp_OrderType", VNPayConfig.ORDER_TYPE);
        vnpParams.put("vnp_Locale", VNPayConfig.LOCALE);
        vnpParams.put("vnp_ReturnUrl", vnpayConfig.getReturnUrl());
        vnpParams.put("vnp_IpAddr", clientIp);

        Calendar cld = Calendar.getInstance(TimeZone.getTimeZone("Etc/GMT+7"));
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        String vnp_CreateDate = formatter.format(cld.getTime());
        vnpParams.put("vnp_CreateDate", vnp_CreateDate);

        cld.add(Calendar.MINUTE, VNPayConfig.EXPIRE_MINUTES);
        String vnp_ExpireDate = formatter.format(cld.getTime());
        vnpParams.put("vnp_ExpireDate", vnp_ExpireDate);

        String queryUrl = VNPayUtil.createVNPayPaymentUrl(vnpParams, vnpayConfig.getHashSecret());
        return vnpayConfig.getVnpayUrl() + "?" + queryUrl;
    }

    public boolean validateReturn(Map<String, String> paramsNoHash, String receivedHash) {
        boolean isValid = VNPayUtil.validateSignature(paramsNoHash, receivedHash, vnpayConfig.getHashSecret());
        return isValid;
    }
}