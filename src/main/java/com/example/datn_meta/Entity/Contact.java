package com.example.datn_meta.Entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "Contact")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Contact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_contact")
    private Long id;

    // ✅ Liên kết đến Customers (nếu có)
    @ManyToOne
    @JoinColumn(name = "customer_id")
    private Customers customer;

    @Column(nullable = false)
    private String subject; // Chủ đề

    @Column(nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String message; // Nội dung liên hệ

    @Enumerated(EnumType.STRING)
    @Column(length = 30, nullable = false)
    @Builder.Default
    private ContactStatus status = ContactStatus.pending; // Trạng thái

    @Column(columnDefinition = "nvarchar(500)")
    private String response; // Phản hồi từ nhân viên

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // ✅ Enum trạng thái
    public enum ContactStatus {
        pending("Đang chờ phản hồi", "bg-warning text-dark"),
        replied("Đã phản hồi", "bg-success text-white"),
        ignored("Bỏ qua", "bg-secondary text-white");

        private final String vi;
        private final String css;

        ContactStatus(String vi, String css) {
            this.vi = vi;
            this.css = css;
        }

        public String getVi() { return vi; }
        public String getCss() { return css; }
    }
}

