package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.RegisterRequest;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Repository.CustomerRepository;
import com.example.datn_meta.Service.JWTService;
import com.example.datn_meta.Service.OTPService;
import com.example.datn_meta.Service.EmailService;
import com.example.datn_meta.Service.RegisterTempService;
import com.example.datn_meta.Service.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Controller
@RequestMapping("/auth")
@RequiredArgsConstructor
public class LoginController {
    @Autowired
     AuthenticationManager authenticationManager;
    @Autowired
    JWTService jwtService;
    @Autowired
    UserDao userDao;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    CustomerRepository customerRepository;
    @Autowired
    OTPService otpService;
    @Autowired
    EmailService emailService;
    @Autowired
    RegisterTempService registerTempService;
    @Autowired
    CustomerService customerService;

    // Hiển thị form login
    @GetMapping("/login")
    public String showLoginForm() {
        return "Auth/login"; // => templates/Auth/login.html
    }
    // Hiển thị form đăng ký
    @GetMapping("/register")
    public String showRegisterForm(Model model) {
        model.addAttribute("user", new Users());
        return "Auth/register"; // templates/Auth/register.html
    }

    // Kiểm tra email đã tồn tại chưa (AJAX)
    @GetMapping("/check-email")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> checkEmail(@RequestParam String email) {
        boolean exists = userDao.findByEmail(email).isPresent();
        return ResponseEntity.ok(Map.of("exists", exists));
    }

    // Kiểm tra số điện thoại đã tồn tại chưa (AJAX)
    @GetMapping("/check-phone")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> checkPhone(@RequestParam String phone) {
        boolean exists = userDao.findByPhoneNumber(phone).isPresent();
        return ResponseEntity.ok(Map.of("exists", exists));
    }

    // Xử lý đăng ký - đăng ký trực tiếp
    @PostMapping("/register")
    public String register(@ModelAttribute("user") Users user,
                           RedirectAttributes redirectAttributes,
                           @RequestParam("confirmPassword") String confirmPassword) {

        // Check confirmPassword
        if (user.getPassword() == null || !user.getPassword().equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("error", "Mật khẩu nhập lại không khớp!");
            return "redirect:/auth/register";
        }

        // Nếu email đã tồn tại
        if (user.getEmail() == null || user.getEmail().trim().isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Email là bắt buộc!");
            return "redirect:/auth/register";
        }
        
        if (userDao.findByEmail(user.getEmail()).isPresent()) {
            redirectAttributes.addFlashAttribute("error", "Email đã được đăng ký!");
            return "redirect:/auth/register";
        }

        // Nếu có SĐT thì check trùng (không bắt buộc)
        if (user.getPhoneNumber() != null && !user.getPhoneNumber().trim().isEmpty()) {
            if (userDao.findByPhoneNumber(user.getPhoneNumber()).isPresent()) {
                redirectAttributes.addFlashAttribute("error", "Số điện thoại đã được đăng ký!");
                return "redirect:/auth/register";
            }
        }

        // Thiết lập giá trị mặc định
        user.setRole(Users.Role.USER);
        user.setProvider("local");
        user.setCreatedAt(LocalDateTime.now());

        // Gán provider_id duy nhất cho local user (dùng email làm provider_id)
        if (user.getProvider().equals("local")) {
            user.setProviderId(user.getEmail());
        }

        // Mã hóa mật khẩu
        user.setPassword(passwordEncoder.encode(user.getPassword()));

        try {
            // Lưu user vào database
            Users savedUser = userDao.save(user);
            
            // Tạo Customer record
            customerService.getOrCreateFor(savedUser);
            
            // Gửi email cảm ơn đến khách hàng
            try {
                String customerName = savedUser.getFullName();
                String customerEmail = savedUser.getEmail();
                System.out.println("Đang gửi email cảm ơn đến khách hàng: " + customerEmail);
                emailService.sendThankYouEmail(customerEmail, customerName);
                System.out.println("Email cảm ơn đã được gửi thành công đến: " + customerEmail);
            } catch (Exception emailException) {
                System.err.println("Lỗi khi gửi email cảm ơn: " + emailException.getMessage());
                emailException.printStackTrace();
            }
            
            // Gửi email thông báo đăng ký mới cho admin
            try {
                String adminEmail = "meta.shop.officia@gmail.com";
                String customerName = savedUser.getFullName();
                String customerEmail = savedUser.getEmail();
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.forLanguageTag("vi-VN"));
                String registerTime = savedUser.getCreatedAt().format(formatter);
                System.out.println("Đang gửi email thông báo đăng ký mới đến admin: " + adminEmail);
                System.out.println("Thông tin khách hàng: " + customerName + " - " + customerEmail + " - " + registerTime);
                emailService.sendNewRegistrationNotification(adminEmail, customerName, customerEmail, registerTime);
                System.out.println("Email thông báo đăng ký mới đã được gửi thành công đến: " + adminEmail);
            } catch (Exception emailException) {
                System.err.println("Lỗi khi gửi email thông báo đăng ký mới: " + emailException.getMessage());
                emailException.printStackTrace();
            }
            
            redirectAttributes.addFlashAttribute("success", "Đăng ký thành công! Vui lòng đăng nhập.");
            return "redirect:/auth/login";
        } catch (DataIntegrityViolationException e) {
            e.printStackTrace();
            redirectAttributes.addFlashAttribute("error", "Email hoặc số điện thoại đã được đăng ký!");
            return "redirect:/auth/register";
        } catch (Exception e) {
            e.printStackTrace();
            redirectAttributes.addFlashAttribute("error", "Lỗi khi đăng ký: " + e.getMessage());
            return "redirect:/auth/register";
        }
    }

    // Gửi lại OTP cho đăng ký
    @PostMapping("/resend-register-otp")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> resendRegisterOTP(@RequestParam String email) {
        try {
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Email không được để trống!"));
            }

            // Kiểm tra thông tin đăng ký tạm thời còn hiệu lực không
            RegisterTempService.RegisterTempData tempData = registerTempService.getTempRegister(email);
            if (tempData == null) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Thông tin đăng ký đã hết hạn. Vui lòng đăng ký lại!"));
            }

            // Tạo OTP mới
            String otp = otpService.generateOTP();
            
            // Lưu OTP mới
            otpService.saveOTP(email, otp);
            
            // Gửi email OTP
            emailService.sendOTPEmail(email, otp, "đăng ký tài khoản");
            
            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Mã OTP mới đã được gửi đến email của bạn."
            ));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    // Xác thực OTP và hoàn tất đăng ký
    @PostMapping("/verify-register-otp")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> verifyRegisterOTP(@RequestBody Map<String, String> request) {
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

            // Xác thực OTP
            if (!otpService.validateOTP(email, otp)) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Mã OTP không đúng!"));
            }

            // Lấy thông tin đăng ký tạm thời
            RegisterTempService.RegisterTempData tempData = registerTempService.getTempRegister(email);
            if (tempData == null) {
                return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Thông tin đăng ký đã hết hạn. Vui lòng đăng ký lại!"));
            }

            // Lưu user vào database
            Users user = tempData.getUser();
            try {
                Users savedUser = userDao.save(user);
                
                // Tạo Customer record
                customerService.getOrCreateFor(savedUser);
                
                // Gửi email thông báo đăng ký mới cho admin
                try {
                    String adminEmail = "meta.shop.officia@gmail.com"; // Email admin
                    String customerName = savedUser.getFullName();
                    String customerEmail = savedUser.getEmail();
                    
                    // Format thời gian đăng ký theo định dạng Việt Nam
                    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.forLanguageTag("vi-VN"));
                    String registerTime = savedUser.getCreatedAt().format(formatter);
                    
                    emailService.sendNewRegistrationNotification(adminEmail, customerName, customerEmail, registerTime);
                    System.out.println("Email thông báo đăng ký mới đã được gửi đến admin: " + adminEmail);
                } catch (Exception emailException) {
                    System.err.println("Lỗi khi gửi email thông báo đăng ký mới: " + emailException.getMessage());
                    // Không throw exception để không làm gián đoạn việc đăng ký
                    // Chỉ log lỗi và tiếp tục
                }
                
                // Xóa thông tin tạm thời
                registerTempService.removeTempRegister(email);
                
                return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Đăng ký thành công! Vui lòng đăng nhập."
                ));
            } catch (Exception e) {
                e.printStackTrace();
                return ResponseEntity.status(500)
                    .body(Map.of("success", false, "message", "Lỗi khi lưu thông tin: " + e.getMessage()));
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                .body(Map.of("success", false, "message", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    // Xử lý login
    @PostMapping("/login")
    public String login(@RequestParam("username") String username,
                        @RequestParam("password") String password,
                        RedirectAttributes redirectAttributes) {
        Optional<Users> userOpt;

        // Check login bằng email hoặc phone
        if (username.contains("@")) {
            userOpt = userDao.findByEmail(username);
        } else {
            userOpt = userDao.findByPhoneNumber(username);
        }

        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Tài khoản không tồn tại!");
            return "redirect:/auth/login";
        }

        Users user = userOpt.get();

        // So sánh mật khẩu (không mã hóa)
        if (!password.equals(user.getPassword())) {
            redirectAttributes.addFlashAttribute("error", "Sai mật khẩu!");
            return "redirect:/auth/login";
        }
        
        // Check if user is a customer (USER role) and verify status
        if (user.getRole() == Users.Role.USER) {
            var customerOpt = customerRepository.findByUser_UserId(user.getUserId());
            if (customerOpt.isPresent()) {
                Customers customer = customerOpt.get();
                if (customer.getStatus() == Customers.Status.inactive) {
                    redirectAttributes.addFlashAttribute("error", "Tài khoản của bạn đã bị vô hiệu hóa. Vui lòng liên hệ quản trị viên!");
                    return "redirect:/auth/login";
                }
            }
        }

        // Thành công
        redirectAttributes.addFlashAttribute("username", user.getFullName());
        // Điều hướng theo role
        if (user.getRole() == Users.Role.ADMIN) {
            return "redirect:/admin/dashboard";
        } else if (user.getRole() == Users.Role.STAFF) {
            return "redirect:/employee/point-of-sale";
        } else {
            return "redirect:/homePage";
        }
    }

    @GetMapping("/oauth2/success")
    public String oauth2success(Authentication authentication,
                                RedirectAttributes redirectAttributes) {

        OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();

        // Lấy thông tin cơ bản từ OAuth2 provider
        String email = oAuth2User.getAttribute("email");
        String name = oAuth2User.getAttribute("name");
        String providerId = oAuth2User.getAttribute("sub"); // Google dùng "sub"
        if (providerId == null) {
            providerId = oAuth2User.getAttribute("id"); // Facebook dùng "id"
        }

        // Xác định provider (google / facebook)
        String provider = "google";
        if (oAuth2User.getAttribute("picture") == null && oAuth2User.getAttribute("id") != null) {
            provider = "facebook";
        }

        // Kiểm tra user trong DB
        Optional<Users> existingUser = userDao.findByEmail(email);

        Users user;
        if (existingUser.isPresent()) {
            // Nếu đã có user → update thông tin
            user = existingUser.get();
            
            // Check if user is a customer (USER role) and verify status
            if (user.getRole() == Users.Role.USER) {
                var customerOpt = customerRepository.findByUser_UserId(user.getUserId());
                if (customerOpt.isPresent()) {
                    Customers customer = customerOpt.get();
                    if (customer.getStatus() == Customers.Status.inactive) {
                        redirectAttributes.addFlashAttribute("error", "Tài khoản của bạn đã bị vô hiệu hóa. Vui lòng liên hệ quản trị viên!");
                        return "redirect:/auth/login";
                    }
                }
            }
            
            user.setFullName(name != null ? name : user.getFullName());
            user.setProvider(provider);
            user.setProviderId(providerId);
        } else {
            // Nếu chưa có → tạo mới
            user = new Users();
            user.setFullName(name != null ? name : "No Name");
            user.setEmail(email);
            user.setPassword("oauth2"); // dummy password
            user.setProvider(provider);
            user.setProviderId(providerId);
            user.setRole(Users.Role.USER);
            user.setCreatedAt(LocalDateTime.now());
        }

        // Save hoặc update user
        userDao.save(user);

        // Gửi username ra flash attribute
        redirectAttributes.addFlashAttribute("username", user.getFullName());
        return "redirect:/homePage"; // homeePage
    }
}
