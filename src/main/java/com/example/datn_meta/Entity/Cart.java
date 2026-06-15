package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "Cart")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Cart {

    // 👇 Enum đặt bên trong entity
    public enum Status { active, completed, abandoned }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "cart_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customers customer;

    @Column(name = "employee_name")
    private String employeeName;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)                                 // lưu đúng chuỗi trong enum
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.active;                       // đồng bộ default với DB

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<CartDetail> details = new ArrayList<>();

    public void addDetail(CartDetail d){ d.setCart(this); details.add(d); }
    public void removeDetail(CartDetail d){ d.setCart(null); details.remove(d); }


}
