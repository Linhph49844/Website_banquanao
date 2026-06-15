package com.example.datn_meta.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.datn_meta.Entity.Order;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByOrderId(Long orderId);

    Optional<Order> findByCode(String code);

    List<Order> findTop5ByPhoneOrderByCreatedAtDesc(String phone);
    
    // Tìm đơn hàng trong khoảng thời gian
    List<Order> findByCreatedAtBetween(LocalDateTime start, LocalDateTime end);
    
    // Tìm đơn hàng theo user_id trong khoảng thời gian
    List<Order> findByUserIdAndCreatedAtBetween(Long userId, LocalDateTime start, LocalDateTime end);
}

