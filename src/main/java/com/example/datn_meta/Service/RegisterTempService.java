package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Users;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service để lưu trữ thông tin đăng ký tạm thời trong khi chờ xác thực OTP
 */
@Service
public class RegisterTempService {
    
    // Lưu trữ thông tin đăng ký tạm thời: email -> User data
    private final Map<String, RegisterTempData> tempStorage = new ConcurrentHashMap<>();
    
    // Thời gian hết hạn (10 phút)
    private static final long TEMP_DATA_EXPIRY_TIME = 10 * 60 * 1000; // 10 phút
    
    /**
     * Lưu thông tin đăng ký tạm thời
     */
    public void saveTempRegister(String email, Users user, String confirmPassword) {
        long expiryTime = System.currentTimeMillis() + TEMP_DATA_EXPIRY_TIME;
        tempStorage.put(email, new RegisterTempData(user, confirmPassword, expiryTime));
    }
    
    /**
     * Lấy thông tin đăng ký tạm thời
     */
    public RegisterTempData getTempRegister(String email) {
        RegisterTempData data = tempStorage.get(email);
        if (data == null) {
            return null;
        }
        
        // Kiểm tra hết hạn
        if (System.currentTimeMillis() > data.expiryTime) {
            tempStorage.remove(email);
            return null;
        }
        
        return data;
    }
    
    /**
     * Xóa thông tin đăng ký tạm thời (sau khi đăng ký thành công)
     */
    public void removeTempRegister(String email) {
        tempStorage.remove(email);
    }
    
    /**
     * Kiểm tra thông tin đăng ký tạm thời còn hiệu lực không
     */
    public boolean isTempRegisterValid(String email) {
        RegisterTempData data = tempStorage.get(email);
        if (data == null) {
            return false;
        }
        return System.currentTimeMillis() <= data.expiryTime;
    }
    
    /**
     * Lớp lưu trữ dữ liệu đăng ký tạm thời
     */
    public static class RegisterTempData {
        private Users user;
        private String confirmPassword;
        private long expiryTime;
        
        public RegisterTempData(Users user, String confirmPassword, long expiryTime) {
            this.user = user;
            this.confirmPassword = confirmPassword;
            this.expiryTime = expiryTime;
        }
        
        public Users getUser() {
            return user;
        }
        
        public String getConfirmPassword() {
            return confirmPassword;
        }
        
        public long getExpiryTime() {
            return expiryTime;
        }
    }
}


