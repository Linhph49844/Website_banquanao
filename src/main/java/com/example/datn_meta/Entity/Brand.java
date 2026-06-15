package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "Brand")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Brand {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_brand")
    private Long id;

    @Column(name = "brand_name", nullable = false, length = 255)
    private String name;
}


