package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.ImagesDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ImagesDetailRepository extends JpaRepository<ImagesDetail, Long> {
    List<ImagesDetail> findByProductDetail_Id(Long productDetailId);
}

