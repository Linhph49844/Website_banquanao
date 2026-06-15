package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.EmailService;
import com.example.datn_meta.Service.OTPService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@Controller
@RequestMapping("/auth")
public class PasswordController {

    @Autowired
    private UserDao userDao;

    @Autowired
    private OTPService otpService;

    @Autowired
    private EmailService emailService;

    /**
     * Hiển thị form quên mật khẩu
     */
    @GetMapping("/forgot-password")
    public String showForgotPasswordForm() {
        return "Auth/forgot-password";
    }

    /**
     * Hiển thị form đổi mật khẩu
     */
    @GetMapping("/change-password")
    public String showChangePasswordForm() {
        return "Auth/change-password";
    }

    /**
     * Gửi OTP cho quên mật khẩu
     */
    @PostMapping("/send-otp-forgot")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendOTPForForgot(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập email!"));
            }

            // Kiểm tra email có tồn tại trong hệ thống không
            Optional<Users> userOpt = userDao.findByEmail(email.trim());
            if (userOpt.isEmpty()) {
                // Email không tồn tại -> báo lỗi và KHÔNG gửi OTP
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không tồn tại trong hệ thống! Vui lòng kiểm tra lại email hoặc đăng ký tài khoản mới."));
            }

            // Email tồn tại -> tạo và gửi OTP
            // Tạo và lưu OTP
            String otp = otpService.generateOTP();
            otpService.saveOTP(email.trim(), otp);

            // Gửi email OTP
            emailService.sendOTPEmail(email.trim(), otp, "quên mật khẩu");

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Mã OTP đã được gửi đến email của bạn. Vui lòng kiểm tra hộp thư!"
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    /**
     * Gửi OTP cho đổi mật khẩu
     */
    @PostMapping("/send-otp-change")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendOTPForChange(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập email!"));
            }

            // Kiểm tra email có tồn tại không
            Optional<Users> userOpt = userDao.findByEmail(email);
            if (userOpt.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không tồn tại trong hệ thống!"));
            }

            // Tạo và lưu OTP
            String otp = otpService.generateOTP();
            otpService.saveOTP(email, otp);

            // Gửi email OTP
            emailService.sendOTPEmail(email, otp, "đổi mật khẩu");

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Mã OTP đã được gửi đến email của bạn. Vui lòng kiểm tra hộp thư!"
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    /**
     * Xác nhận OTP (chỉ verify, không đổi mật khẩu)
     */
    @PostMapping("/verify-otp-only")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> verifyOTPOnly(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String otp = request.get("otp");

            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không được để trống!"));
            }

            if (otp == null || otp.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mã OTP!"));
            }

            // Kiểm tra OTP có tồn tại và còn hiệu lực không
            if (!otpService.isOTPValid(email)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mã OTP không tồn tại hoặc đã hết hạn!"));
            }

            // Lấy OTP từ storage để verify (không xóa)
            String storedOTP = otpService.getOTP(email);
            if (storedOTP == null || !storedOTP.equals(otp)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mã OTP không đúng!"));
            }

            // Lưu lại OTP đã verify để bước sau sử dụng (không xóa OTP gốc)
            otpService.saveOTP(email + "_verified", otp);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Xác thực OTP thành công!"
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    /**
     * Xác nhận OTP và đặt mật khẩu mới (quên mật khẩu)
     */
    @PostMapping("/verify-otp-forgot")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> verifyOTPAndResetPassword(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String otp = request.get("otp");
            String newPassword = request.get("newPassword");
            String confirmPassword = request.get("confirmPassword");

            // Validation
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không được để trống!"));
            }

            if (otp == null || otp.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mã OTP!"));
            }

            if (newPassword == null || newPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mật khẩu mới!"));
            }

            if (newPassword.length() < 6) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu phải có ít nhất 6 ký tự!"));
            }

            if (!newPassword.equals(confirmPassword)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu nhập lại không khớp!"));
            }

            // Kiểm tra OTP đã được verify ở bước trước
            String verifiedOTP = otpService.isOTPValid(email + "_verified") ? 
                otpService.getOTP(email + "_verified") : null;
            
            if (verifiedOTP == null || !verifiedOTP.equals(otp)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng xác thực OTP trước!"));
            }
            
            // Xóa verified OTP và OTP gốc sau khi verify thành công
            otpService.removeOTP(email + "_verified");

            // Tìm user và cập nhật mật khẩu
            Optional<Users> userOpt = userDao.findByEmail(email);
            if (userOpt.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không tồn tại trong hệ thống!"));
            }

            Users user = userOpt.get();
            user.setPassword(newPassword);
            userDao.save(user);

            // Xóa OTP sau khi đổi mật khẩu thành công
            otpService.removeOTP(email);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Đặt lại mật khẩu thành công! Vui lòng đăng nhập với mật khẩu mới."
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    /**
     * Xác nhận OTP và đổi mật khẩu (đổi mật khẩu - cần mật khẩu cũ)
     */
    @PostMapping("/verify-otp-change")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> verifyOTPAndChangePassword(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String oldPassword = request.get("oldPassword");
            String otp = request.get("otp");
            String newPassword = request.get("newPassword");
            String confirmPassword = request.get("confirmPassword");

            // Validation
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không được để trống!"));
            }

            if (oldPassword == null || oldPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mật khẩu cũ!"));
            }

            if (otp == null || otp.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mã OTP!"));
            }

            if (newPassword == null || newPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mật khẩu mới!"));
            }

            if (newPassword.length() < 6) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu phải có ít nhất 6 ký tự!"));
            }

            if (!newPassword.equals(confirmPassword)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu nhập lại không khớp!"));
            }

            // Kiểm tra mật khẩu cũ
            Optional<Users> userOpt = userDao.findByEmail(email);
            if (userOpt.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không tồn tại trong hệ thống!"));
            }

            Users user = userOpt.get();
            if (!oldPassword.equals(user.getPassword())) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu cũ không đúng!"));
            }

            // Kiểm tra mật khẩu mới không trùng với mật khẩu cũ
            if (oldPassword.equals(newPassword)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu mới phải khác mật khẩu cũ!"));
            }

            // Xác thực OTP
            if (!otpService.validateOTP(email, otp)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mã OTP không hợp lệ hoặc đã hết hạn!"));
            }

            // Cập nhật mật khẩu mới
            user.setPassword(newPassword);
            userDao.save(user);

            // Xóa OTP sau khi đổi mật khẩu thành công
            otpService.removeOTP(email);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Đổi mật khẩu thành công! Vui lòng đăng nhập lại với mật khẩu mới."
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    /**
     * Đổi mật khẩu đơn giản (không cần OTP) - cho user đang đăng nhập
     */
    @PostMapping("/change-password-simple")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> changePasswordSimple(
            @RequestBody Map<String, String> request,
            Authentication authentication) {
        try {
            String oldPassword = request.get("oldPassword");
            String newPassword = request.get("newPassword");
            String confirmPassword = request.get("confirmPassword");

            // Validation
            if (oldPassword == null || oldPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mật khẩu cũ!"));
            }

            if (newPassword == null || newPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Vui lòng nhập mật khẩu mới!"));
            }

            if (newPassword.length() < 6) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu phải có ít nhất 6 ký tự!"));
            }

            if (!newPassword.equals(confirmPassword)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu nhập lại không khớp!"));
            }

            // Lấy email từ user đang đăng nhập
            if (authentication == null) {
                return ResponseEntity.status(401)
                    .body(Map.of("success", false, "message", "Vui lòng đăng nhập!"));
            }

            String email = null;
            Object principal = authentication.getPrincipal();
            
            if (principal instanceof Users) {
                email = ((Users) principal).getEmail();
            } else if (principal instanceof UserDetails) {
                String username = ((UserDetails) principal).getUsername();
                // Username có thể là email hoặc phone
                Optional<Users> userOpt = userDao.findByEmailOrPhone(username);
                if (userOpt.isPresent()) {
                    email = userOpt.get().getEmail();
                }
            } else if (principal instanceof OAuth2User) {
                email = ((OAuth2User) principal).getAttribute("email");
            }

            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.status(401)
                    .body(Map.of("success", false, "message", "Không thể xác định email của bạn!"));
            }

            // Tìm user
            Optional<Users> userOpt = userDao.findByEmail(email);
            if (userOpt.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Không tìm thấy tài khoản!"));
            }

            Users user = userOpt.get();

            // Kiểm tra mật khẩu cũ
            if (!oldPassword.equals(user.getPassword())) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu cũ không đúng!"));
            }

            // Kiểm tra mật khẩu mới không trùng với mật khẩu cũ
            if (oldPassword.equals(newPassword)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mật khẩu mới phải khác mật khẩu cũ!"));
            }

            // Cập nhật mật khẩu mới
            user.setPassword(newPassword);
            userDao.save(user);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Đã đổi mật khẩu thành công. Vui lòng đăng nhập lại!"
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }
}

