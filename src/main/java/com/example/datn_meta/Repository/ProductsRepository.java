package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.Products;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductsRepository extends JpaRepository<Products, Long> {
    @Query("select coalesce(sum(pd.quantity),0) from ProductDetail pd where pd.product.id = :productId")
    Long sumQuantity(@Param("productId") Long productId);

    @Query(value = "SELECT p.id_Product, p.products_code, p.products_name, p.describe, p.status, " +
                   "       b.brand_name, c.category_name, t.type_name, " +
                   "       COALESCE(SUM(CASE WHEN pd.status = 'active' THEN pd.quantity ELSE 0 END),0) AS total_qty, " +
                   "       COUNT(pd.id_product_detail) AS variant_count, " +
                   "       p.id_brand, p.id_category, p.id_type, " +
                   "       MAX(pd.create_date) AS last_updated_date " +
                   "FROM Products p " +
                   "JOIN Brand b ON b.id_brand = p.id_brand " +
                   "JOIN Category c ON c.id_category = p.id_category " +
                   "JOIN Type t ON t.id_type = p.id_type " +
                   "LEFT JOIN Products_Detail pd ON pd.id_product = p.id_Product " +
                   "GROUP BY p.id_Product, p.products_code, p.products_name, p.describe, p.status, b.brand_name, c.category_name, t.type_name, p.id_brand, p.id_category, p.id_type " +
                   "ORDER BY p.id_Product ASC", nativeQuery = true)
    java.util.List<Object[]> fetchProductSummaries();

    @Query(value = "SELECT p.id_Product, p.products_code, p.products_name, p.describe, " +
                   "       b.brand_name, c.category_name, t.type_name, " +
                   "       pd.id_product_detail, col.color_name, s.size_name, " +
                   "       pd.quantity, pd.price, pd.status, " +
                   "       COALESCE(" +
                   "        (SELECT TOP 1 img.url_name FROM Images_Detail id " +
                   "         JOIN Images img ON img.id_images = id.id_images " +
                   "         WHERE id.id_product_detail = pd.id_product_detail " +
                   "         ORDER BY id.anh_chinh DESC, id.thu_tu_anh ASC), " +
                   "        (SELECT img.url_name FROM Images img WHERE img.id_images = pd.id_images) " +
                   "       ) as images_url " +
                   "FROM Products p " +
                   "LEFT JOIN Brand b ON b.id_brand = p.id_brand " +
                   "LEFT JOIN Category c ON c.id_category = p.id_category " +
                   "LEFT JOIN Type t ON t.id_type = p.id_type " +
                   "LEFT JOIN Products_Detail pd ON pd.id_product = p.id_Product " +
                   "LEFT JOIN Color col ON col.id_color = pd.id_color " +
                   "LEFT JOIN Size s ON s.id_size = pd.id_size " +
                   "ORDER BY p.id_Product ASC, pd.id_product_detail ASC", nativeQuery = true)
    java.util.List<Object[]> fetchProductsWithVariants();
}


