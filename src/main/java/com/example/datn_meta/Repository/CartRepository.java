package com.example.datn_meta.Repository;
import com.example.datn_meta.Entity.Cart;
import org.springframework.data.jpa.repository.JpaRepository;
import com.example.datn_meta.Entity.Customers;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CartRepository extends JpaRepository<Cart, Long> {
    Optional<Cart> findFirstByCustomerAndStatusOrderByCreatedAtDesc(Customers customer, Cart.Status status);
    boolean existsByCustomerAndStatus(Customers customer, Cart.Status status);
}

