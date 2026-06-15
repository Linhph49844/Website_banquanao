package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.*;

@Entity
@Table(name = "Customers",
        uniqueConstraints = @UniqueConstraint(name = "UQ_customer_user", columnNames = "user_id")
)
@Getter
@Setter
@NoArgsConstructor
public class Customers {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "customer_id")
    private Long id;

    // 1-1 với Users
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Column(name = "customer_code", nullable = false, unique = true)
    private String code;

    @Column(name = "customer_name", nullable = false)
    private String name;

    @Column(name = "phone_number")
    private String phone;

    @Column(name = "email")
    private String email;

    @Temporal(TemporalType.DATE)
    @Column(name = "date_of_birth")
    private Date dateOfBirth;

    public enum Gender { male, female, other }

    @Enumerated(EnumType.STRING)
    @Column(name = "gender")
    private Gender gender;

    @Column(name = "note")
    private String note;

    public enum Status { active, inactive }

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.active;

    // 1 Customer – n Cart
    @OneToMany(mappedBy = "customer")
    private List<Cart> carts = new ArrayList<>();

    // 1 Customer – n Addresses
    @OneToMany(mappedBy = "customer", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Addresses> addresses = new ArrayList<>();
}
