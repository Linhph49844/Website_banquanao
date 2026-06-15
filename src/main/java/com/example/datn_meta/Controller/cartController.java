package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Cart;
import com.example.datn_meta.Entity.CartDetail;
import com.example.datn_meta.Repository.CartDetailsRepository;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.CartRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.CartService;
import com.example.datn_meta.Service.CustomerService;
import com.example.datn_meta.session.CheckoutSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Controller
@RequiredArgsConstructor
@SessionAttributes("checkout")
public class cartController {
    private final CartService cartService;
    private final UserDao userDao;              // lấy Users từ email/username
    private final CartRepository cartRepo;
    private final CustomerService customerService;
    private final CartDetailsRepository cartDetailsRepo;
    
    @PersistenceContext
    private EntityManager entityManager;
    
    @ModelAttribute("checkout")
    public CheckoutSession checkoutSession() {
        return new CheckoutSession();
    }

@PostMapping("/cart/add")
public String addToCart(@AuthenticationPrincipal Object principal,  // 👈 đổi sang Object
                        @RequestParam("pd") Long productDetailId,
                        @RequestParam(value="qty", defaultValue="1") int qty,
                        @RequestParam(required = false, defaultValue = "false") boolean buyNow,
                        @ModelAttribute("checkout") CheckoutSession cs,
                        RedirectAttributes ra) {
    if (principal == null) return "redirect:/auth/login";
    Users user = resolveUser(principal);
    if (user == null) return "redirect:/auth/login?error=user";

    // Nếu là buyNow, thêm vào giỏ trước, sau đó redirect đến trang thanh toán với selectedIds
    if (buyNow) {
        Cart cart = cartService.addToCart(user, productDetailId, qty);
        CartDetail cartDetail = cartDetailsRepo.findByCart_IdAndProductDetail_Id(cart.getId(), productDetailId)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy sản phẩm trong giỏ hàng"));
        
        // Lưu selectedIds vào session để dùng cho trang thanh toán
        cs.setSelectedCartDetailIds(List.of(cartDetail.getId())); // Chỉ chọn item vừa thêm
        // Reset isBuyNow flag để dùng flow giỏ hàng bình thường
        cs.setIsBuyNow(false);
        cs.setBuyNowProductDetailId(null);
        cs.setBuyNowQuantity(null);
        System.out.println("[CART ADD BUYNOW] Set selectedCartDetailIds=" + cs.getSelectedCartDetailIds() + ", cartDetailId=" + cartDetail.getId());
        return "redirect:/payment?selectedIds=" + cartDetail.getId();
    }
    
    // Nếu không phải buyNow, thêm vào giỏ hàng như bình thường
    cartService.addToCart(user, productDetailId, qty);
    ra.addFlashAttribute("msg", "Đã thêm vào giỏ hàng");
    return "redirect:/cart";
}

@PostMapping("/cart/add-ajax")
@ResponseBody
public ResponseEntity<Map<String, Object>> addToCartAjax(@AuthenticationPrincipal Object principal,
                                                          @RequestParam("pd") Long productDetailId,
                                                          @RequestParam(value="qty", defaultValue="1") int qty) {
    Map<String, Object> response = new HashMap<>();
    
    if (principal == null) {
        response.put("success", false);
        response.put("message", "Vui lòng đăng nhập");
        response.put("redirect", "/auth/login");
        return ResponseEntity.ok(response);
    }
    
    Users user = resolveUser(principal);
    if (user == null) {
        response.put("success", false);
        response.put("message", "Không tìm thấy người dùng");
        response.put("redirect", "/auth/login");
        return ResponseEntity.ok(response);
    }
    
    try {
        cartService.addToCart(user, productDetailId, qty);
        
        // Đếm số lượng sản phẩm trong giỏ hàng
        var customer = customerService.getOrCreateFor(user);
        var activeCart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active).orElse(null);
        int cartItemCount = 0;
        if (activeCart != null) {
            cartItemCount = cartDetailsRepo.findAllByCartFetch(activeCart).size();
        }
        
        response.put("success", true);
        response.put("message", "Đã thêm vào giỏ hàng");
        response.put("cartItemCount", cartItemCount);
        return ResponseEntity.ok(response);
    } catch (Exception e) {
        response.put("success", false);
        response.put("message", e.getMessage() != null ? e.getMessage() : "Có lỗi xảy ra khi thêm vào giỏ hàng");
        return ResponseEntity.ok(response);
    }
}
    @PostMapping("/cart/updateQty")
    public String updateQty(@RequestParam Long cartDetailId,
                            @RequestParam int qty) {
        cartService.updateQuantity(cartDetailId, qty);
        return "redirect:/cart";
    }

    @PostMapping("/cart/remove")
    public String remove(@RequestParam Long cartDetailId) {
        cartService.removeItem(cartDetailId);
        return "redirect:/cart";
    }

    @GetMapping("/cart")
    public String viewCart(@AuthenticationPrincipal Object principal,  // 👈 đổi sang Object
                           Model model) {
        if (principal == null) return "redirect:/auth/login";
        Users user = resolveUser(principal);
        if (user == null) return "redirect:/auth/login?error=user";

        var customer = customerService.getOrCreateFor(user);

        var cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(
                customer, Cart.Status.active).orElse(null);

        java.util.List<CartDetail> items = (cart == null)
                ? java.util.List.of()
                : cartDetailsRepo.findAllByCartFetch(cart);

        // Eager load mainImage và tính giá khuyến mãi
        for (CartDetail item : items) {
            if (item.getProductDetail() != null) {
                // Trigger lazy load cho tất cả associations
                var pd = item.getProductDetail();
                
                // Load mainImage và url
                if (pd.getMainImage() != null) {
                    String imageUrl = pd.getMainImage().getUrl();
                    System.out.println("Cart Item - ProductDetail ID: " + pd.getId() + 
                                     ", MainImage URL: " + imageUrl +
                                     ", Color: " + (pd.getColor() != null ? pd.getColor().getName() : "null") +
                                     ", Size: " + (pd.getSize() != null ? pd.getSize().getName() : "null"));
                } else {
                    System.out.println("Cart Item - ProductDetail ID: " + pd.getId() + " has NULL mainImage");
                }
                
                // Load product name
                if (pd.getProduct() != null) {
                    pd.getProduct().getName();
                }
                
                // Lấy thông tin promotion (bao gồm type và description)
                java.util.Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
                if (promotionInfo != null) {
                    pd.setPromotionType((String) promotionInfo.get("type"));
                    pd.setPromotionDescription((String) promotionInfo.get("description"));
                }
                
                // Tính giá khuyến mãi nếu có (chỉ cho percentage và fixed_amount)
                BigDecimal discountedPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
                if (discountedPrice != null) {
                    pd.setDiscountedPrice(discountedPrice);
                }
            }
        }

        var total = items.stream()
                .map(cd -> cd.getPrice().multiply(java.math.BigDecimal.valueOf(cd.getQuantity())))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

        model.addAttribute("cart", cart);
        model.addAttribute("items", items);
        model.addAttribute("total", total);
        return "App/cart";
    }


    // Helper method để lấy thông tin promotion (bao gồm type và description)
    private java.util.Map<String, Object> getPromotionInfo(Long productDetailId) {
        try {
            String promoQuery =
                "SELECT p.promotion_id, p.promotion_type, p.discount_value, p.description " +
                "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                "ORDER BY p.start_date DESC";
            
            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();
            
            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                java.util.Map<String, Object> promoInfo = new java.util.HashMap<>();
                promoInfo.put("id", prow[0]);
                promoInfo.put("type", prow[1]);
                promoInfo.put("value", prow[2]);
                promoInfo.put("description", prow[3]);
                return promoInfo;
            }
        } catch (Exception e) {
            System.err.println("Error getting promotion info: " + e.getMessage());
        }
        return null;
    }
    
    // Helper method để tính discounted price
    private BigDecimal getDiscountedPrice(Long productDetailId, BigDecimal basePrice) {
        try {
            String promoQuery =
                "SELECT p.promotion_type, p.discount_value " +
                "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                "ORDER BY p.start_date DESC";
            
            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();
            
            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                String type = (String) prow[0];
                BigDecimal value = (BigDecimal) prow[1];
                return computeDiscountedPrice(basePrice, type, value);
            }
        } catch (Exception e) {
            System.err.println("Error computing discounted price: " + e.getMessage());
        }
        return null;
    }
    
    // Helper to compute discounted price for percentage and fixed_amount
    private BigDecimal computeDiscountedPrice(BigDecimal basePrice, String type, BigDecimal value) {
        try {
            if (basePrice == null || type == null || value == null) return null;
            
            if ("percentage".equalsIgnoreCase(type)) {
                BigDecimal hundred = new BigDecimal("100");
                BigDecimal factor = hundred.subtract(value).max(BigDecimal.ZERO).divide(hundred, 2, RoundingMode.HALF_UP);
                return basePrice.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(type)) {
                return basePrice.subtract(value).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception e) {
            return null;
        }
    }
    
    private Users resolveUser(Object principal) {
        if (principal == null) return null;

        // Đăng nhập bằng username/password
        if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            // tuỳ dự án bạn -> có thể là email hoặc phone/username
            return userDao.findByEmail(ud.getUsername())
                    .orElseGet(() -> userDao.findByEmailOrPhone(ud.getUsername()).orElse(null));
        }

        // Đăng nhập bằng OAuth2 (Google, v.v.)
        if (principal instanceof org.springframework.security.oauth2.core.user.OAuth2User ou) {
            String email = ou.getAttribute("email");
            if (email != null) {
                return userDao.findByEmail(email).orElse(null);
            }
        }
        return null;
    }

}
