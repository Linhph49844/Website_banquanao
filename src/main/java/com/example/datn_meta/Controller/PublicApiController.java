package com.example.datn_meta.Controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;

@Controller
@RequestMapping("/api/public")
public class PublicApiController {
    
    @PersistenceContext
    private EntityManager entityManager;
    
    // Simple test API endpoint (no authentication required)
    @GetMapping("/test")
    @ResponseBody
    public java.util.Map<String, Object> testPublicApi() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();
        result.put("success", true);
        result.put("message", "Public API is working!");
        result.put("timestamp", System.currentTimeMillis());
        return result;
    }
    
    // API endpoint to create sample images for testing (no authentication required)
    @PostMapping("/create-sample-images")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public java.util.Map<String, Object> createSampleImagesPublic() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();
        
        try {
            // Check if there are any products
            String productCountQuery = "SELECT COUNT(*) FROM Products";
            Object productCountResult = entityManager.createNativeQuery(productCountQuery).getSingleResult();
            Long productCount = 0L;
            if (productCountResult instanceof Number) {
                productCount = ((Number) productCountResult).longValue();
            }
            
            if (productCount == 0) {
                result.put("success", false);
                result.put("message", "No products found. Please create products first.");
                return result;
            }
            
            // Get all products that don't have images
            String getProductsQuery = "SELECT p.id_Product, pd.id_product_detail FROM Products p " +
                                    "LEFT JOIN Products_Detail pd ON pd.id_product = p.id_Product " +
                                    "WHERE p.id_Product NOT IN (" +
                                    "  SELECT DISTINCT pd2.id_product FROM Products_Detail pd2 " +
                                    "  JOIN Images_Detail id ON id.id_product_detail = pd2.id_product_detail" +
                                    ") " +
                                    "ORDER BY p.id_Product ASC";
            
            @SuppressWarnings("unchecked")
            List<Object[]> productRows = (List<Object[]>) entityManager
                .createNativeQuery(getProductsQuery)
                .getResultList();
            
            int createdCount = 0;
            
            for (Object[] row : productRows) {
                Long productId = ((Number) row[0]).longValue();
                Long productDetailId = row[1] != null ? ((Number) row[1]).longValue() : null;
                
                if (productDetailId != null) {
                    // Create sample image
                    String imageName = "sample_product_" + productId + "_" + productDetailId + ".jpg";
                    String imageUrl = "/images/products/sample_" + productId + "_" + productDetailId + ".jpg";
                    
                    // Insert into Images table
                    String insertImageQuery = "INSERT INTO Images (images_name, url_name) VALUES (?, ?)";
                    entityManager.createNativeQuery(insertImageQuery)
                        .setParameter(1, imageName)
                        .setParameter(2, imageUrl)
                        .executeUpdate();
                    
                    // Get the inserted image ID
                    String getIdQuery = "SELECT TOP 1 id_images FROM Images WHERE url_name = ? ORDER BY id_images DESC";
                    Object imageIdResult = entityManager
                        .createNativeQuery(getIdQuery)
                        .setParameter(1, imageUrl)
                        .getSingleResult();
                    
                    Long imageId = 0L;
                    if (imageIdResult instanceof Number) {
                        imageId = ((Number) imageIdResult).longValue();
                    }
                    
                    // Insert into Images_Detail table
                    String insertImageDetailQuery = "INSERT INTO Images_Detail (id_product_detail, id_images, thu_tu_anh, anh_chinh) VALUES (?, ?, ?, ?)";
                    entityManager.createNativeQuery(insertImageDetailQuery)
                        .setParameter(1, productDetailId)
                        .setParameter(2, imageId)
                        .setParameter(3, 1) // order
                        .setParameter(4, true) // main image
                        .executeUpdate();
                    
                    createdCount++;
                }
            }
            
            result.put("success", true);
            result.put("message", "Created " + createdCount + " sample images for products without images");
            result.put("created_count", createdCount);
            
        } catch (Exception e) {
            result.put("success", false);
            result.put("error", e.getMessage());
            e.printStackTrace();
        }
        
        return result;
    }
}
