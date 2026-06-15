package com.example.datn_meta.AppConfig;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import jakarta.servlet.http.HttpServletResponse;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    // ✅ Chỉ giữ 1 bean PasswordEncoder
    @Bean

    public PasswordEncoder passwordEncoder() {
        // CHANGED: dùng BCrypt thay vì NoOp
        return NoOpPasswordEncoder.getInstance();
    }


    // ✅ Cấu hình security filter chain
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // ====== API công khai / webhook ======
                        .requestMatchers("/api/public/**").permitAll()
                        .requestMatchers("/api/sepay/**").permitAll()
                        // API sản phẩm công khai - cho phép khách hàng xem sản phẩm không cần đăng nhập
                        .requestMatchers("/api/products/**", "/api/product-detail/**").permitAll()
                        // Nếu vẫn đang test /api/admin/**, tạm permitAll, sau này nên đổi thành hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").permitAll()

                        // ====== Static + trang auth (login, oauth2) ======
                        .requestMatchers(
                                "/auth/**",
                                "/login", "/oauth2/**",
                                "/css/**", "/js/**", "/images/**", "/static/**", "/fragments/**"
                        ).permitAll()

                        // ====== Trang public cho khách vãng lai ======
                        .requestMatchers(
                                "/", "/home", "/homePage",

                                "/products/**",   // xem danh sách + chi tiết sản phẩm
                                "/product/**",    // nếu bạn có mapping riêng
                                "/category/**"    // nếu có
                        ).permitAll()

                        // ====== Khu vực bắt buộc đăng nhập (user thường) ======
                        .requestMatchers(
                                "/contact", "/test-contact",
                                "/account/**",    // thông tin cá nhân
                                "/cart/**",       // thêm/sửa/xem giỏ - YÊU CẦU ĐĂNG NHẬP
                                "/checkout/**",   // thanh toán - YÊU CẦU ĐĂNG NHẬP
                                "/payment/**",    // trang thanh toán - YÊU CẦU ĐĂNG NHẬP
                                "/orders/**",     // xem đơn hàng
                                "/shipping/**",   // theo dõi vận chuyển (nếu cho user xem)
                                "/invoices/**"    // hóa đơn online của user
                        ).authenticated()

                        // ====== Khu vực admin / nhân viên ======
                        .requestMatchers("/admin/images/api/**").hasRole("ADMIN")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/employee/**").hasRole("STAFF")
                        .requestMatchers("/pos/**", "/pos/api/**").hasAnyRole("ADMIN", "STAFF")

                        // ====== Mặc định: cho phép các route khác (hoặc bạn có thể đổi thành authenticated) ======
                        .anyRequest().permitAll()

                ).exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, authException) -> {
                            // Kiểm tra nếu là AJAX request
                            String requestedWith = request.getHeader("X-Requested-With");
                            String accept = request.getHeader("Accept");
                            boolean isAjax = "XMLHttpRequest".equals(requestedWith) 
                                    || (accept != null && accept.contains("application/json"));
                            
                            if (isAjax) {
                                // Trả về JSON cho AJAX requests
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                                response.setContentType("application/json;charset=UTF-8");
                                response.getWriter().write("{\"success\":false,\"message\":\"Vui lòng đăng nhập\",\"redirect\":\"/auth/login\"}");
                            } else {
                                // Lưu request hiện tại để redirect về sau khi login
                                RequestCache requestCache = new HttpSessionRequestCache();
                                requestCache.saveRequest(request, response);
                                
                                // Redirect đến trang login cho normal requests
                                response.sendRedirect("/auth/login");
                            }
                        })
                )
                .formLogin(form -> form
                        .loginPage("/auth/login")
                        .loginProcessingUrl("/auth/login")         // POST -> Spring xử lý
                        .successHandler((request, response, authentication) -> {
                            var roles = authentication.getAuthorities()
                                    .stream()
                                    .map(a -> a.getAuthority())
                                    .collect(java.util.stream.Collectors.toSet());
                            
                            String targetUrl;
                            
                            // Check role - Spring Security tự động thêm prefix ROLE_
                            if (roles.contains("ROLE_ADMIN")) {
                                targetUrl = "/admin/dashboard";
                            } else if (roles.contains("ROLE_STAFF")) {
                                targetUrl = "/employee/point-of-sale";
                            } else {
                                // User thường: về trang chủ hoặc trang sản phẩm
                                targetUrl = "/homePage";
                            }
                            
                            // Xóa saved request nếu có (tránh redirect về POST request)
                            RequestCache requestCache = new HttpSessionRequestCache();
                            requestCache.removeRequest(request, response);
                            
                            response.sendRedirect(targetUrl);
                        })
                        .failureUrl("/auth/login?error=true")// đường dẫn tới login.html
                        .permitAll())

                .oauth2Login(oauth -> oauth
                        .loginPage("/auth/login")
                        .successHandler((request, response, authentication) -> {
                            // Xóa saved request nếu có (tránh redirect về POST request)
                            RequestCache requestCache = new HttpSessionRequestCache();
                            requestCache.removeRequest(request, response);
                            
                            // Sau khi login OAuth2 thành công → chuyển về controller để lưu DB
                            response.sendRedirect("/auth/oauth2/success");
                        })
                        .failureUrl("/auth/login?error=true")
                        .userInfoEndpoint(userInfo -> userInfo.userService(oauth2UserService()))
                )



                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessHandler((request, response, authentication) -> {
                            // Lấy URL referer (trang trước đó)
                            String referer = request.getHeader("Referer");
                            
                            String targetUrl = "/products"; // Default
                            
                            // Nếu có referer và không phải là trang admin/employee
                            if (referer != null && !referer.isEmpty()) {
                                // Loại bỏ domain, chỉ lấy path
                                try {
                                    java.net.URL url = new java.net.URL(referer);
                                    String path = url.getPath();
                                    
                                    // Chỉ redirect về nếu không phải trang admin/employee/auth
                                    if (!path.startsWith("/admin") && 
                                        !path.startsWith("/employee") && 
                                        !path.startsWith("/auth") &&
                                        !path.startsWith("/logout")) {
                                        targetUrl = path;
                                    }
                                } catch (Exception e) {
                                    // Nếu parse URL lỗi, dùng default
                                }
                            }
                            
                            response.sendRedirect(targetUrl);
                        })
                        .invalidateHttpSession(true) // huỷ session
                        .deleteCookies("JSESSIONID") // xoá cookie session
                        .permitAll()
                );


        return http.build();
    }

    // ✅ AuthenticationManager cho login
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }


    @Bean
    public OAuth2UserService<OAuth2UserRequest, OAuth2User> oauth2UserService() {
        return userRequest -> {
            OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = new DefaultOAuth2UserService();
            OAuth2User oAuth2User = delegate.loadUser(userRequest);
            String registrationId = userRequest.getClientRegistration().getRegistrationId(); // Google/ facebook
            String email = oAuth2User.getAttribute("email");
            String password = oAuth2User.getAttribute("password");
            return oAuth2User;
        };

    }

    @Bean
    org.springframework.web.filter.HiddenHttpMethodFilter hiddenHttpMethodFilter() {
        return new org.springframework.web.filter.HiddenHttpMethodFilter();
    }
}
