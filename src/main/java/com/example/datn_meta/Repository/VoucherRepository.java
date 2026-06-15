package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Vouchers;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface VoucherRepository extends JpaRepository<Vouchers, Long> {
    
    // Tìm voucher theo code
    Optional<Vouchers> findByCode(String code);
    
    // Tìm voucher đang hoạt động
    @Query("SELECT v FROM Vouchers v WHERE v.status = 'active' AND v.startDate <= :currentDate AND v.endDate >= :currentDate")
    List<Vouchers> findActiveVouchers(@Param("currentDate") LocalDate currentDate);
    
    // Tìm voucher theo trạng thái
    List<Vouchers> findByStatus(Vouchers.Status status);
    
    // Tìm voucher theo tên
    List<Vouchers> findByNameContainingIgnoreCase(String name);
    
    // Kiểm tra voucher code có tồn tại không
    boolean existsByCode(String code);
    
    // Tìm voucher theo loại
    List<Vouchers> findByType(Vouchers.VoucherType type);
    
    // Tìm voucher theo tên hoặc code
    @Query("SELECT v FROM Vouchers v WHERE v.name LIKE %:keyword% OR v.code LIKE %:keyword%")
    List<Vouchers> findByNameOrCodeContaining(@Param("keyword") String keyword);
}