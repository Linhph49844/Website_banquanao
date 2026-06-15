package com.example.datn_meta.Entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@Entity
@Table(name="Invoice",
        indexes = @Index(name="idx_invoice_code", columnList = "invoice_code", unique = true))
public class Invoice {

    public enum OrderType { online, offline }

    public enum InvoiceStatus {
        pending("Đang chờ", "bg-warning text-dark"),
        user_confirm("Xác nhận bởi người dùng", "bg-info text-white"),
        confirmed("Đã xác nhận", "bg-info text-dark"),
        shipping("Đang vận chuyển", "bg-primary text-white"),
        delivered("Đã xong", "bg-success text-white"),
        returned("Thất bại", "bg-danger text-white"),
        cancelled("Đã hủy", "bg-secondary text-white"),
        delivery_failed("Giao hàng thất bại", "bg-danger text-dark");

        private final String vi;
        private final String css;

        InvoiceStatus(String vi, String css) {
            this.vi = vi;
            this.css = css;
        }

        public String getVi() { return vi; }
        public String getCss() { return css; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_invoice")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customers customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "voucher_id")
    private Vouchers voucher;

    @Column(name = "invoice_code", nullable = false, unique = true, length = 100)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 20)
    @Builder.Default
    private OrderType orderType = OrderType.online;

    @Column(name = "total_amount", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "shipping_fee", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "recipient_name", nullable = false)
    private String recipientName;

    @Column(name = "number_phone", nullable = false)
    private String phone;

    @Column(name = "email")
    private String email;

    @Column(name = "address", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String address;

    @Column(name = "delivery_date")
    private LocalDate deliveryDate;

    @Column(name = "note", columnDefinition = "NVARCHAR(MAX)")
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InvoiceStatus status;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<InvoiceDetail> details = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    @OrderBy("createdAt DESC")
    private List<Payments> payments = new ArrayList<>();

    @Transient
    public Payments.PaymentStatus getPaymentStatus() {
        if (payments == null || payments.isEmpty()) return Payments.PaymentStatus.pending;
        return payments.get(0).getStatus();
    }

    @Transient
    public boolean isPaid() {
        return getPaymentStatus() == Payments.PaymentStatus.completed;
    }

    @Transient
    public String getPaymentVi() {
        return getPaymentStatus().getVi();
    }

    @Transient
    public String getPaymentCss() {
        return getPaymentStatus().getCss();
    }

    @Transient
    public java.time.LocalDateTime getTransactionDate() {
        if (payments == null || payments.isEmpty()) return null;
        return payments.get(0).getCreatedAt();
    }

    /**
     * Lấy trạng thái hiển thị cho hóa đơn
     * - Đơn offline + đã thanh toán → tự động hiển thị "Đã xong"
     * - Các trường hợp khác → hiển thị status thực tế từ database
     */
    @Transient
    public InvoiceStatus getDisplayStatus() {
        // Nếu là đơn offline và đã thanh toán xong → hiển thị "Đã xong"
        if (orderType == OrderType.offline && isPaid()) {
            return InvoiceStatus.delivered;
        }
        // Các trường hợp khác → trả về status thực tế
        return status;
    }

    // Helper methods for InvoiceStatus
    public static String css(InvoiceStatus s) {
        if (s == null) return "bg-secondary text-white";
        return s.getCss();
    }

    public static String vi(InvoiceStatus s) {
        if (s == null) return "Không xác định";
        return s.getVi();
    }
}
