package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Addresses;
import com.example.datn_meta.Entity.Customers;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface AddressRepository extends JpaRepository<Addresses, Long> {
    // (cũ của bạn vẫn dùng được, để lại nếu đang dùng)
    List<Addresses> findByCustomer(Customers customer);

    Optional<Addresses> findFirstByCustomerAndIsDefaultTrueOrderByIdDesc(Customers customer);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional // FIX: thêm để tránh lỗi runtime khi update
    @Query("""
           update Addresses a
              set a.isDefault = false
            where a.customer = :customer and a.isDefault = true
           """)
    int clearDefaultFor(@Param("customer") Customers customer);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
           update Addresses a
              set a.isDefault = false
            where a.customer.id = :customerId
              and a.id <> :keepId
              and a.isDefault = true
           """)
    int unsetDefaultForOthers(@Param("customerId") Long customerId,
                              @Param("keepId") Long keepId);
    long countByCustomer_Id(Long customerId); // FIX: dùng ở AddressService
    // List địa chỉ của 1 customer (ưu tiên mặc định trước)
    List<Addresses> findByCustomer_IdOrderByIsDefaultDescIdDesc(Long customerId);

    // Địa chỉ mặc định (nếu có)
    Optional<Addresses> findFirstByCustomer_IdAndIsDefaultTrue(Long customerId);

    // Đảm bảo address thuộc về customer
    Optional<Addresses> findByIdAndCustomer_Id(Long id, Long customerId);
}

