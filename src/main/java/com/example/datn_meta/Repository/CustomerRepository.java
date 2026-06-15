package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customers,Long> {
    Optional<Customers> findByUser_UserId(Long userId);
    Optional<Customers> findByUser(Users user);
}
