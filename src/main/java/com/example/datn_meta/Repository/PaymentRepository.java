package com.example.datn_meta.Repository;
import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Payments;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payments,Long> {
    Optional<Payments> findTopByInvoiceOrderByIdDesc(Invoice invoice);
    Optional<Payments> findByInvoice_Id(Long invoiceId);
    Optional<Payments> findFirstByNoteContaining(String token);
}
