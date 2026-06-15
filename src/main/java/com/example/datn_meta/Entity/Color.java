package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "Color")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Color {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_color")
    private Long id;

    @Column(name = "color_name", nullable = false, length = 100)
    private String name;

    @Column(name = "color_code", length = 7)
    private String colorCode;
}


