package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.PromotionDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PromotionDetailRepository extends JpaRepository<PromotionDetail, Long> {
    
    // Tìm chi tiết khuyến mãi theo promotion ID
    List<PromotionDetail> findByPromotionId(Long promotionId);
    
    // Xóa chi tiết khuyến mãi theo promotion ID
    void deleteByPromotionId(Long promotionId);
    
    // Tìm chi tiết khuyến mãi theo product detail ID
    @Query("SELECT pd FROM PromotionDetail pd WHERE pd.productDetail.id = :productDetailId")
    List<PromotionDetail> findByProductDetailId(@Param("productDetailId") Long productDetailId);

    long countByPromotionId(Long promotionId);
}
