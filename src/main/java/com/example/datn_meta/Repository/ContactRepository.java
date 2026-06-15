package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Contact;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ContactRepository extends JpaRepository<Contact, Long> {
    @Query("""
SELECT c FROM Contact c
LEFT JOIN c.customer cust
WHERE (:q IS NULL OR :q = '' OR
       c.subject LIKE CONCAT('%', :q, '%') OR 
       c.message LIKE CONCAT('%', :q, '%') OR
       (cust IS NOT NULL AND (cust.name LIKE CONCAT('%', :q, '%') OR cust.email LIKE CONCAT('%', :q, '%'))))
AND   (:status IS NULL OR c.status = :status)
ORDER BY 
    CASE WHEN c.updatedAt IS NOT NULL THEN c.updatedAt ELSE c.createdAt END DESC,
    CASE WHEN c.status = 'pending' THEN 0 ELSE 1 END
""")
    Page<Contact> search(@Param("q") String q, @Param("status") Contact.ContactStatus status, Pageable pageable);

    // Tìm tất cả liên hệ của một customer, sắp xếp: updated_at mới nhất trước, trong cùng updated_at thì pending trước
    @Query("""
SELECT c FROM Contact c
WHERE c.customer.id = :customerId
ORDER BY 
    CASE WHEN c.updatedAt IS NOT NULL THEN c.updatedAt ELSE c.createdAt END DESC,
    CASE WHEN c.status = 'pending' THEN 0 ELSE 1 END
""")
    List<Contact> findByCustomer_IdOrderByStatusAndUpdatedAt(@Param("customerId") Long customerId);

}

