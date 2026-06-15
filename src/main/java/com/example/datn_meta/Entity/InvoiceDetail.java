package com.example.datn_meta.Entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "Invoice_Detail")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceDetail {

    public enum Status { pending, confirmed, shipped, delivered }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_invoice_detail")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_invoice", nullable = false)
    private Invoice invoice;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_product_detail", nullable = false)
    private ProductDetail productDetail;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "line_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal lineTotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.pending;

    @Column(name = "create_date", insertable = false, updatable = false)
    private LocalDateTime createDate;

    // ✅ Lưu thông tin khuyến mãi đã áp dụng (để giữ lịch sử)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promotion_id")
    private Promotion promotion;

    @Column(name = "promotion_type", length = 20)
    private String promotionType; // percentage, fixed_amount, buy_x_get_y

    @Column(name = "promotion_discount_value", precision = 10, scale = 2)
    private BigDecimal promotionDiscountValue;

    @Column(name = "promotion_description", length = 500)
    private String promotionDescription;

    @Column(name = "original_price", precision = 10, scale = 2)
    private BigDecimal originalPrice; // Giá gốc trước khi giảm

    @Column(name = "discounted_price", precision = 10, scale = 2)
    private BigDecimal discountedPrice; // Giá sau khi giảm (nếu có)
}


