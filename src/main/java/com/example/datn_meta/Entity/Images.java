package com.example.datn_meta.Entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "Images")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Images {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_images")
    private Long id;

    @Column(name = "images_name", nullable = false, length = 255)
    private String name;

    @Column(name = "url_name", nullable = false, length = 500)
    private String url;
}


