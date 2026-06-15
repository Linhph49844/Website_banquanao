package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Brand;
import com.example.datn_meta.Entity.Category;
import com.example.datn_meta.Entity.Images;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.TypeEntity;
import com.example.datn_meta.Repository.BrandRepository;
import com.example.datn_meta.Repository.CategoryRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.TypeRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequiredArgsConstructor
public class ProductController {
    private final ProductDetailRepository pdRepo;
    private final BrandRepository brandRepo;
    private final CategoryRepository categoryRepo;
    private final TypeRepository typeRepo;

    @PersistenceContext
    private EntityManager entityManager;

    @GetMapping("/products")
    public String listProducts(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
                               @org.springframework.web.bind.annotation.RequestParam(defaultValue = "6") int size,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) Long brandId,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) Long categoryId,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) Long typeId,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) BigDecimal minPrice,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) BigDecimal maxPrice,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) String sortBy,
                               @org.springframework.web.bind.annotation.RequestParam(required = false) String search,
                               Model model) {

        // Xác định sort
        Sort sort = Sort.by(Sort.Direction.DESC, "id");
        if (sortBy != null && !sortBy.isEmpty()) {
            String[] parts = sortBy.split("-");
            if (parts.length == 2) {
                String field = parts[0];
                String direction = parts[1];
                if ("price".equals(field)) {
                    sort = Sort.by("desc".equals(direction) ? Sort.Direction.DESC : Sort.Direction.ASC, "price");
                } else if ("createdAt".equals(field) || "productName".equals(field)) {
                    sort = Sort.by("desc".equals(direction) ? Sort.Direction.DESC : Sort.Direction.ASC, "id");
                }
            }
        }

        // Build specification với filters
        Specification<ProductDetail> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("status"), ProductDetail.Status.active),
                cb.greaterThan(root.get("quantity"), 0)
        );

        // Filter theo brand (chọn 1 thương hiệu)
        if (brandId != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("product").get("brand").get("id"), brandId)
            );
        }

        // Filter theo category (chọn 1 danh mục)
        if (categoryId != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("product").get("category").get("id"), categoryId)
            );
        }

        // Filter theo type (chọn 1 kiểu loại)
        if (typeId != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("product").get("type").get("id"), typeId)
            );
        }

        // Filter theo giá
        if (minPrice != null) {
            spec = spec.and((root, query, cb) ->
                    cb.greaterThanOrEqualTo(root.get("price"), minPrice)
            );
        }

        if (maxPrice != null) {
            spec = spec.and((root, query, cb) ->
                    cb.lessThanOrEqualTo(root.get("price"), maxPrice)
            );
        }

        // Filter theo tìm kiếm (tìm theo tên sản phẩm)
        if (search != null && !search.trim().isEmpty()) {
            String searchTerm = "%" + search.trim().toLowerCase() + "%";
            spec = spec.and((root, query, cb) ->
                    cb.like(cb.lower(root.get("product").get("name")), searchTerm)
            );
        }

        // Query tất cả ProductDetail theo filters (chưa paginate)
        List<ProductDetail> allProductDetails = pdRepo.findAll(spec);

        // Eager load product, images, color, size để tránh lazy loading exception
        allProductDetails.forEach(pd -> {
            if (pd.getProduct() != null) {
                pd.getProduct().getName(); // Trigger lazy load
                if (pd.getProduct().getBrand() != null) pd.getProduct().getBrand().getName();
                if (pd.getProduct().getCategory() != null) pd.getProduct().getCategory().getName();
            }
            if (pd.getMainImage() != null) {
                pd.getMainImage().getUrl(); // Trigger lazy load
            }
            // Eager load color và size để hiển thị biến thể
            if (pd.getColor() != null) {
                pd.getColor().getName(); // Trigger lazy load
                pd.getColor().getColorCode(); // Trigger lazy load
            }
            if (pd.getSize() != null) {
                pd.getSize().getName(); // Trigger lazy load
            }

            // Tính discounted price cho mỗi variant nếu có promotion
            BigDecimal variantDiscountedPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
            pd.setDiscountedPrice(variantDiscountedPrice);
        });

        // Group variants theo product và tính min/max price (ưu tiên giá khuyến mãi)
        Map<Long, List<ProductDetail>> variantsByProduct = new LinkedHashMap<>();
        for (ProductDetail pd : allProductDetails) {
            Long productId = pd.getProduct().getId();
            if (!variantsByProduct.containsKey(productId)) {
                variantsByProduct.put(productId, new ArrayList<>());
            }
            variantsByProduct.get(productId).add(pd);
        }

        // Lấy 1 variant đại diện cho mỗi product và thêm min/max price
        Map<Long, ProductDetail> productMap = new LinkedHashMap<>();
        for (Map.Entry<Long, List<ProductDetail>> entry : variantsByProduct.entrySet()) {
            List<ProductDetail> variants = entry.getValue();
            ProductDetail representative = variants.get(0); // Lấy variant đầu tiên làm đại diện

            // Tính min/max price (ưu tiên giá khuyến mãi)
            BigDecimal minPriceValue = variants.stream()
                    .map(v -> v.getDiscountedPrice() != null ? v.getDiscountedPrice() : v.getPrice())
                    .min(BigDecimal::compareTo)
                    .orElse(BigDecimal.ZERO);

            BigDecimal maxPriceValue = variants.stream()
                    .map(v -> v.getDiscountedPrice() != null ? v.getDiscountedPrice() : v.getPrice())
                    .max(BigDecimal::compareTo)
                    .orElse(BigDecimal.ZERO);

            // Lưu minPrice và maxPrice vào representative variant
            representative.setMinPrice(minPriceValue);
            representative.setMaxPrice(maxPriceValue);
            productMap.put(entry.getKey(), representative);
        }

        List<ProductDetail> distinctProducts = new ArrayList<>(productMap.values());

        // Sắp xếp lại - MẶC ĐỊNH sắp xếp theo ID giảm dần (mới nhất) nếu không có sortBy hoặc sortBy là "Mới nhất"
        if (sortBy != null && !sortBy.isEmpty()) {
            String[] parts = sortBy.split("-");
            if (parts.length == 2) {
                String field = parts[0];
                String direction = parts[1];
                if ("price".equals(field)) {
                    distinctProducts.sort(Comparator.comparing(ProductDetail::getPrice));
                    if ("desc".equals(direction)) {
                        Collections.reverse(distinctProducts);
                    }
                } else if ("productName".equals(field)) {
                    distinctProducts.sort(Comparator.comparing(pd -> pd.getProduct().getName()));
                    if ("desc".equals(direction)) {
                        Collections.reverse(distinctProducts);
                    }
                } else if ("createdAt".equals(field) || "newest".equals(field) || "latest".equals(field)) {
                    // Sắp xếp theo ID giảm dần (mới nhất) - sản phẩm có ID lớn hơn = mới hơn
                    distinctProducts.sort(Comparator.comparing((ProductDetail pd) -> pd.getId()).reversed());
                }
            }
        } else {
            // Mặc định: sắp xếp theo ID giảm dần (mới nhất) khi không có sortBy
            distinctProducts.sort(Comparator.comparing((ProductDetail pd) -> pd.getId()).reversed());
        }

        // Fetch ảnh chính từ Images_Detail cho từng product
        for (ProductDetail product : distinctProducts) {
            try {
                // Query để lấy ảnh chính (anh_chinh = 1) hoặc ảnh đầu tiên của product
                String imageQuery = "SELECT TOP 1 img.id_images, img.images_name, img.url_name " +
                        "FROM Images_Detail id " +
                        "JOIN Images img ON img.id_images = id.id_images " +
                        "JOIN Products_Detail pd ON pd.id_product_detail = id.id_product_detail " +
                        "WHERE pd.id_product = ? " +
                        "ORDER BY id.anh_chinh DESC, id.thu_tu_anh ASC";

                @SuppressWarnings("unchecked")
                List<Object[]> imageRows = entityManager.createNativeQuery(imageQuery)
                        .setParameter(1, product.getProduct().getId())
                        .getResultList();

                if (!imageRows.isEmpty()) {
                    Object[] imgRow = imageRows.get(0);
                    Long imgId = ((Number) imgRow[0]).longValue();
                    String imgName = (String) imgRow[1];
                    String imgUrl = (String) imgRow[2];

                    // Tạo đối tượng Images và set vào representative
                    Images mainImg = Images.builder()
                            .id(imgId)
                            .name(imgName)
                            .url(imgUrl)
                            .build();
                    product.setMainImage(mainImg);
                }
            } catch (Exception e) {
                System.err.println("Error fetching main image for product " + product.getProduct().getId() + ": " + e.getMessage());
            }
        }

        // Phân trang thủ công
        int totalElements = distinctProducts.size();
        int totalPages = (int) Math.ceil((double) totalElements / size);
        int start = page * size;
        int end = Math.min(start + size, distinctProducts.size());
        List<ProductDetail> pagedProducts = start < distinctProducts.size()
                ? distinctProducts.subList(start, end)
                : Collections.emptyList();

        // Lấy danh sách brands và categories cho filter (sắp xếp theo tên)
        List<Brand> brands = brandRepo.findAll(org.springframework.data.domain.Sort.by("name"));
        // Chỉ lấy danh mục "Áo" và "Quần"
        List<Category> allCategories = categoryRepo.findAll(org.springframework.data.domain.Sort.by("name"));
        List<Category> categories = allCategories.stream()
                .filter(c -> c.getName().equals("Áo") || c.getName().equals("Quần"))
                .collect(Collectors.toList());

        // Lấy danh sách types cho filter (sắp xếp theo tên)
        List<TypeEntity> types = typeRepo.findAll(org.springframework.data.domain.Sort.by("name"));

        model.addAttribute("products", pagedProducts);
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", totalPages);
        model.addAttribute("totalElements", totalElements);
        model.addAttribute("brands", brands);
        model.addAttribute("categories", categories);
        model.addAttribute("types", types);
        model.addAttribute("selectedBrandId", brandId);
        model.addAttribute("selectedCategoryId", categoryId);
        model.addAttribute("selectedTypeId", typeId);
        model.addAttribute("selectedMinPrice", minPrice);
        model.addAttribute("selectedMaxPrice", maxPrice);
        model.addAttribute("selectedSort", sortBy);
        model.addAttribute("search", search);

        return "products/products";
    }

    @GetMapping("/product/{detailId}")
    @Transactional(readOnly = true)
    public String viewDetail(@PathVariable Long detailId, Model model) {
        var pd = pdRepo.fetchById(detailId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        // Tính discounted price cho productDetail hiện tại nếu có promotion
        BigDecimal discountedPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
        pd.setDiscountedPrice(discountedPrice);

        // Lấy thông tin promotion để hiển thị (bao gồm buy_x_get_y)
        Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
        model.addAttribute("promotionInfo", promotionInfo);

        // Lấy tất cả variants của product này để hiển thị options
        List<ProductDetail> allVariants = pdRepo.findAllVariantsByProductId(pd.getProduct().getId());

        // Debug: log số variants
        System.out.println("ProductController.viewDetail: Product ID = " + pd.getProduct().getId());
        System.out.println("ProductController.viewDetail: Found " + allVariants.size() + " active variants");

        // Build promotion info map cho tất cả variants
        Map<Long, Map<String, Object>> promotionInfoMap = new HashMap<>();

        // Eager load tất cả associations để tránh lazy loading exception
        for (ProductDetail variant : allVariants) {
            // Trigger lazy load cho tất cả associations
            if (variant.getColor() != null) {
                variant.getColor().getName();
                variant.getColor().getColorCode();
            }
            if (variant.getSize() != null) {
                variant.getSize().getName();
            }
            if (variant.getMainImage() != null) {
                variant.getMainImage().getUrl();
            }

            // Tính discounted price cho mỗi variant nếu có promotion
            BigDecimal variantDiscountedPrice = getDiscountedPrice(variant.getId(), variant.getPrice());
            variant.setDiscountedPrice(variantDiscountedPrice);

            // Lấy promotion info cho variant này
            Map<String, Object> variantPromoInfo = getPromotionInfo(variant.getId());
            if (variantPromoInfo != null) {
                promotionInfoMap.put(variant.getId(), variantPromoInfo);
            }
        }

        // Group variants theo color - gộp các màu trùng lặp (cùng name hoặc colorCode) lại
        // Sử dụng color name/colorCode làm key để gộp các màu giống nhau, không phân biệt color ID
        Map<String, List<ProductDetail>> variantsByColorKey = new LinkedHashMap<>();

        for (ProductDetail variant : allVariants) {
            if (variant.getColor() == null) continue;

            // Tạo key từ color name và colorCode để gộp các màu giống nhau
            String colorName = variant.getColor().getName() != null ? variant.getColor().getName().trim().toLowerCase() : "";
            String colorCode = variant.getColor().getColorCode() != null ? variant.getColor().getColorCode().trim().toLowerCase() : "";

            // Nếu có colorCode, ưu tiên dùng colorCode làm key (vì chính xác hơn)
            // Nếu không có colorCode, dùng color name
            // Nếu không có cả 2, fallback về color ID (không nên xảy ra)
            String colorKey;
            if (!colorCode.isEmpty()) {
                colorKey = colorCode;
            } else if (!colorName.isEmpty()) {
                colorKey = colorName;
            } else {
                colorKey = String.valueOf(variant.getColor().getId());
            }

            // Gộp tất cả variants của cùng một màu (cùng colorKey) lại
            if (!variantsByColorKey.containsKey(colorKey)) {
                variantsByColorKey.put(colorKey, new ArrayList<>());
            }
            variantsByColorKey.get(colorKey).add(variant);
        }

        // Chuyển đổi sang Map<Long, List<ProductDetail>>
        // Gộp tất cả variants có cùng colorKey (cùng colorCode hoặc name) vào một entry
        // Chỉ tạo một entry cho mỗi màu, sử dụng color ID của variant đầu tiên
        Map<Long, List<ProductDetail>> uniqueVariantsByColor = new LinkedHashMap<>();

        // Map để lưu colorKey -> List<color IDs> (tất cả color IDs có cùng màu)
        Map<String, List<Long>> colorKeyToColorIds = new HashMap<>();

        for (Map.Entry<String, List<ProductDetail>> entry : variantsByColorKey.entrySet()) {
            String colorKey = entry.getKey();
            List<ProductDetail> variants = entry.getValue();
            if (!variants.isEmpty()) {
                // Lấy tất cả color IDs có trong variants này (có thể có nhiều color IDs khác nhau cho cùng một màu)
                List<Long> allColorIdsInVariants = variants.stream()
                        .map(v -> v.getColor().getId())
                        .distinct()
                        .collect(java.util.stream.Collectors.toList());

                colorKeyToColorIds.put(colorKey, allColorIdsInVariants);

                // Sử dụng color ID đầu tiên làm key chính
                Long firstColorId = allColorIdsInVariants.get(0);

                // Gộp tất cả variants vào key này
                uniqueVariantsByColor.put(firstColorId, variants);

                System.out.println("Grouped color key: " + colorKey + " -> color IDs: " + allColorIdsInVariants +
                        ", variants count: " + variants.size());
            }
        }

        // Thêm thông tin colorKey mapping vào model để frontend sử dụng
        model.addAttribute("colorKeyToColorIds", colorKeyToColorIds);

        Set<Long> availableSizes = allVariants.stream()
                .map(v -> v.getSize().getId())
                .collect(Collectors.toSet());

        model.addAttribute("productDetail", pd);
        model.addAttribute("allVariants", allVariants);
        model.addAttribute("variantsByColor", uniqueVariantsByColor);
        model.addAttribute("availableSizes", availableSizes);
        model.addAttribute("promotionInfoMap", promotionInfoMap);

        return "products/product-detail";
    }

    // Helper method để tính discounted price
    private BigDecimal getDiscountedPrice(Long productDetailId, BigDecimal basePrice) {
        try {
            String promoQuery =
                    "SELECT p.promotion_type, p.discount_value " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();

            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                String type = (String) prow[0];
                BigDecimal value = (BigDecimal) prow[1];
                return computeDiscountedPrice(basePrice, type, value);
            }
        } catch (Exception e) {
            System.err.println("Error computing discounted price: " + e.getMessage());
        }
        return null;
    }

    // Helper to compute discounted price for percentage and fixed_amount
    private BigDecimal computeDiscountedPrice(BigDecimal basePrice, String type, BigDecimal value) {
        try {
            if (basePrice == null || type == null || value == null) return null;

            if ("percentage".equalsIgnoreCase(type)) {
                BigDecimal hundred = new BigDecimal("100");
                BigDecimal factor = hundred.subtract(value).max(BigDecimal.ZERO).divide(hundred, 2, RoundingMode.HALF_UP);
                return basePrice.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(type)) {
                // Với fixed_amount: phải đảm bảo giá sau giảm >= 100k
                BigDecimal minimumPrice = new BigDecimal("100000"); // 100k
                BigDecimal discountedPrice = basePrice.subtract(value);

                // Nếu giá sau giảm < 100k, không áp dụng khuyến mãi (return null)
                if (discountedPrice.compareTo(minimumPrice) < 0) {
                    System.out.println("⚠️ Không áp dụng khuyến mãi fixed_amount: Giá sản phẩm (" + basePrice +
                            ") - Giảm (" + value + ") = " + discountedPrice + " < " + minimumPrice);
                    return null; // Không áp dụng khuyến mãi
                }

                return discountedPrice.setScale(2, RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception e) {
            return null;
        }
    }

    // Helper method để lấy thông tin promotion (bao gồm type và description cho buy_x_get_y)
    private Map<String, Object> getPromotionInfo(Long productDetailId) {
        try {
            String promoQuery =
                    "SELECT p.promotion_id, p.promotion_type, p.discount_value, p.description " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();

            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                Map<String, Object> promoInfo = new java.util.HashMap<>();
                promoInfo.put("id", prow[0]);
                promoInfo.put("type", prow[1]);
                promoInfo.put("value", prow[2]);
                promoInfo.put("description", prow[3]);
                return promoInfo;
            }
        } catch (Exception e) {
            System.err.println("Error getting promotion info: " + e.getMessage());
        }
        return null;
    }

    // API endpoint để lấy tất cả ảnh của một product (cho customer)
    @GetMapping("/api/products/{productId}/images")
    @org.springframework.web.bind.annotation.ResponseBody
    public List<java.util.Map<String, Object>> getProductImages(@PathVariable Long productId) {
        try {
            // Query to get all unique images for a product from Images_Detail
            String query = "SELECT DISTINCT img.id_images, img.images_name, img.url_name " +
                    "FROM Images img " +
                    "WHERE img.id_images IN (" +
                    "  SELECT DISTINCT id.id_images " +
                    "  FROM Images_Detail id " +
                    "  JOIN Products_Detail pd ON pd.id_product_detail = id.id_product_detail " +
                    "  WHERE pd.id_product = ? " +
                    ") " +
                    "ORDER BY img.id_images ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createNativeQuery(query)
                    .setParameter(1, productId)
                    .getResultList();

            List<java.util.Map<String, Object>> images = new java.util.ArrayList<>();
            for (Object[] row : rows) {
                java.util.Map<String, Object> image = new java.util.HashMap<>();
                image.put("id", row[0]);
                image.put("name", row[1]);
                image.put("url", row[2]);
                images.add(image);
            }

            return images;
        } catch (Exception e) {
            System.err.println("Error fetching product images: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    // API endpoint để lấy ảnh của một productDetail (cho customer)
    @GetMapping("/api/product-detail/{productDetailId}/images")
    @org.springframework.web.bind.annotation.ResponseBody
    public List<java.util.Map<String, Object>> getProductDetailImages(@PathVariable Long productDetailId) {
        try {
            // Query to get images for a specific product detail
            String query = "SELECT i.id_images, i.images_name, i.url_name, id.thu_tu_anh, id.anh_chinh " +
                    "FROM Images_Detail id " +
                    "JOIN Images i ON i.id_images = id.id_images " +
                    "WHERE id.id_product_detail = ? " +
                    "ORDER BY id.anh_chinh DESC, id.thu_tu_anh ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createNativeQuery(query)
                    .setParameter(1, productDetailId)
                    .getResultList();

            // Nếu không có trong Images_Detail, fallback to Products_Detail.id_images
            if (rows.isEmpty()) {
                query = "SELECT pd.id_images, img.images_name, img.url_name, 1 as thu_tu_anh, 1 as anh_chinh " +
                        "FROM Products_Detail pd " +
                        "JOIN Images img ON img.id_images = pd.id_images " +
                        "WHERE pd.id_product_detail = ?";

                rows = entityManager.createNativeQuery(query)
                        .setParameter(1, productDetailId)
                        .getResultList();
            }

            List<java.util.Map<String, Object>> images = new java.util.ArrayList<>();
            for (Object[] row : rows) {
                java.util.Map<String, Object> image = new java.util.HashMap<>();
                image.put("id", row[0]);
                image.put("name", row[1]);
                image.put("url", row[2]);
                image.put("order", row[3]);
                image.put("isMain", row[4]);
                images.add(image);
            }

            return images;
        } catch (Exception e) {
            System.err.println("Error fetching product detail images: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }
}
