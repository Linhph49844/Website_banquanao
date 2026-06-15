package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.InvoiceDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InvoiceDetailRepository extends JpaRepository<InvoiceDetail, Long> {
    @Query("""
  select d from InvoiceDetail d
  join fetch d.productDetail pd
  left join fetch pd.product
  left join fetch pd.color
  left join fetch pd.size
  where d.invoice.id = :invoiceId
""")
    List<InvoiceDetail> findByInvoice_Id(Long invoiceId);
    
    @Query("""
        SELECT d FROM InvoiceDetail d
        JOIN FETCH d.invoice i
        JOIN FETCH d.productDetail pd
        JOIN FETCH pd.product
        LEFT JOIN FETCH pd.color
        LEFT JOIN FETCH pd.size
        WHERE i.status IN (
            com.example.datn_meta.Entity.Invoice.InvoiceStatus.confirmed,
            com.example.datn_meta.Entity.Invoice.InvoiceStatus.shipping,
            com.example.datn_meta.Entity.Invoice.InvoiceStatus.delivered
        )
    """)
    List<InvoiceDetail> findAllDeliveredWithInvoiceAndProduct();
}

