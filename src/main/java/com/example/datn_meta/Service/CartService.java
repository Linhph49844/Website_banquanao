package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.CartDetailsRepository;
import com.example.datn_meta.Repository.CartRepository;
import com.example.datn_meta.Repository.CustomerRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CartService {
    private final CartRepository cartRepo;
    private final CustomerService customerService; // Service
    private final CartDetailsRepository cartDetailsRepo;
    private final ProductDetailRepository productDetailRepo;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public Cart addToCart (Users user,Long productDetailId, int qty) {
        if (qty <= 0) qty = 1;
        // 1) Lấy/khởi tạo Customer từ Users
        Customers customer = customerService.getOrCreateFor(user);
        // 2) Lấy giỏ 'active' hiện tại hoặc tạo mới
        Cart cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                .orElseGet(() -> cartRepo.save(
                        Cart.builder().customer(customer).status(Cart.Status.active).build()
                ));
        // 3) Lấy ProductDetail & kiểm tra tồn kho
        ProductDetail pd = productDetailRepo.findById(productDetailId)
                .orElseThrow(() -> new EntityNotFoundException("Không tìm thấy phiên bản sản phẩm"));
        if (pd.getQuantity() != null && pd.getQuantity() < qty) {
            throw new IllegalStateException("Số lượng vượt quá tồn kho");
        }

        // Tính giá khuyến mãi nếu có
        BigDecimal finalPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
        if (finalPrice == null) {
            finalPrice = pd.getPrice(); // Dùng giá gốc nếu không có khuyến mãi
        }

        // 4) Tìm dòng cart đã có; nếu có thì +qty, nếu chưa thì tạo mới
        CartDetail line = cartDetailsRepo.findByCart_IdAndProductDetail_Id(cart.getId(), pd.getId()).orElse(null);
        if (line == null) {
            line = new CartDetail();
            line.setCart(cart);
            line.setProductDetail(pd);
            line.setQuantity(qty);
            line.setPrice(finalPrice);
        } else {
            line.setQuantity(line.getQuantity() + qty);
            // Không đổi price snapshot để giữ lịch sử giỏ
        }
        cartDetailsRepo.save(line);

        return cart;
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
                // Với fixed_amount: phải đảm bảo giá sau giảm >= 100k
                BigDecimal minimumPrice = new BigDecimal("100000"); // 100k
                BigDecimal discountedPrice = basePrice.subtract(value);

                // Nếu giá sau giảm < 100k, không áp dụng khuyến mãi (return null)
                if (discountedPrice.compareTo(minimumPrice) < 0) {
                    System.out.println("⚠️ Không áp dụng khuyến mãi fixed_amount: Giá sản phẩm (" + basePrice +
                            ") - Giảm (" + value + ") = " + discountedPrice + " < " + minimumPrice);
                    return null; // Không áp dụng khuyến mãi
                }

                return discountedPrice.setScale(2, RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception e) {
            return null;
        }
    }
    @Transactional
    public void updateQuantity(Long cartDetailId, int qty) {
        CartDetail line = cartDetailsRepo.findById(cartDetailId)
                .orElseThrow(() -> new EntityNotFoundException("Dòng giỏ không tồn tại"));
        if (qty <= 0) { cartDetailsRepo.delete(line); return; }
        // kiểm tra tồn kho
        ProductDetail pd = line.getProductDetail();
        if (pd.getQuantity() != null && pd.getQuantity() < qty) {
            throw new IllegalStateException("Số lượng vượt quá tồn kho");
        }
        line.setQuantity(qty);
    }
    @Transactional
    public void removeItem(Long cartDetailId) {
        cartDetailsRepo.deleteById(cartDetailId);
    }

}

