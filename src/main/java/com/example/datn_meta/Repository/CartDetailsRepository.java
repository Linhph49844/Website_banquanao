package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Cart;
import com.example.datn_meta.Entity.CartDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CartDetailsRepository extends JpaRepository<CartDetail, Long> {
    List<CartDetail> findByCart_Id(Long cartId);
    Optional<CartDetail> findByCart_IdAndProductDetail_Id(Long cartId, Long productDetailId);
    // Lấy cart lines + join đủ thông tin để render
    @Query("""
           select cd from CartDetail cd
           join fetch cd.productDetail pd
           left join fetch pd.product p
           left join fetch pd.color c
           left join fetch pd.size s
           left join fetch pd.mainImage img
           where cd.cart = :cart
           """)
    List<CartDetail> findAllByCartFetch(@Param("cart") Cart cart);

    @Query("""
   select coalesce(sum(cd.quantity),0)
   from CartDetail cd
   where cd.cart = :cart
""")
    int sumQtyByCart(@Param("cart") Cart cart);
    void deleteAllByCart_Id(Long cartId);
}
