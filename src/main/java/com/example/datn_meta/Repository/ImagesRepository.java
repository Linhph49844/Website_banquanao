package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Images;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ImagesRepository extends JpaRepository<Images, Long> {
    Optional<Images> findByUrl(String url);
}


