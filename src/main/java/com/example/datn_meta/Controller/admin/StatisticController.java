package com.example.datn_meta.Controller.admin;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.InvoiceDetail;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.Promotion;
import com.example.datn_meta.Repository.InvoiceDetailRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.PromotionDetailRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.InvoiceService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.Principal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Controller
@RequiredArgsConstructor
public class StatisticController {

    private final InvoiceService invoiceService;
    private final UserDao userDao;
    private final ProductDetailRepository productDetailRepository;
    private final InvoiceDetailRepository invoiceDetailRepository;
    private final PromotionDetailRepository promotionDetailRepo;

    @PersistenceContext
    private EntityManager entityManager;

    @GetMapping("/admin/statistics")
    public String showStatistics(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Integer year,
            Model model,
            Principal principal
    ) {

        /* ================= USER INFO ================= */
        if (principal != null) {
            userDao.findByEmailOrPhone(principal.getName())
                    .ifPresent(u -> model.addAttribute("fullName", u.getFullName()));
        }

        /* ================= DATE FILTER ================= */
        LocalDate today = LocalDate.now();
        LocalDate filterStart = today.minusDays(6);
        LocalDate filterEnd = today;

        try {
            if (startDate != null && !startDate.isBlank()) filterStart = LocalDate.parse(startDate);
            if (endDate != null && !endDate.isBlank()) filterEnd = LocalDate.parse(endDate);
        } catch (Exception ignored) {}

        if (filterStart.isAfter(filterEnd)) {
            LocalDate tmp = filterStart;
            filterStart = filterEnd;
            filterEnd = tmp;
        }

        boolean hasDateFilter =
                (startDate != null && !startDate.isBlank()) ||
                        (endDate != null && !endDate.isBlank());

        LocalDateTime startDateTime = filterStart.atStartOfDay();
        LocalDateTime endDateTime = filterEnd.atTime(23, 59, 59);

        DateTimeFormatter displayFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        NumberFormat moneyFmt = NumberFormat.getInstance(new Locale("vi", "VN"));

        /* ================= REVENUE ================= */
        BigDecimal todayRevenue = nvl(invoiceService.getRevenueByDate(today));
        BigDecimal monthRevenue = nvl(invoiceService.getRevenueByMonth(today.getYear(), today.getMonthValue()));
        BigDecimal totalRevenue = nvl(invoiceService.getTotalRevenue());

        model.addAttribute("todayRevenueFormatted", moneyFmt.format(todayRevenue) + " đ");
        model.addAttribute("monthRevenueFormatted", moneyFmt.format(monthRevenue) + " đ");
        model.addAttribute("totalRevenueFormatted", moneyFmt.format(totalRevenue) + " đ");

        if (hasDateFilter) {
            BigDecimal filteredRevenue = nvl(invoiceService.getRevenueByDateRange(filterStart, filterEnd));
            model.addAttribute("filteredRevenue", moneyFmt.format(filteredRevenue) + " đ");
            model.addAttribute("startDateDisplay", filterStart.format(displayFmt));
            model.addAttribute("endDateDisplay", filterEnd.format(displayFmt));
        }

        model.addAttribute("hasDateFilter", hasDateFilter);
        model.addAttribute("startDate", hasDateFilter ? filterStart.toString() : "");
        model.addAttribute("endDate", hasDateFilter ? filterEnd.toString() : "");

        /* ================= CHART DATA ================= */
        Map<String, BigDecimal> revenueMap = hasDateFilter
                ? invoiceService.getRevenueByDateRangeDaily(filterStart, filterEnd)
                : invoiceService.getRevenueLast7Days();

        model.addAttribute("labels", new ArrayList<>(revenueMap.keySet()));
        model.addAttribute("values",
                revenueMap.values().stream().map(v -> v == null ? 0.0 : v.doubleValue()).toList()
        );

        model.addAttribute("monthlyLabels", Collections.emptyList());
        model.addAttribute("monthlyValues", Collections.emptyList());

        /* ================= YEARLY REVENUE ================= */
        // Lấy năm hiện tại nếu không có year parameter
        int selectedYear = (year != null) ? year : today.getYear();
        model.addAttribute("selectedYear", selectedYear);
        
        // Lấy danh sách các năm có dữ liệu (từ năm 2020 đến năm hiện tại)
        List<Integer> availableYears = new ArrayList<>();
        int startYear = 2020; // Năm bắt đầu
        for (int y = today.getYear(); y >= startYear; y--) {
            availableYears.add(y);
        }
        model.addAttribute("availableYears", availableYears);
        
        // Lấy doanh thu 12 tháng trong năm được chọn
        List<BigDecimal> yearlyRevenueList = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            BigDecimal monthRev = invoiceService.getRevenueByMonth(selectedYear, month);
            yearlyRevenueList.add(monthRev != null ? monthRev : BigDecimal.ZERO);
        }
        model.addAttribute("yearlyRevenue", yearlyRevenueList);

        /* ================= INVENTORY ================= */
        List<ProductDetail> allProductDetails = productDetailRepository.findAll();
        Map<Long, ProductDetail> pdMap = new HashMap<>();
        for (ProductDetail pd : allProductDetails) {
            if (pd != null && pd.getId() != null) pdMap.put(pd.getId(), pd);
        }

        int totalInventory = allProductDetails.stream()
                .mapToInt(p -> p.getQuantity() == null ? 0 : p.getQuantity())
                .sum();
        model.addAttribute("totalInventory", totalInventory);

        /* ================= INPUT (NHẬP VÀO) ================= */
        Map<Long, Integer> productInputMap = new HashMap<>();
        int totalInput = 0;

        try {
            String sql =
                    "SELECT id_product_detail, SUM(quantity_change) " +
                            "FROM Inventory_History " +
                            "WHERE quantity_change > 0 AND change_date BETWEEN ? AND ? " +
                            "GROUP BY id_product_detail";

            @SuppressWarnings("unchecked")
            List<Object[]> rs = entityManager.createNativeQuery(sql)
                    .setParameter(1, startDateTime)
                    .setParameter(2, endDateTime)
                    .getResultList();

            for (Object[] r : rs) {
                Long pdId = ((Number) r[0]).longValue();
                int qty = ((Number) r[1]).intValue();
                productInputMap.put(pdId, qty);
                totalInput += qty;
            }
        } catch (Exception ignored) {}

        model.addAttribute("totalInput", totalInput);
        model.addAttribute("productInputMap", productInputMap);

        /* ================= INPUT DETAIL TABLE ================= */
        // Lấy ngày nhập vào gần nhất cho mỗi sản phẩm
        Map<Long, LocalDateTime> productInputDateMap = new HashMap<>();
        try {
            String dateSql =
                    "SELECT id_product_detail, MAX(change_date) as latest_date " +
                            "FROM Inventory_History " +
                            "WHERE quantity_change > 0 AND change_date BETWEEN ? AND ? " +
                            "GROUP BY id_product_detail";

            @SuppressWarnings("unchecked")
            List<Object[]> dateResults = entityManager.createNativeQuery(dateSql)
                    .setParameter(1, startDateTime)
                    .setParameter(2, endDateTime)
                    .getResultList();

            for (Object[] r : dateResults) {
                Long pdId = ((Number) r[0]).longValue();
                java.sql.Timestamp ts = (java.sql.Timestamp) r[1];
                if (ts != null) {
                    productInputDateMap.put(pdId, ts.toLocalDateTime());
                }
            }
        } catch (Exception ignored) {}

        List<Map<String, Object>> productDetails = new ArrayList<>();
        for (ProductDetail pd : allProductDetails) {
            if (pd == null || pd.getId() == null) continue;

            int inputQty = productInputMap.getOrDefault(pd.getId(), 0);
            if (inputQty <= 0) continue;

            Map<String, Object> m = new HashMap<>();
            m.put("productCode", pd.getProduct() != null ? pd.getProduct().getCode() : "N/A");
            m.put("productName", pd.getProduct() != null ? pd.getProduct().getName() : "N/A");
            m.put("color", pd.getColor() != null ? pd.getColor().getName() : "N/A");
            m.put("size", pd.getSize() != null ? pd.getSize().getName() : "N/A");
            m.put("price", pd.getPrice() != null ? pd.getPrice() : BigDecimal.ZERO);
            m.put("currentStock", pd.getQuantity() != null ? pd.getQuantity() : 0);
            m.put("inputQuantity", inputQty);
            // Thêm ngày nhập vào gần nhất
            LocalDateTime inputDate = productInputDateMap.getOrDefault(pd.getId(), LocalDateTime.MIN);
            m.put("latestInputDate", inputDate);
            productDetails.add(m);
        }

        // Sắp xếp theo ngày mới nhất trước
        productDetails.sort((a, b) -> {
            LocalDateTime dateA = (LocalDateTime) a.getOrDefault("latestInputDate", LocalDateTime.MIN);
            LocalDateTime dateB = (LocalDateTime) b.getOrDefault("latestInputDate", LocalDateTime.MIN);
            return dateB.compareTo(dateA); // Mới nhất trước
        });
        model.addAttribute("productDetails", productDetails);

        /* ================= OUTPUT (BÁN RA) ================= */
        Map<SoldKey, SoldAcc> soldMap = new LinkedHashMap<>();
        int totalOutput = 0;

        List<InvoiceDetail> invoiceDetails = invoiceDetailRepository.findAllDeliveredWithInvoiceAndProduct();

        for (InvoiceDetail d : invoiceDetails) {
            if (d == null) continue;

            Invoice inv = d.getInvoice();
            if (inv == null) continue;

            boolean sold = (inv.getStatus() == Invoice.InvoiceStatus.delivered) || inv.isPaid();
            if (!sold) continue;

            LocalDateTime timePoint = resolveInvoiceTime(inv, d);
            if (timePoint == null) continue;

            LocalDate invoiceDate = timePoint.toLocalDate();
            if (invoiceDate.isBefore(filterStart) || invoiceDate.isAfter(filterEnd)) continue;

            ProductDetail pd = d.getProductDetail();
            if (pd == null || pd.getId() == null) continue;

            int qty = (d.getQuantity() == null) ? 0 : d.getQuantity();
            if (qty <= 0) continue;

            totalOutput += qty;

            // ====== TIỀN DÒNG HÓA ĐƠN ======
            BigDecimal unitBefore = nvl(d.getUnitPrice()); // đơn giá trước giảm trên hóa đơn
            BigDecimal grossLine = unitBefore.multiply(BigDecimal.valueOf(qty));

            // lineTotal ưu tiên (sau giảm). Nếu null => coi như không giảm.
            BigDecimal lineNet = (d.getLineTotal() != null) ? nvl(d.getLineTotal()) : grossLine;

            // đơn giá SAU GIẢM theo hóa đơn (để hiển thị)
            BigDecimal soldUnitPrice = safeDiv(lineNet, BigDecimal.valueOf(qty), 0);

            // ✅ CHỈ coi là "có KM" khi dòng hóa đơn THỰC TẾ có giảm
            // (nếu khách mua không áp KM => lineTotal = null hoặc = grossLine => không KM)
            boolean hasDiscount = (d.getLineTotal() != null) && (lineNet.compareTo(grossLine) < 0);

            // ====== KM THEO NGÀY BÁN (nhưng chỉ gắn khi hasDiscount = true) ======
            String promoKeyTmp = "__NONE__";
            String promoDisplayTmp = "Không KM";

            if (hasDiscount) {
                PromoInfo promo = findPromoAt(pd.getId(), invoiceDate);
                String name = (promo != null && promo.name() != null) ? promo.name().trim() : "";
                if (!name.isBlank()) {
                    promoKeyTmp = name;
                    promoDisplayTmp = name;
                }
            }

// ✅ chốt biến final để dùng trong lambda
            final String promoKey = promoKeyTmp;
            final String promoDisplay = promoDisplayTmp;

            SoldKey key = new SoldKey(pd.getId(), promoKey, soldUnitPrice);
            SoldAcc acc = soldMap.computeIfAbsent(key, k -> new SoldAcc(promoDisplay));
            acc.add(qty);
            // Cập nhật ngày bán gần nhất
            if (acc.latestSaleDate == null || timePoint.isAfter(acc.latestSaleDate)) {
                acc.latestSaleDate = timePoint;
            }
        }

        model.addAttribute("totalOutput", totalOutput);

        /* ================= OUTPUT DETAIL TABLE ================= */
        // Gộp các biến thể có cùng productCode, color, size
        Map<String, Map<String, Object>> groupedByVariant = new HashMap<>();
        
        for (Map.Entry<SoldKey, SoldAcc> e : soldMap.entrySet()) {
            SoldKey k = e.getKey();
            SoldAcc acc = e.getValue();

            ProductDetail pd = pdMap.get(k.pdId);
            if (pd == null || pd.getProduct() == null) continue;

            String productCode = pd.getProduct().getCode();
            String productName = pd.getProduct().getName();
            String color = pd.getColor() != null ? pd.getColor().getName() : "N/A";
            String size = pd.getSize() != null ? pd.getSize().getName() : "N/A";
            
            // Tạo key để gộp: productCode + color + size
            String variantKey = productCode + "|" + color + "|" + size;
            
            // Lấy hoặc tạo entry cho variant này
            Map<String, Object> m = groupedByVariant.computeIfAbsent(variantKey, key -> {
                Map<String, Object> newMap = new HashMap<>();
                newMap.put("productCode", productCode);
                newMap.put("productName", productName);
                newMap.put("color", color);
                newMap.put("size", size);
                newMap.put("currentStock", pd.getQuantity() != null ? pd.getQuantity() : 0);
                newMap.put("outputQuantity", 0);
                newMap.put("soldUnitPrice", BigDecimal.ZERO);
                newMap.put("promoCode", "");
                newMap.put("latestSaleDate", LocalDateTime.MIN);
                return newMap;
            });
            
            // Tổng hợp số lượng bán ra
            int currentOutputQty = ((Number) m.getOrDefault("outputQuantity", 0)).intValue();
            m.put("outputQuantity", currentOutputQty + acc.qty);
            
            // Lấy ngày bán mới nhất
            LocalDateTime saleDate = acc.latestSaleDate != null ? acc.latestSaleDate : LocalDateTime.MIN;
            LocalDateTime currentLatestDate = (LocalDateTime) m.getOrDefault("latestSaleDate", LocalDateTime.MIN);
            if (saleDate.isAfter(currentLatestDate)) {
                m.put("latestSaleDate", saleDate);
            }
        }
        
        List<Map<String, Object>> productOutputDetails = new ArrayList<>(groupedByVariant.values());

        // Sắp xếp theo ngày mới nhất trước
        productOutputDetails.sort((a, b) -> {
            LocalDateTime dateA = (LocalDateTime) a.getOrDefault("latestSaleDate", LocalDateTime.MIN);
            LocalDateTime dateB = (LocalDateTime) b.getOrDefault("latestSaleDate", LocalDateTime.MIN);
            return dateB.compareTo(dateA); // Mới nhất trước
        });
        model.addAttribute("productOutputDetails", productOutputDetails);

        return "admin/statistics";
    }

    /* ================= helpers ================= */

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal safeDiv(BigDecimal a, BigDecimal b, int scale) {
        if (a == null || b == null || b.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return a.divide(b, scale, RoundingMode.HALF_UP);
    }

    private LocalDateTime resolveInvoiceTime(Invoice inv, InvoiceDetail d) {
        try { if (inv.getTransactionDate() != null) return inv.getTransactionDate(); } catch (Exception ignored) {}
        try { if (d.getCreateDate() != null) return d.getCreateDate(); } catch (Exception ignored) {}
        try { if (inv.getDeliveryDate() != null) return inv.getDeliveryDate().atStartOfDay(); } catch (Exception ignored) {}
        try {
            if (inv.getPayments() != null && !inv.getPayments().isEmpty()
                    && inv.getPayments().get(0) != null
                    && inv.getPayments().get(0).getCreatedAt() != null) {
                return inv.getPayments().get(0).getCreatedAt();
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Lấy KM theo NGÀY bán (LocalDate). Không lọc status để giữ lịch sử.
     * Sau ngày end_date => không match => sẽ rơi về "__NONE__" (tạo dòng Không KM).
     */
    private PromoInfo findPromoAt(Long productDetailId, LocalDate saleDate) {
        if (productDetailId == null || saleDate == null) return null;

        try {
            String sql = """
                SELECT TOP 1
                       p.promotion_name,
                       p.promotion_type,
                       p.discount_value,
                       p.start_date,
                       p.end_date
                FROM Promotion_Detail pd
                JOIN Promotion p ON p.promotion_id = pd.id_promotion
                WHERE pd.id_product_detail = :pdId
                  AND (p.start_date IS NULL OR CONVERT(date, p.start_date) <= :d)
                  AND (p.end_date   IS NULL OR CONVERT(date, p.end_date)   >= :d)
                ORDER BY
                  CASE WHEN p.start_date IS NULL THEN 0 ELSE 1 END DESC,
                  p.start_date DESC,
                  p.end_date ASC
            """;

            Object[] row = (Object[]) entityManager.createNativeQuery(sql)
                    .setParameter("pdId", productDetailId)
                    .setParameter("d", saleDate)
                    .getSingleResult();

            String promoName = row[0] != null ? row[0].toString() : null;

            String promoTypeStr = row[1] != null ? row[1].toString() : null;
            Promotion.PromotionType type = null;
            try { if (promoTypeStr != null) type = Promotion.PromotionType.valueOf(promoTypeStr); }
            catch (Exception ignored) {}

            BigDecimal discountValue = null;
            try {
                discountValue = (row[2] instanceof BigDecimal) ? (BigDecimal) row[2]
                        : (row[2] != null ? new BigDecimal(row[2].toString()) : null);
            } catch (Exception ignored) {}

            return new PromoInfo(promoName, type, discountValue);

        } catch (Exception e) {
            return null;
        }
    }

    private record PromoInfo(
            String name,
            Promotion.PromotionType typeEnum,
            BigDecimal discountValue
    ) {}

    /** Key để tách: cùng SP nhưng khác KM (NONE vs promo) và khác đơn giá sau giảm */
    private static class SoldKey {
        final Long pdId;
        final String promoCodeKey;      // "__NONE__" hoặc mã/tên KM
        final BigDecimal soldUnitPrice; // giá sau giảm

        SoldKey(Long pdId, String promoCodeKey, BigDecimal soldUnitPrice) {
            this.pdId = pdId;
            this.promoCodeKey = promoCodeKey == null ? "" : promoCodeKey;
            this.soldUnitPrice = soldUnitPrice == null ? BigDecimal.ZERO : soldUnitPrice;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SoldKey k)) return false;
            return Objects.equals(pdId, k.pdId)
                    && Objects.equals(promoCodeKey, k.promoCodeKey)
                    && this.soldUnitPrice.compareTo(k.soldUnitPrice) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(pdId, promoCodeKey, soldUnitPrice.stripTrailingZeros());
        }
    }

    private static class SoldAcc {
        int qty = 0;
        final String promoCode; // text hiển thị
        LocalDateTime latestSaleDate = null; // Ngày bán gần nhất

        SoldAcc(String promoCode) {
            this.promoCode = promoCode;
        }

        void add(int q) {
            this.qty += q;
        }
    }

    // API endpoint để lấy doanh thu theo năm (AJAX)
    @GetMapping("/api/admin/yearly-revenue")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getYearlyRevenue(@RequestParam(required = false) Integer year) {
        Map<String, Object> response = new HashMap<>();
        
        try {
            LocalDate today = LocalDate.now();
            int selectedYear = (year != null) ? year : today.getYear();
            
            // Lấy doanh thu 12 tháng trong năm được chọn
            List<BigDecimal> yearlyRevenueList = new ArrayList<>();
            for (int month = 1; month <= 12; month++) {
                BigDecimal monthRev = invoiceService.getRevenueByMonth(selectedYear, month);
                yearlyRevenueList.add(monthRev != null ? monthRev : BigDecimal.ZERO);
            }
            
            // Chuyển BigDecimal sang double để JSON serialize
            List<Double> revenueValues = yearlyRevenueList.stream()
                    .map(bd -> bd != null ? bd.doubleValue() : 0.0)
                    .collect(java.util.stream.Collectors.toList());
            
            response.put("success", true);
            response.put("year", selectedYear);
            response.put("revenue", revenueValues);
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }
}
