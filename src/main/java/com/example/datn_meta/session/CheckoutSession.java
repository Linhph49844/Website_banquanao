package com.example.datn_meta.session;

import lombok.Data;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

@Data
public class CheckoutSession implements Serializable {
    private static final long serialVersionUID = 1L;
    private Long voucherId; // Legacy support
    
    // Hỗ trợ 2 loại voucher: free ship và discount
    private Long freeShipVoucherId;
    private Long discountVoucherId;
    
    private BigDecimal subtotal = BigDecimal.ZERO;
    private BigDecimal discount = BigDecimal.ZERO;
    private BigDecimal shipping = BigDecimal.ZERO;
    private BigDecimal grandTotal = BigDecimal.ZERO;

    private Long addressId;
    private String addressText;
    private String recipientName;
    private String recipientPhone;
    
    // Danh sách cart detail IDs đã chọn để thanh toán
    private List<Long> selectedCartDetailIds;
    
    // Mua ngay: lưu thông tin sản phẩm trực tiếp không qua giỏ hàng
    private Long buyNowProductDetailId;
    private Integer buyNowQuantity;
    private Boolean isBuyNow = false;
}

