package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Cart;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.CartDetailsRepository;
import com.example.datn_meta.Repository.CartRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
@RequiredArgsConstructor
public class GlobalControllerAdvice {
    @Autowired
    private UserDao userDao;
    
    private final CartRepository cartRepo;
    private final CartDetailsRepository cartDetailsRepo;
    private final CustomerService customerService;

    @ModelAttribute ("currentUser")
    public void addUserInfo(Model model, Authentication authentication) {
        if (authentication == null) return;

        Object principal = authentication.getPrincipal();
        String email = null;

        if (principal instanceof Users user) {
            email = user.getEmail();
        } else if (principal instanceof OAuth2User oAuth2User) {
            email = oAuth2User.getAttribute("email");

        } else if (principal instanceof org.springframework.security.core.userdetails.UserDetails userDetails) {
        // Trường hợp login bằng tài khoản/mật khẩu
        email = userDetails.getUsername(); // thường là email hoặc username
        }

        if (email != null) {
            userDao.findByEmail(email).ifPresent(u -> model.addAttribute("fullName", u.getFullName()));

        }
    }
    
    @ModelAttribute("cartItemCount")
    public void addCartItemCount(Model model, Authentication authentication) {
        if (authentication == null) {
            model.addAttribute("cartItemCount", 0);
            return;
        }
        
        try {
            Object principal = authentication.getPrincipal();
            Users user = null;
            
            if (principal instanceof Users) {
                user = (Users) principal;
            } else if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
                String loginId = ud.getUsername();
                user = userDao.findByEmailOrPhone(loginId).orElse(null);
            } else if (principal instanceof OAuth2User oau) {
                String email = oau.getAttribute("email");
                if (email != null) {
                    user = userDao.findByEmail(email).orElse(null);
                }
            }
            
            if (user == null) {
                model.addAttribute("cartItemCount", 0);
                return;
            }
            
            var customer = customerService.getOrCreateFor(user);
            var cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(
                    customer, Cart.Status.active).orElse(null);
            
            if (cart == null) {
                model.addAttribute("cartItemCount", 0);
                return;
            }
            
            // Đếm số lượng sản phẩm khác nhau (distinct products), không phải tổng số lượng items
            var items = cartDetailsRepo.findAllByCartFetch(cart);
            int productCount = items.size();
            model.addAttribute("cartItemCount", productCount);
        } catch (Exception e) {
            model.addAttribute("cartItemCount", 0);
        }
    }
}

