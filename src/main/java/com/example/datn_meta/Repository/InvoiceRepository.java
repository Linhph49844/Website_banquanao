package com.example.datn_meta.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.example.datn_meta.Entity.Invoice;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {
    Optional<Invoice> findByCode(String code);
    Page<Invoice> findAllByCustomer_Id(Long customerId, Pageable pageable);
    
    // Query với JOIN FETCH để load Customer cùng lúc (tránh LazyInitializationException)
    @Query("SELECT i FROM Invoice i LEFT JOIN FETCH i.customer WHERE i.id = :id")
    Optional<Invoice> findByIdWithCustomer(@Param("id") Long id);
    @Query("""
        SELECT i
        FROM Invoice i
        WHERE i.orderType = com.example.datn_meta.Entity.Invoice.OrderType.online
          AND (:status IS NULL OR i.status = :status)
          AND (
                :q IS NULL OR :q = '' OR
                LOWER(i.code) LIKE LOWER(CONCAT('%', :q, '%')) OR
                LOWER(i.recipientName) LIKE LOWER(CONCAT('%', :q, '%'))
              )
          AND (:fromDate IS NULL OR i.deliveryDate >= :fromDate)
          AND (:toDate   IS NULL OR i.deliveryDate <  :toDate)
        """)
    Page<Invoice> searchOnline(
            @Param("q") String q,
            @Param("status") Invoice.InvoiceStatus status,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable
    );
    
    // Kiểm tra user đã sử dụng voucher này chưa
    @Query("""
        SELECT COUNT(i) > 0
        FROM Invoice i
        WHERE i.user.userId = :userId
          AND i.voucher.id = :voucherId
          AND i.status != 'cancelled'
        """)
    boolean existsByUserAndVoucher(@Param("userId") Long userId, @Param("voucherId") Long voucherId);
    
    // ✅ Doanh thu theo ngày
    @Query(value = """
    SELECT SUM(total_amount)
    FROM Invoice
    WHERE CAST(delivery_date AS date) = CAST(:date AS date)
      AND status = 'delivered'
""", nativeQuery = true)
    Optional<BigDecimal> sumRevenueByDate(@Param("date") LocalDate date);

    // ✅ Doanh thu theo tháng
    @Query(value = """
    SELECT SUM(total_amount)
    FROM Invoice
    WHERE YEAR(delivery_date) = :year
      AND MONTH(delivery_date) = :month
      AND status = 'delivered'
""", nativeQuery = true)
    Optional<BigDecimal> sumRevenueByMonth(@Param("year") int year, @Param("month") int month);

    // ✅ Tổng doanh thu
    @Query(value = """
    SELECT SUM(total_amount)
    FROM Invoice
    WHERE status = 'delivered'
""", nativeQuery = true)
    Optional<BigDecimal> sumTotalRevenue();
}

