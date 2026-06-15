package com.example.datn_meta.Controller.admin;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class ProductManagementController {

    private final ProductsRepository productsRepository;
    private final CategoryRepository categoryRepository;
    private final SizeRepository sizeRepository;
    private final ColorRepository colorRepository;
    private final ImagesRepository imagesRepository;
    private final TypeRepository typeRepository;
    private final BrandRepository brandRepository;
    private final ProductDetailRepository productDetailRepository;
    private final ImagesDetailRepository imagesDetailRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ProductManagementController(ProductsRepository productsRepository,
                                       CategoryRepository categoryRepository,
                                       SizeRepository sizeRepository,
                                       ColorRepository colorRepository,
                                       ImagesRepository imagesRepository,
                                       TypeRepository typeRepository,
                                       BrandRepository brandRepository,
                                       ProductDetailRepository productDetailRepository,
                                       ImagesDetailRepository imagesDetailRepository) {
        this.productsRepository = productsRepository;
        this.categoryRepository = categoryRepository;
        this.sizeRepository = sizeRepository;
        this.colorRepository = colorRepository;
        this.imagesRepository = imagesRepository;
        this.typeRepository = typeRepository;
        this.brandRepository = brandRepository;
        this.productDetailRepository = productDetailRepository;
        this.imagesDetailRepository = imagesDetailRepository;
    }

    // Products
    @GetMapping("/products")
    public List<ProductDTO> listProducts() {
        return productsRepository.findAll().stream().map(ProductDTO::fromEntity).toList();
    }

    @GetMapping("/products/{id}")
    public ResponseEntity<ProductDTO> getProduct(@PathVariable Long id) {
        return productsRepository.findById(id)
                .map(product -> ResponseEntity.ok(ProductDTO.fromEntity(product)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Check data availability
    @GetMapping("/check-data")
    public java.util.Map<String, Object> checkData() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();
        result.put("brands", brandRepository.findAll());
        result.put("categories", categoryRepository.findAll());
        result.put("types", typeRepository.findAll());
        result.put("brandsCount", brandRepository.count());
        result.put("categoriesCount", categoryRepository.count());
        result.put("typesCount", typeRepository.count());
        return result;
    }

    @PostMapping("/products")
    public ResponseEntity<?> createProduct(@RequestBody CreateProductRequest request) {
        try {
            System.out.println("Creating product with data: " + request);

            // Find the related entities
            Brand brand = brandRepository.findById(request.getBrandId())
                    .orElseThrow(() -> new RuntimeException("Brand not found with id: " + request.getBrandId()));
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new RuntimeException("Category not found with id: " + request.getCategoryId()));
            TypeEntity type = typeRepository.findById(request.getTypeId())
                    .orElseThrow(() -> new RuntimeException("Type not found with id: " + request.getTypeId()));

            System.out.println("Found entities - Brand: " + brand.getName() + ", Category: " + category.getName() + ", Type: " + type.getName());

            // Create new product
            Products product = new Products();
            product.setCode(request.getCode());
            product.setName(request.getName());
            product.setDescription(request.getDescription());
            product.setBrand(brand);
            product.setCategory(category);
            product.setType(type);
            // Set default status to 'active' (đang bán)
            product.setStatus(Products.Status.active);

            Products savedProduct = productsRepository.save(product);
            System.out.println("Product saved successfully with id: " + savedProduct.getId());

            return ResponseEntity.ok(savedProduct);
        } catch (Exception e) {
            System.err.println("Error creating product: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body("Error creating product: " + e.getMessage());
        }
    }

    @PostMapping("/products/{id}/variants")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<String> addProductVariants(@PathVariable Long id, @RequestBody java.util.Map<String, Object> request) {
        try {
            // Find the product
            java.util.Optional<Products> productOpt = productsRepository.findById(id);
            if (!productOpt.isPresent()) {
                return ResponseEntity.notFound().build();
            }

            Products product = productOpt.get();
            @SuppressWarnings("unchecked")
            List<java.util.Map<String, Object>> variants = (List<java.util.Map<String, Object>>) request.get("variants");

            // Validate variants
            if (variants == null || variants.isEmpty()) {
                return ResponseEntity.badRequest().body("Thiếu biến thể để thêm");
            }

            // Create product details for each variant
            for (java.util.Map<String, Object> variant : variants) {
                ProductDetail productDetail = new ProductDetail();
                productDetail.setProduct(product);

                // Set color
                Long colorId = Long.valueOf(variant.get("colorId").toString());
                java.util.Optional<Color> colorOpt = colorRepository.findById(colorId);
                if (colorOpt.isPresent()) {
                    productDetail.setColor(colorOpt.get());
                }

                // Set size
                Long sizeId = Long.valueOf(variant.get("sizeId").toString());
                java.util.Optional<Size> sizeOpt = sizeRepository.findById(sizeId);
                if (sizeOpt.isPresent()) {
                    productDetail.setSize(sizeOpt.get());
                }

                // Quantity and price (fallback to 0)
                try {
                    Object q = variant.get("quantity");
                    int quantity = q == null ? 0 : Integer.parseInt(q.toString());
                    productDetail.setQuantity(quantity);
                } catch (Exception __) { productDetail.setQuantity(0); }

                try {
                    Object p = variant.get("price");
                    java.math.BigDecimal price = p == null ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(p.toString());
                    productDetail.setPrice(price);
                } catch (Exception __) { productDetail.setPrice(java.math.BigDecimal.ZERO); }

                productDetail.setStatus(ProductDetail.Status.active);

                // Set images - create placeholder if none provided
                Images imageToSet = null;
                try {
                    Object imageUrlObj = variant.get("imageUrl");
                    if (imageUrlObj != null && !imageUrlObj.toString().trim().isEmpty()) {
                        String imageUrl = imageUrlObj.toString();
                        imageToSet = imagesRepository.findByUrl(imageUrl).orElse(null);
                    }
                } catch (Exception __) { /* ignore */ }

                // If no image provided, create a placeholder image
                if (imageToSet == null) {
                    Images placeholderImage = new Images();
                    placeholderImage.setName("placeholder_" + product.getId() + "_" + System.currentTimeMillis());
                    placeholderImage.setUrl("/images/placeholder.jpg"); // Default placeholder
                    imageToSet = imagesRepository.save(placeholderImage);
                }
                productDetail.setMainImage(imageToSet);

                // Save product detail FIRST to get the ID
                ProductDetail savedProductDetail = productDetailRepository.save(productDetail);

                // Lưu vào Inventory_History khi tạo ProductDetail mới
                Integer initialQuantity = savedProductDetail.getQuantity() != null ? savedProductDetail.getQuantity() : 0;
                if (initialQuantity > 0) {
                    try {
                        // Kiểm tra xem bảng có tồn tại không
                        String checkTableQuery = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'Inventory_History'";
                        Object tableExists = entityManager.createNativeQuery(checkTableQuery).getSingleResult();
                        Long tableCount = ((Number) tableExists).longValue();

                        if (tableCount > 0) {
                            String historyQuery = "INSERT INTO Inventory_History " +
                                    "(id_product_detail, old_quantity, new_quantity, quantity_change, change_type, change_date, changed_by) " +
                                    "VALUES (?, ?, ?, ?, ?, GETDATE(), ?)";

                            int rowsAffected = entityManager.createNativeQuery(historyQuery)
                                    .setParameter(1, savedProductDetail.getId())
                                    .setParameter(2, 0) // old_quantity = 0 (tạo mới)
                                    .setParameter(3, initialQuantity) // new_quantity = số lượng ban đầu
                                    .setParameter(4, initialQuantity) // quantity_change = số lượng ban đầu (vì từ 0 lên initialQuantity)
                                    .setParameter(5, "create") // change_type = "create"
                                    .setParameter(6, "system") // changed_by = "system" (hoặc có thể lấy từ Principal nếu có)
                                    .executeUpdate();

                            // Flush để đảm bảo insert được commit ngay
                            entityManager.flush();

                            System.out.println("✅ Đã lưu vào Inventory_History khi tạo ProductDetail mới: " +
                                    "productDetailId=" + savedProductDetail.getId() +
                                    ", quantity=" + initialQuantity +
                                    ", rowsAffected=" + rowsAffected);
                        } else {
                            System.out.println("⚠️ Bảng Inventory_History chưa tồn tại. Vui lòng chạy script SQL để tạo bảng.");
                        }
                    } catch (Exception historyError) {
                        // Nếu bảng chưa tồn tại, chỉ log warning, không fail
                        System.err.println("❌ LỖI KHI LƯU VÀO Inventory_History KHI TẠO MỚI:");
                        System.err.println("   Message: " + historyError.getMessage());
                        System.err.println("   Class: " + historyError.getClass().getName());
                        historyError.printStackTrace();
                    }
                }

                // Get all images for this variant from the images array
                @SuppressWarnings("unchecked")
                List<String> imageUrls = (List<String>) variant.get("images");

                if (imageUrls != null && !imageUrls.isEmpty()) {
                    // Save each image to Images_Detail table
                    for (int i = 0; i < imageUrls.size(); i++) {
                        String imageUrl = imageUrls.get(i);

                        // Skip empty or null URLs
                        if (imageUrl == null || imageUrl.trim().isEmpty()) {
                            continue;
                        }

                        // Find or create Images entity
                        Images imgEntity = imagesRepository.findByUrl(imageUrl).orElse(null);
                        if (imgEntity == null) {
                            // Create new Images entity if not found
                            Images newImage = new Images();
                            newImage.setName("variant_image_" + savedProductDetail.getId() + "_" + i);
                            newImage.setUrl(imageUrl);
                            imgEntity = imagesRepository.save(newImage);
                        }

                        // Create ImagesDetail entity and save it
                        ImagesDetail imagesDetail = new ImagesDetail();
                        imagesDetail.setProductDetail(savedProductDetail);
                        imagesDetail.setImages(imgEntity);
                        imagesDetail.setOrderIndex(i + 1);
                        imagesDetail.setMainImage(i == 0); // First image is main image

                        imagesDetailRepository.save(imagesDetail);
                    }
                }
            }

            return ResponseEntity.ok("Variants added successfully");
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/products/{id}")
    public ResponseEntity<Products> updateProduct(@PathVariable Long id, @RequestBody Products p) {
        return productsRepository.findById(id)
                .map(existing -> {
                    existing.setBrand(p.getBrand());
                    existing.setCategory(p.getCategory());
                    existing.setType(p.getType());
                    existing.setCode(p.getCode());
                    existing.setName(p.getName());
                    existing.setDescription(p.getDescription());
                    existing.setStatus(p.getStatus());
                    return ResponseEntity.ok(productsRepository.save(existing));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/products/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        if (!productsRepository.existsById(id)) return ResponseEntity.notFound().build();
        productsRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    // Category
    @GetMapping("/categories")
    public List<Category> listCategories(){ return categoryRepository.findAll(); }
    @PostMapping("/categories")
    public Category createCategory(@RequestBody Category c){ return categoryRepository.save(c); }
    @PutMapping("/categories/{id}")
    public ResponseEntity<Category> updateCategory(@PathVariable Long id, @RequestBody Category c){
        return categoryRepository.findById(id)
                .map(ex -> { ex.setName(c.getName()); return ResponseEntity.ok(categoryRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> deleteCategory(@PathVariable Long id){
        if(!categoryRepository.existsById(id)) return ResponseEntity.notFound().build();
        categoryRepository.deleteById(id); return ResponseEntity.noContent().build();
    }

    // Size
    @GetMapping("/sizes")
    public List<Size> listSizes(){ return sizeRepository.findAll(); }
    @PostMapping("/sizes")
    public Size createSize(@RequestBody Size s){ return sizeRepository.save(s); }
    @PutMapping("/sizes/{id}")
    public ResponseEntity<Size> updateSize(@PathVariable Long id, @RequestBody Size s){
        return sizeRepository.findById(id)
                .map(ex -> { ex.setName(s.getName()); return ResponseEntity.ok(sizeRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/sizes/{id}")
    public ResponseEntity<Void> deleteSize(@PathVariable Long id){
        if(!sizeRepository.existsById(id)) return ResponseEntity.notFound().build();
        sizeRepository.deleteById(id); return ResponseEntity.noContent().build();
    }

    // Color
    @GetMapping("/colors")
    public List<Color> listColors(){ return colorRepository.findAll(); }
    @PostMapping("/colors")
    public Color createColor(@RequestBody Color c){ return colorRepository.save(c); }
    @PutMapping("/colors/{id}")
    public ResponseEntity<Color> updateColor(@PathVariable Long id, @RequestBody Color c){
        return colorRepository.findById(id)
                .map(ex -> { ex.setName(c.getName()); return ResponseEntity.ok(colorRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/colors/{id}")
    public ResponseEntity<Void> deleteColor(@PathVariable Long id){
        if(!colorRepository.existsById(id)) return ResponseEntity.notFound().build();
        colorRepository.deleteById(id); return ResponseEntity.noContent().build();
    }

    // Images
    @GetMapping("/images")
    public List<Images> listImages(){ return imagesRepository.findAll(); }
    @PostMapping("/images")
    public Images createImage(@RequestBody Images i){ return imagesRepository.save(i); }
    @PutMapping("/images/{id}")
    public ResponseEntity<Images> updateImage(@PathVariable Long id, @RequestBody Images i){
        return imagesRepository.findById(id)
                .map(ex -> { ex.setName(i.getName()); ex.setUrl(i.getUrl()); return ResponseEntity.ok(imagesRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/images/{id}")
    public ResponseEntity<Void> deleteImage(@PathVariable Long id){
        if(!imagesRepository.existsById(id)) return ResponseEntity.notFound().build();
        imagesRepository.deleteById(id); return ResponseEntity.noContent().build();
    }

    // Type
    @GetMapping("/types")
    public List<TypeEntity> listTypes(){ return typeRepository.findAll(); }
    @PostMapping("/types")
    public TypeEntity createType(@RequestBody TypeEntity t){ return typeRepository.save(t); }
    @PutMapping("/types/{id}")
    public ResponseEntity<TypeEntity> updateType(@PathVariable Long id, @RequestBody TypeEntity t){
        return typeRepository.findById(id)
                .map(ex -> { ex.setName(t.getName()); return ResponseEntity.ok(typeRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/types/{id}")
    public ResponseEntity<Void> deleteType(@PathVariable Long id){
        if(!typeRepository.existsById(id)) return ResponseEntity.notFound().build();
        typeRepository.deleteById(id); return ResponseEntity.noContent().build();
    }

    // Brand
    @GetMapping("/brands")
    public List<Brand> listBrands(){ return brandRepository.findAll(); }
    @PostMapping("/brands")
    public Brand createBrand(@RequestBody Brand b){ return brandRepository.save(b); }
    @PutMapping("/brands/{id}")
    public ResponseEntity<Brand> updateBrand(@PathVariable Long id, @RequestBody Brand b){
        return brandRepository.findById(id)
                .map(ex -> { ex.setName(b.getName()); return ResponseEntity.ok(brandRepository.save(ex)); })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
    @DeleteMapping("/brands/{id}")
    public ResponseEntity<Void> deleteBrand(@PathVariable Long id){
        if(!brandRepository.existsById(id)) return ResponseEntity.notFound().build();
        brandRepository.deleteById(id); return ResponseEntity.noContent().build();
    }
    public static class ProductDTO {
        @JsonProperty("id_Product")
        private Long idProduct;
        @JsonProperty("products_code")
        private String productsCode;
        @JsonProperty("products_name")
        private String productsName;
        @JsonProperty("describe")
        private String describe;
        @JsonProperty("status")
        private String status;

        public static ProductDTO fromEntity(Products p){
            ProductDTO dto = new ProductDTO();
            dto.idProduct = p.getId();
            dto.productsCode = p.getCode();
            dto.productsName = p.getName();
            dto.describe = p.getDescription();
            dto.status = p.getStatus() != null ? p.getStatus().name() : null;
            return dto;
        }
    }

    public static class CreateProductRequest {
        private String code;
        private String name;
        private String description;
        private Long brandId;
        private Long categoryId;
        private Long typeId;
        // status không cần thiết vì sẽ được set mặc định là 'active' (đang bán)

        // Getters and setters
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }

        public Long getBrandId() { return brandId; }
        public void setBrandId(Long brandId) { this.brandId = brandId; }

        public Long getCategoryId() { return categoryId; }
        public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }

        public Long getTypeId() { return typeId; }
        public void setTypeId(Long typeId) { this.typeId = typeId; }
    }
}


