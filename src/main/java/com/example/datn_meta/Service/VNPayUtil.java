package com.example.datn_meta.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

@Component
public class VNPayUtil {

    public static String hmacSHA512(final String key, final String data) {
        try {
            if (key == null || data == null) {
                throw new NullPointerException();
            }
            final Mac hmac512 = Mac.getInstance("HmacSHA512");
            byte[] hmacKeyBytes = key.getBytes();
            final SecretKeySpec secretKey = new SecretKeySpec(hmacKeyBytes, "HmacSHA512");
            hmac512.init(secretKey);
            byte[] dataBytes = data.getBytes(StandardCharsets.UTF_8);
            byte[] result = hmac512.doFinal(dataBytes);
            StringBuilder sb = new StringBuilder(2 * result.length);
            for (byte b : result) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    public static String getIpAddress(HttpServletRequest request) {
        String ipAddress;
        try {
            ipAddress = request.getHeader("X-FORWARDED-FOR");
            if (ipAddress == null) {
                ipAddress = request.getRemoteAddr();
            }
        } catch (Exception e) {
            ipAddress = "Invalid IP:" + e.getMessage();
        }
        return ipAddress;
    }

    public static String getRandomNumber(int len) {
        Random rnd = new Random();
        String chars = "0123456789";
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    public static String createVNPayPaymentUrl(Map<String, String> params, String hashSecret) {
        // Sort parameters
        Map<String, String> sortedParams = new TreeMap<>(params);
        
        // Build query string
        StringBuilder query = new StringBuilder();
        StringBuilder hashData = new StringBuilder();
        
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                try {
                    if (query.length() > 0) {
                        query.append("&");
                        hashData.append("&");
                    }
                    
                    String encodedValue = URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8.toString());
                    query.append(entry.getKey()).append("=").append(encodedValue);
                    hashData.append(entry.getKey()).append("=").append(entry.getValue());
                } catch (Exception e) {
                    System.err.println("Encoding error for " + entry.getKey() + ": " + e.getMessage());
                }
            }
        }
        
        // Create secure hash
        String secureHash = hmacSHA512(hashSecret, hashData.toString());
        query.append("&vnp_SecureHash=").append(secureHash);
        
        // Debug logging
        System.out.println("Hash Data: " + hashData.toString());
        System.out.println("Secure Hash: " + secureHash);
        
        return query.toString();
    }

    public static boolean validateSignature(Map<String, String> params, String secureHash, String hashSecret) {
        // Create a copy to avoid modifying original
        Map<String, String> paramsForValidation = new HashMap<>(params);
        
        // Remove secure hash from params
        paramsForValidation.remove("vnp_SecureHash");
        paramsForValidation.remove("vnp_SecureHashType");
        
        // Sort parameters
        Map<String, String> sortedParams = new TreeMap<>(paramsForValidation);
        
        // Build hash data
        StringBuilder hashData = new StringBuilder();
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                if (hashData.length() > 0) {
                    hashData.append("&");
                }
                hashData.append(entry.getKey()).append("=").append(entry.getValue());
            }
        }
        
        String calculatedHash = hmacSHA512(hashSecret, hashData.toString());
        
        // Debug logging
        System.out.println("=== VNPay Signature Validation ===");
        System.out.println("Hash Data: " + hashData.toString());
        System.out.println("Received Hash: " + secureHash);
        System.out.println("Calculated Hash: " + calculatedHash);
        System.out.println("Valid: " + calculatedHash.equalsIgnoreCase(secureHash));
        
        return calculatedHash.equalsIgnoreCase(secureHash);
    }
}
