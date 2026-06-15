package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.List;

@Entity
@Table(name = "Products_Detail")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductDetail {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_product_detail")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_product", nullable = false)
    private Products product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_color", nullable = false)
    private Color color;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_size", nullable = false)
    private Size size;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_images", nullable = false)
    private Images mainImage;

    @Column(name = "quantity", nullable = false)
    private Integer quantity = 0;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Transient
    private BigDecimal discountedPrice;

    @Transient
    private BigDecimal minPrice;

    @Transient
    private BigDecimal maxPrice;

    @Transient
    private String promotionType; // "percentage", "fixed_amount", "buy_x_get_y"

    @Transient
    private String promotionDescription; // Mô tả khuyến mãi cho buy_x_get_y

    public enum Status { active, inactive, out_of_stock }

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.active;

    @Column(name = "create_date", nullable = false)
    private java.time.LocalDateTime createDate = java.time.LocalDateTime.now();
    @OneToMany(mappedBy = "productDetail", cascade = CascadeType.ALL)
    private List<ImagesDetail> imagesDetails;

}
