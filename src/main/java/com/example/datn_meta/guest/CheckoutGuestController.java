//package com.example.datn_meta.guest;
//
//import com.example.datn_meta.Entity.Invoice;
//import com.example.datn_meta.Entity.Users;
//import com.example.datn_meta.Repository.UserDao;
//import org.springframework.stereotype.Controller;
//import org.springframework.ui.Model;
//import org.springframework.web.bind.annotation.GetMapping;
//import org.springframework.web.bind.annotation.ModelAttribute;
//import org.springframework.web.bind.annotation.PostMapping;
//import org.springframework.web.bind.annotation.RequestMapping;
//import org.springframework.web.servlet.mvc.support.RedirectAttributes;
//
//import java.security.Principal;
//
//@Controller
//@RequestMapping("/checkout")
//public class CheckoutGuestController {
//
//    private final CheckoutGuestService checkoutService;
//    private final UserDao userDao;
//
//    public CheckoutController(CheckoutGuestService checkoutService, UserDao userDao) {
//        this.checkoutService = checkoutService;
//        this.userDao = userDao;
//    }
//
//    @GetMapping
//    public String viewCheckout(Model model, Principal principal) {
//        CheckoutGuestForm form = new CheckoutForm();
//
//        if (principal != null) {
//            String loginId = principal.getName();
//            Users u = userDao.findByEmailOrPhone(loginId).orElse(null);
//            if (u != null) {
//                form.setFullName(u.getFullName());
//                form.setEmail(u.getEmail());
//                form.setPhone(u.getPhone());
//                form.setAddress(u.getAddress());
//            }
//        }
//
//        model.addAttribute("checkoutForm", form);
//        return "shop/checkout";
//    }
//
//    @PostMapping
//    public String placeOrder(@ModelAttribute("checkoutForm") CheckoutGuestForm form,
//                             Principal principal,
//                             RedirectAttributes ra) {
//
//        Invoice invoice;
//
//        if (principal != null) {
//            String loginId = principal.getName();
//            Users u = userDao.findByEmailOrPhone(loginId).orElse(null);
//            invoice = checkoutService.placeOrderForUser(form, u);
//        } else {
//            invoice = checkoutService.placeOrderForGuest(form);
//        }
//
//        ra.addFlashAttribute("success", "Đặt hàng thành công! Mã đơn: " + invoice.getCode());
//        return "redirect:/checkout/success";
//    }
//}
