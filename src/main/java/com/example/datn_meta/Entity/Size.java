package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "Size")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Size {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_size")
    private Long id;

    @Column(name = "size_name", nullable = false, length = 50)
    private String name;
}


