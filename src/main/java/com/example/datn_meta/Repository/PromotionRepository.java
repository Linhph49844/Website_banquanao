package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, Long> {
    
    // Tìm khuyến mãi đang hoạt động
    @Query("SELECT p FROM Promotion p WHERE p.status = 'active' AND p.startDate <= :currentDate AND p.endDate >= :currentDate")
    List<Promotion> findActivePromotions(@Param("currentDate") LocalDateTime currentDate);
    
    // Tìm khuyến mãi theo trạng thái
    List<Promotion> findByStatus(Promotion.Status status);
    
    // Tìm khuyến mãi theo tên
    List<Promotion> findByNameContainingIgnoreCase(String name);

    @Query("UPDATE Promotion p SET p.status = 'expired' WHERE p.endDate < :today AND p.status <> 'expired'")
    @org.springframework.data.jpa.repository.Modifying
    int markExpired(@Param("today") LocalDateTime today);
}
