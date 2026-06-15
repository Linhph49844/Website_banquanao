package com.example.datn_meta.Service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class OTPService {
    
    // Lưu trữ OTP tạm thời: email -> {otp, expiryTime}
    private final Map<String, OTPData> otpStorage = new ConcurrentHashMap<>();
    
    // Thời gian hết hạn OTP (5 phút)
    private static final long OTP_EXPIRY_TIME = 5 * 60 * 1000; // 5 phút
    
    /**
     * Tạo mã OTP 6 chữ số
     */
    public String generateOTP() {
        Random random = new Random();
        int otp = 100000 + random.nextInt(900000); // 6 chữ số từ 100000 đến 999999
        return String.valueOf(otp);
    }
    
    /**
     * Lưu OTP cho email
     */
    public void saveOTP(String email, String otp) {
        long expiryTime = System.currentTimeMillis() + OTP_EXPIRY_TIME;
        otpStorage.put(email, new OTPData(otp, expiryTime));
    }
    
    /**
     * Xác thực OTP
     */
    public boolean validateOTP(String email, String otp) {
        OTPData data = otpStorage.get(email);
        if (data == null) {
            return false; // Không có OTP cho email này
        }
        
        // Kiểm tra hết hạn
        if (System.currentTimeMillis() > data.expiryTime) {
            otpStorage.remove(email); // Xóa OTP đã hết hạn
            return false;
        }
        
        // Kiểm tra OTP có khớp không
        if (data.otp.equals(otp)) {
            otpStorage.remove(email); // Xóa OTP sau khi xác thực thành công
            return true;
        }
        
        return false;
    }
    
    /**
     * Xóa OTP (sau khi đổi mật khẩu thành công)
     */
    public void removeOTP(String email) {
        otpStorage.remove(email);
    }
    
    /**
     * Kiểm tra OTP còn hiệu lực không
     */
    public boolean isOTPValid(String email) {
        OTPData data = otpStorage.get(email);
        if (data == null) {
            return false;
        }
        return System.currentTimeMillis() <= data.expiryTime;
    }
    
    /**
     * Lấy OTP (không xóa)
     */
    public String getOTP(String email) {
        OTPData data = otpStorage.get(email);
        if (data == null) {
            return null;
        }
        if (System.currentTimeMillis() > data.expiryTime) {
            otpStorage.remove(email);
            return null;
        }
        return data.otp;
    }
    
    /**
     * Lớp lưu trữ dữ liệu OTP
     */
    private static class OTPData {
        String otp;
        long expiryTime;
        
        OTPData(String otp, long expiryTime) {
            this.otp = otp;
            this.expiryTime = expiryTime;
        }
    }
}

