package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ContactMessage")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ContactMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_message")
    private Long id;

    // Liên kết đến Contact
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contact_id", nullable = false)
    private Contact contact;

    // Loại tin nhắn: customer (từ khách hàng) hoặc admin (từ admin)
    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private MessageType type;

    // Nội dung tin nhắn
    @Column(nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String content;

    // Thời gian gửi
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // Enum loại tin nhắn
    public enum MessageType {
        customer,  // Tin nhắn từ khách hàng
        admin      // Tin nhắn từ admin
    }
}




