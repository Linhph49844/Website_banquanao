package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.Products;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductDetailRepository extends JpaRepository<ProductDetail, Long>, JpaSpecificationExecutor<ProductDetail> {
    @Query("select coalesce(sum(pd.quantity),0) from ProductDetail pd where pd.product = :product")
    Long sumQuantityByProduct(@Param("product") Products product);

    @Query("""
        select pd from ProductDetail pd
        join fetch pd.product p
        left join fetch pd.color c
        left join fetch pd.size s
        left join fetch pd.mainImage img
        where pd.id = :id
    """)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ProductDetail> fetchById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"product", "color", "size", "mainImage"})
    List<ProductDetail> findTop20ByOrderByIdDesc();

    // Lấy tất cả variants của 1 product để hiển thị trên trang chi tiết
    @Query("""
        select pd from ProductDetail pd
        join fetch pd.product p
        left join fetch pd.color c
        left join fetch pd.size s
        left join fetch pd.mainImage img
        where pd.product.id = :productId
        and pd.status = com.example.datn_meta.Entity.ProductDetail.Status.active
        order by pd.color.id, pd.size.id
    """)
    @EntityGraph(attributePaths = {"product", "color", "size", "mainImage"})
    List<ProductDetail> findAllVariantsByProductId(@Param("productId") Long productId);

    // Query để lấy ProductDetail với eager fetch mainImage, product, color, size (dùng cho homepage)
    @Query("""
        select pd from ProductDetail pd
        join fetch pd.product p
        left join fetch pd.color c
        left join fetch pd.size s
        left join fetch pd.mainImage img
        where pd.status = com.example.datn_meta.Entity.ProductDetail.Status.active
        and pd.quantity > 0
        order by pd.id desc
    """)
    List<ProductDetail> findAllActiveWithEagerFetch();
    @Query("""
SELECT p FROM ProductDetail p
WHERE (:keyword IS NULL OR
       LOWER(p.product.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
       OR LOWER(p.product.code) LIKE LOWER(CONCAT('%', :keyword, '%')))
AND (:brandId IS NULL OR p.product.brand.id = :brandId)
AND (:categoryId IS NULL OR p.product.category.id = :categoryId)
AND (:typeId IS NULL OR p.product.type.id = :typeId)
AND (:status IS NULL OR p.status = :status)
""")
    List<ProductDetail> filterEmployee(
            @Param("keyword") String keyword,
            @Param("brandId") Long brandId,
            @Param("categoryId") Long categoryId,
            @Param("typeId") Long typeId,
            @Param("status") Integer status
    );



}


