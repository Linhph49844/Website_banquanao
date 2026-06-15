package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@Entity @Table(name="Payments")
public class Payments {

    public enum PaymentMethod { cash, credit_card, bank_transfer, e_wallet }
    public enum PaymentStatus {
        pending       ("Chờ xác nhận",        "bg-warning text-dark"),
        user_confirmed("Người dùng xác nhận", "bg-info text-dark"),
        completed     ("Đã thanh toán",       "bg-success text-white"),
        failed        ("Thất bại",            "bg-danger text-white"),
        refunded      ("Hoàn tiền",           "bg-secondary text-white");

        private final String vi;
        private final String css;
        PaymentStatus(String vi, String css){ this.vi = vi; this.css = css; }
        public String getVi(){ return vi; }
        public String getCss(){ return css; }
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name="payment_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="invoice_id", nullable=false)
    private Invoice invoice;

    @Column(name="amount", nullable=false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name="payment_method", nullable=false, length = 20)
    private PaymentMethod method;

    @Column(name="note", columnDefinition = "NVARCHAR(MAX)")
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name="status", nullable=false, length = 20)
    @Builder.Default
    private PaymentStatus status = PaymentStatus.pending;

    @Column(name="created_at", updatable = false, insertable = false)
    private LocalDateTime createdAt;
}
