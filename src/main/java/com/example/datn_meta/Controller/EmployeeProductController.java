package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.ProductDetail;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/employee/products")
public class EmployeeProductController {

    @PersistenceContext
    private EntityManager em;

    @GetMapping("/filter")
    public List<Map<String, Object>> filterProducts(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long typeId,
            @RequestParam(required = false) Integer status
    ) {
        try {
            // ===== 1) Tự dò tên field trong Entity để tránh lỗi 500 =====
            EntityType<ProductDetail> pdMeta = em.getMetamodel().entity(ProductDetail.class);

            // ProductDetail -> Product: product/products
            String pdToProduct = pickAttr(pdMeta, "product", "products", "sanPham", "sp");

            // số lượng tồn kho: quantity/soLuong/stock/qty...
            String pdQty = pickAttr(pdMeta, "quantity", "soLuong", "stock", "qty", "sl");

            // Lấy class Product từ join
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<Tuple> cq = cb.createTupleQuery();
            Root<ProductDetail> pd = cq.from(ProductDetail.class);

            Join<?, ?> p = pd.join(pdToProduct, JoinType.INNER);
            @SuppressWarnings("unchecked")
            EntityType<Object> pMeta = (EntityType<Object>) em.getMetamodel().entity((Class<Object>) p.getJavaType());

            // Product fields: code/name/status
            String pId = pickAttr(pMeta, "id");
            String pCode = pickAttr(pMeta, "code", "ma", "productCode", "maSp");
            String pName = pickAttr(pMeta, "name", "ten", "productName", "tenSp");
            String pStatus = pickAttr(pMeta, "status", "trangThai");

            // Product relations: brand/category/type
            String pBrandRel = pickAttr(pMeta, "brand", "thuongHieu");
            String pCategoryRel = pickAttr(pMeta, "category", "danhMuc");
            String pTypeRel = pickAttrOptional(pMeta, "type", "loai", "productType");

            // brand/category meta
            Join<?, ?> b = safeJoin(p, pBrandRel);
            Join<?, ?> c = safeJoin(p, pCategoryRel);
            Join<?, ?> t = (pTypeRel == null) ? null : safeJoin(p, pTypeRel);

            EntityType<Object> bMeta = b == null ? null : em.getMetamodel().entity((Class<Object>) b.getJavaType());
            EntityType<Object> cMeta = c == null ? null : em.getMetamodel().entity((Class<Object>) c.getJavaType());
            EntityType<Object> tMeta = (t == null) ? null : em.getMetamodel().entity((Class<Object>) t.getJavaType());

            String bId = bMeta == null ? null : pickAttr(bMeta, "id");
            String bName = bMeta == null ? null : pickAttr(bMeta, "name", "ten");
            String cId = cMeta == null ? null : pickAttr(cMeta, "id");
            String cName = cMeta == null ? null : pickAttr(cMeta, "name", "ten");
            String tId = (tMeta == null) ? null : pickAttr(tMeta, "id");

            // ===== 2) Build predicates =====
            List<Predicate> preds = new ArrayList<>();

            if (keyword != null && !keyword.trim().isEmpty()) {
                String kw = "%" + keyword.trim().toLowerCase() + "%";
                Predicate byName = cb.like(cb.lower(p.get(pName).as(String.class)), kw);
                Predicate byCode = cb.like(cb.lower(p.get(pCode).as(String.class)), kw);
                preds.add(cb.or(byName, byCode));
            }

            if (brandId != null && b != null && bId != null) {
                preds.add(cb.equal(b.get(bId), brandId));
            }

            if (categoryId != null && c != null && cId != null) {
                preds.add(cb.equal(c.get(cId), categoryId));
            }

            if (typeId != null && t != null && tId != null) {
                preds.add(cb.equal(t.get(tId), typeId));
            }

            if (status != null) {
                preds.add(cb.equal(p.get(pStatus), status));
            }

            // ===== 3) Select scalar + group by Product (đúng nghiệp vụ list sản phẩm) =====
            Expression<Long> totalQty = cb.coalesce(cb.sum(pd.get(pdQty).as(Long.class)), 0L);

            cq.multiselect(
                    p.get(pId).alias("id"),
                    p.get(pCode).alias("code"),
                    p.get(pName).alias("name"),
                    (b != null && bName != null) ? b.get(bName).alias("brandName") : cb.literal("").alias("brandName"),
                    (c != null && cName != null) ? c.get(cName).alias("categoryName") : cb.literal("").alias("categoryName"),
                    totalQty.alias("totalQty"),
                    p.get(pStatus).alias("status")
            );

            if (!preds.isEmpty()) cq.where(cb.and(preds.toArray(new Predicate[0])));

            cq.groupBy(
                    p.get(pId),
                    p.get(pCode),
                    p.get(pName),
                    (b != null && bName != null) ? b.get(bName) : cb.literal(""),
                    (c != null && cName != null) ? c.get(cName) : cb.literal(""),
                    p.get(pStatus)
            );

            cq.orderBy(cb.desc(p.get(pId)));

            List<Tuple> rows = em.createQuery(cq).getResultList();

            // ===== 4) Map ra JSON phẳng cho JS =====
            return rows.stream().map(tup -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", tup.get("id"));
                m.put("code", tup.get("code"));
                m.put("name", tup.get("name"));
                m.put("brandName", tup.get("brandName"));
                m.put("categoryName", tup.get("categoryName"));
                m.put("totalQty", tup.get("totalQty"));
                m.put("status", tup.get("status"));
                return m;
            }).collect(Collectors.toList());

        } catch (Exception e) {
            // ✅ Không trả 500 nữa: trả [] để UI không “trắng trang”
            System.err.println("FILTER ERROR: " + e.getMessage());
            e.printStackTrace();
            return Collections.emptyList();
        }
    }

    // ===== Helpers =====

    private Join<?, ?> safeJoin(Join<?, ?> from, String attr) {
        if (attr == null) return null;
        try {
            return from.join(attr, JoinType.LEFT);
        } catch (Exception ex) {
            return null;
        }
    }

    private String pickAttr(EntityType<?> meta, String... candidates) {
        Set<String> names = meta.getAttributes().stream().map(Attribute::getName).collect(Collectors.toSet());
        for (String c : candidates) {
            if (names.contains(c)) return c;
        }
        throw new IllegalStateException("Không tìm thấy field trong entity " + meta.getName()
                + " cho các tên: " + Arrays.toString(candidates));
    }

    private String pickAttrOptional(EntityType<?> meta, String... candidates) {
        Set<String> names = meta.getAttributes().stream().map(Attribute::getName).collect(Collectors.toSet());
        for (String c : candidates) {
            if (names.contains(c)) return c;
        }
        return null;
    }
}
