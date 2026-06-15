package com.example.datn_meta.Service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.example.datn_meta.dto.PosCheckoutRequest;
import com.example.datn_meta.dto.PosCheckoutResponse;
import com.example.datn_meta.dto.PosCustomerDto;
import com.example.datn_meta.dto.PosProductDto;
import com.example.datn_meta.dto.PosVoucherDto;
import com.example.datn_meta.inventory.InventoryService;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class PosService {

    public static final String SHOP_NAME = "THỜI TRANG NAM CAO CẤP META";
    public static final String SHOP_ADDRESS = "13 Trịnh Văn Bô, Nam Từ Liêm, Hà Nội";
    public static final String SHOP_PHONE = "0865919826";
    public static final String SHOP_EMAIL = "meta.shop.officia@gmail.com";
    public static final BigDecimal DEFAULT_SHIP_FEE = BigDecimal.valueOf(35_000L);

    private static final String DEFAULT_CUSTOMER_NAME = "Khách lẻ";
    private static final Pattern PERCENT_PATTERN = Pattern.compile("(\\d+(?:[\\.,]\\d+)?)\\s*%");

    private final JdbcTemplate jdbcTemplate;
    private final VNPayService vnpayService;
    private final InventoryService inventoryService;
    private final EmailService emailService;
    // DISABLED: invoice_drafts table not exists
    // private final InvoiceDraftRepository draftRepository;
    // private final ObjectMapper objectMapper;

    private static final RowMapper<PosProductDto> PRODUCT_ROW_MAPPER = (rs, rowNum) -> new PosProductDto(
            rs.getLong("id_product_detail"),
            rs.getLong("product_id"),
            rs.getString("products_code"),
            rs.getString("products_name"),
            rs.getString("brand_name"),
            rs.getString("category_name"),
            rs.getString("type_name"),
            rs.getString("color_name"),
            normalizeSize(rs.getString("size_name")),
            rs.getString("url_name"),
            rs.getBigDecimal("price"),
            rs.getInt("quantity")
    );
    private static String normalizeSize(String sizeName) {
        if (!StringUtils.hasText(sizeName)) {
            return "Freesize";
        }
        String trimmed = sizeName.trim();
        return trimmed.isEmpty() ? "Freesize" : trimmed;
    }

    private static final RowMapper<PosCustomerDto> CUSTOMER_ROW_MAPPER = (rs, rowNum) -> {
        Long customerId = rs.getObject("customer_id") != null ? rs.getLong("customer_id") : null;
        String customerCode = rs.getString("customer_code");
        String customerName = rs.getString("customer_name");
        String phoneNumber = rs.getString("phone_number");
        String email = rs.getString("email");
        String fullAddress = rs.getString("full_address");
        String status = rs.getString("status");

        System.err.println("[CUSTOMER_MAPPER] Row " + rowNum +
                ": id=" + customerId +
                ", code=" + customerCode +
                ", name=" + customerName +
                ", phone=" + phoneNumber +
                ", email=" + email +
                ", address=" + fullAddress +
                ", status=" + status);

        return new PosCustomerDto(
                customerId,
                customerCode,
                customerName,
                phoneNumber,
                email,
                fullAddress,
                status
        );
    };

    public List<PosProductDto> searchProducts(String keyword) {
        StringBuilder sql = new StringBuilder();

        // Lấy TẤT CẢ sản phẩm active (không giới hạn số lượng)
        sql.append("SELECT pd.id_product_detail, pd.quantity, pd.price, ")
                .append("       p.id_Product AS product_id, p.products_code, p.products_name, ")
                .append("       b.brand_name, c.category_name, t.type_name, ")
                .append("       col.color_name, s.size_name, img.url_name ")
                .append("FROM Products_Detail pd ")
                .append("JOIN Products p   ON pd.id_product = p.id_Product ")
                .append("JOIN Brand b      ON p.id_brand = b.id_brand ")
                .append("JOIN Category c   ON p.id_category = c.id_category ")
                .append("JOIN Type t       ON p.id_type = t.id_type ")
                .append("JOIN Color col    ON pd.id_color = col.id_color ")
                .append("JOIN Size s       ON pd.id_size = s.id_size ")
                .append("LEFT JOIN Images img ON pd.id_images = img.id_images ")
                .append("WHERE p.status = 'active' AND pd.status = 'active'");

        List<Object> params = new ArrayList<>();
        if (StringUtils.hasText(keyword)) {
            sql.append(" AND (p.products_name LIKE ? OR p.products_code LIKE ? OR b.brand_name LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY pd.id_product_detail DESC");
        return jdbcTemplate.query(sql.toString(), PRODUCT_ROW_MAPPER, params.toArray());
    }

    public List<PosCustomerDto> searchCustomers(String keyword) {
        String sql;
        List<PosCustomerDto> result;

        if (!StringUtils.hasText(keyword)) {
            // Không có keyword: lấy Users có số điện thoại
            // Chỉ lấy khách thật: loại admin / staff bằng ROLE + bằng tên/email
            log.info("Getting all users with phone number (exclude admin/staff)");

            sql = "SELECT TOP 100 " +
                    "NULL AS customer_id, " +
                    "'USR' + CAST(user_id AS NVARCHAR(20)) AS customer_code, " +
                    "full_name AS customer_name, " +
                    "phone_number, " +
                    "email, " +
                    "'active' AS status, " +
                    "COALESCE(address, '') AS full_address " +
                    "FROM Users " +
                    "WHERE phone_number IS NOT NULL AND phone_number <> '' " +
                    // 👉 KHÁCH THẬT: loại bỏ role admin/staff
                    "AND (role IS NULL OR LOWER(role) NOT IN ('admin','staff','role_admin','role_staff')) " +
                    "AND full_name != N'Khách lẻ' " +
                    // 👉 BỎ CÁC ĐIỀU KIỆN NÀY NẾU SAU NÀY MUỐN CHO PHÉP ADMIN/STAFF XUẤT HIỆN TRONG KẾT QUẢ
                    "AND LOWER(full_name) NOT LIKE N'%admin%' " +
                    "AND LOWER(full_name) NOT LIKE N'%staff%' " +
                    "AND (email IS NULL OR (LOWER(email) NOT LIKE '%admin%' AND LOWER(email) NOT LIKE '%staff%')) " +
                    "ORDER BY user_id DESC";

            result = jdbcTemplate.query(sql, CUSTOMER_ROW_MAPPER);
        } else {
            // 👉 CHỈ TÌM THEO SỐ ĐIỆN THOẠI
            String likePhone = "%" + keyword.trim() + "%";

            // Có keyword: ưu tiên tìm trong Customers trước
            log.info("Searching customers with phone keyword: {}", keyword);

            sql = "SELECT TOP 50 " +
                    "c.customer_id, " +
                    "c.customer_code, " +
                    "c.customer_name, " +
                    "c.phone_number, " +
                    "c.email, " +
                    "c.status, " +
                    // ==== ĐỊA CHỈ ĐẦY ĐỦ (ĐANG COMMENT LẠI CÔNG THỨC GHÉP) ====
                    // \"COALESCE(\" +
                    // \"  NULLIF(TRIM(CONCAT_WS(', ', \" +
                    // \"    NULLIF(LTRIM(RTRIM(a.street)), ''), \" +
                    // \"    NULLIF(LTRIM(RTRIM(a.ward)), ''), \" +
                    // \"    NULLIF(LTRIM(RTRIM(a.district)), ''), \" +
                    // \"    NULLIF(LTRIM(RTRIM(a.city)), '')\" +
                    // \"  )), ''), c.note, '') AS full_address \" +
                    // ==== TẠM THỜI: DÙNG NOTE LÀM ĐỊA CHỈ ====
                    "COALESCE(c.note, '') AS full_address " +
                    "FROM Customers c " +
                    "LEFT JOIN Addresses a ON c.customer_id = a.customer_id AND a.is_default = 1 " +
                    "WHERE c.phone_number LIKE ? " +           // 👈 chỉ sđt
                    "AND c.customer_name != N'Khách lẻ' " +
                    // 👉 LOẠI TRỪ admin / staff THEO TÊN, EMAIL, CODE (KHÔNG PHÂN BIỆT HOA THƯỜNG)
                    "AND LOWER(c.customer_name) NOT LIKE N'%admin%' " +
                    "AND LOWER(c.customer_name) NOT LIKE N'%staff%' " +
                    "AND (c.email IS NULL OR (LOWER(c.email) NOT LIKE '%admin%' AND LOWER(c.email) NOT LIKE '%staff%')) " +
                    "AND LOWER(c.customer_code) NOT LIKE '%admin%' " +
                    "AND LOWER(c.customer_code) NOT LIKE '%staff%' " +
                    "ORDER BY c.status DESC, c.customer_id DESC";

            result = jdbcTemplate.query(sql, CUSTOMER_ROW_MAPPER, likePhone);

            // Fallback: nếu không có trong Customers thì tìm qua Users
            if (result.isEmpty()) {
                log.info("No customers found, searching Users table with phone keyword: {} (exclude admin/staff)", keyword);

                sql = "SELECT TOP 50 " +
                        "NULL AS customer_id, " +
                        "'USR' + CAST(user_id AS NVARCHAR(20)) AS customer_code, " +
                        "full_name AS customer_name, " +
                        "phone_number, " +
                        "email, " +
                        "'active' AS status, " +
                        "COALESCE(address, '') AS full_address " +
                        "FROM Users " +
                        "WHERE phone_number LIKE ? " +          // 👈 chỉ sđt
                        // 👉 LOẠI TRỪ ADMIN/STAFF THEO ROLE
                        "AND (role IS NULL OR LOWER(role) NOT IN ('admin','staff','role_admin','role_staff')) " +
                        "AND full_name != N'Khách lẻ' " +
                        // 👉 BỎ CÁC ĐIỀU KIỆN NÀY NẾU MUỐN TÌM CẢ ADMIN/STAFF
                        "AND LOWER(full_name) NOT LIKE N'%admin%' " +
                        "AND LOWER(full_name) NOT LIKE N'%staff%' " +
                        "AND (email IS NULL OR (LOWER(email) NOT LIKE '%admin%' AND LOWER(email) NOT LIKE '%staff%')) " +
                        "ORDER BY user_id DESC";

                result = jdbcTemplate.query(sql, CUSTOMER_ROW_MAPPER, likePhone);
            }
        }

        log.info("Found {} customers", result.size());
        return result;
    }

    public List<PosVoucherDto> listActiveVouchers(BigDecimal totalAmount) {
        // Lấy tất cả voucher active, không phải freeship
        // Nới lỏng điều kiện ngày tháng: chỉ kiểm tra end_date >= hôm nay (cho phép voucher chưa bắt đầu)
        String sql = "SELECT voucher_id, voucher_code, voucher_name, voucher_type, discount_value, max_value, min_value, start_date, end_date, description " +
                "FROM Vouchers " +
                "WHERE status = 'active' " +
                "AND voucher_type != 'freeship' " +
                "AND (voucher_type = 'percentage' OR voucher_type = 'fixed_amount') " +
                "AND (end_date IS NULL OR end_date >= CAST(GETDATE() AS DATE)) " +
                "ORDER BY end_date ASC, voucher_name";
        List<VoucherMeta> vouchers = jdbcTemplate.query(sql, (rs, rowNum) -> readVoucher(rs));
        List<PosVoucherDto> result = new ArrayList<>();
        for (VoucherMeta voucher : vouchers) {
            // Lọc voucher theo điều kiện tối thiểu của đơn hàng
            // Nếu có totalAmount và voucher có minOrder, chỉ hiển thị voucher khi đơn hàng đạt điều kiện
            if (totalAmount != null && totalAmount.signum() > 0) {
                if (voucher.minOrder() != null && totalAmount.compareTo(voucher.minOrder()) < 0) {
                    // Bỏ qua voucher này vì đơn hàng chưa đạt điều kiện tối thiểu
                    continue;
                }
            }
            // Bỏ qua filter hasConfiguredDiscount() để hiển thị tất cả voucher
            // Vì readVoucher() đã xử lý logic tính toán discount từ nhiều nguồn
            result.add(toVoucherDto(voucher));
        }
        log.info("Loaded {} vouchers for POS (filtered from {} total, totalAmount={})", result.size(), vouchers.size(), totalAmount);
        return result;
    }

    public Map<String, Object> validateVoucher(Long voucherId, BigDecimal totalAmount) {
        Map<String, Object> result = new HashMap<>();

        try {
            if (voucherId == null) {
                result.put("valid", false);
                result.put("message", "Voucher ID không được để trống");
                return result;
            }

            if (totalAmount == null || totalAmount.signum() <= 0) {
                result.put("valid", false);
                result.put("message", "Tổng tiền đơn hàng không hợp lệ");
                return result;
            }

            VoucherSelection voucher = applyVoucher(voucherId, totalAmount);
            if (voucher == null) {
                // Check if it's because of minimum order value
                String sql = "SELECT voucher_id, voucher_code, voucher_name, voucher_type, discount_value, max_value, min_value, start_date, end_date, description " +
                        "FROM Vouchers WHERE voucher_id = ? AND status = 'active' " +
                        "AND (start_date IS NULL OR start_date <= CAST(GETDATE() AS DATE)) " +
                        "AND (end_date IS NULL OR end_date >= CAST(GETDATE() AS DATE))";
                List<VoucherMeta> vouchers = jdbcTemplate.query(sql, (rs, rowNum) -> readVoucher(rs), voucherId);

                if (!vouchers.isEmpty()) {
                    VoucherMeta voucherMeta = vouchers.get(0);
                    if (voucherMeta.minOrder() != null && totalAmount.compareTo(voucherMeta.minOrder()) < 0) {
                        result.put("valid", false);
                        result.put("message", "Đơn hàng chưa đạt giá trị tối thiểu của voucher: " + voucherMeta.minOrder());
                        result.put("minOrderRequired", voucherMeta.minOrder());
                        result.put("currentAmount", totalAmount);
                        return result;
                    }
                }

                result.put("valid", false);
                result.put("message", "Voucher không thể áp dụng");
                return result;
            }

            result.put("valid", true);
            result.put("discount", voucher.discount());
            result.put("voucherName", voucher.voucher().name());
            result.put("message", "Voucher hợp lệ");

        } catch (IllegalArgumentException e) {
            result.put("valid", false);
            result.put("message", e.getMessage());
        } catch (Exception e) {
            result.put("valid", false);
            result.put("message", "Lỗi khi kiểm tra voucher");
        }

        return result;
    }

    @Transactional
    public PosCheckoutResponse checkout(PosCheckoutRequest request) {
        List<PosCheckoutRequest.Item> items = request.getItems();
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Giỏ hàng trống");
        }

        List<SaleLine> saleLines = new ArrayList<>();
        BigDecimal lineTotal = BigDecimal.ZERO;
        for (PosCheckoutRequest.Item item : items) {
            ProductSnapshot snapshot = loadProductSnapshot(item.getProductDetailId());
            if (snapshot == null) {
                throw new IllegalArgumentException("Không tìm thấy sản phẩm với mã chi tiết " + item.getProductDetailId());
            }
            if (snapshot.quantity() < item.getQuantity()) {
                throw new IllegalArgumentException("Sản phẩm " + snapshot.name() + " chỉ còn " + snapshot.quantity() + " sản phẩm trong kho");
            }
            // Áp dụng promotion nếu có
            BigDecimal basePrice = snapshot.price();
            Map<String, Object> promotionInfo = getPromotionInfo(item.getProductDetailId());
            BigDecimal unitPrice = basePrice;

            if (promotionInfo != null) {
                String promoType = (String) promotionInfo.get("type");
                BigDecimal promoValue = (BigDecimal) promotionInfo.get("value");

                // Áp dụng promotion cho percentage và fixed_amount
                if ("percentage".equalsIgnoreCase(promoType) || "fixed_amount".equalsIgnoreCase(promoType)) {
                    unitPrice = computeDiscountedPrice(basePrice, promoType, promoValue);
                }
                // buy_x_get_y không thay đổi giá, chỉ tặng thêm sản phẩm (xử lý ở Invoice_Detail)
            }

            // Ưu tiên giá từ request (nếu đã được tính toán ở frontend)
            if (item.getUnitPrice() != null) {
                unitPrice = item.getUnitPrice();
            }

            BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            lineTotal = lineTotal.add(lineAmount).setScale(2, RoundingMode.HALF_UP);
            saleLines.add(new SaleLine(snapshot, item.getQuantity(), unitPrice, lineAmount, promotionInfo));
        }

        // Đảm bảo lineTotal được làm tròn đúng
        lineTotal = lineTotal.setScale(2, RoundingMode.HALF_UP);

        VoucherSelection voucher = applyVoucher(request.getVoucherId(), lineTotal);
        BigDecimal voucherDiscount = voucher != null ? voucher.discount() : BigDecimal.ZERO;
        voucherDiscount = voucherDiscount.setScale(2, RoundingMode.HALF_UP);

        BigDecimal shippingFee = request.isDelivery() ? DEFAULT_SHIP_FEE : BigDecimal.ZERO;
        shippingFee = shippingFee.setScale(2, RoundingMode.HALF_UP);

        BigDecimal totalAmount = lineTotal.subtract(voucherDiscount).add(shippingFee)
                .setScale(2, RoundingMode.HALF_UP);
        if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
            totalAmount = BigDecimal.ZERO;
        }

        // Validate giá trị không vượt quá DECIMAL(10,2) - tối đa 99,999,999.99
        BigDecimal maxDecimalValue = new BigDecimal("99999999.99");
        java.text.DecimalFormat df = new java.text.DecimalFormat("#,###");

        if (lineTotal.compareTo(maxDecimalValue) > 0) {
            String formattedAmount = df.format(lineTotal.longValue());
            throw new IllegalArgumentException(
                    "Tổng tiền sản phẩm (" + formattedAmount + " ₫) vượt quá giới hạn cho phép (99,999,999 ₫). " +
                            "Vui lòng kiểm tra số lượng sản phẩm. Giá trị hiện tại quá lớn và không hợp lệ."
            );
        }
        if (totalAmount.compareTo(maxDecimalValue) > 0) {
            String formattedAmount = df.format(totalAmount.longValue());
            throw new IllegalArgumentException(
                    "Tổng tiền thanh toán (" + formattedAmount + " ₫) vượt quá giới hạn cho phép (99,999,999 ₫). " +
                            "Vui lòng kiểm tra lại đơn hàng."
            );
        }
        if (shippingFee.compareTo(maxDecimalValue) > 0) {
            String formattedAmount = df.format(shippingFee.longValue());
            throw new IllegalArgumentException(
                    "Phí vận chuyển (" + formattedAmount + " ₫) vượt quá giới hạn cho phép (99,999,999 ₫)."
            );
        }

        BigDecimal amountReceived = defaultZero(request.getAmountReceived());
        if (amountReceived.compareTo(BigDecimal.ZERO) < 0) {
            amountReceived = BigDecimal.ZERO;
        }
        BigDecimal changeAmount = amountReceived.subtract(totalAmount);
        if (changeAmount.compareTo(BigDecimal.ZERO) < 0) {
            changeAmount = BigDecimal.ZERO;
        }

        Long cashierId = request.getCashierId() != null ? request.getCashierId() : 1L;
        Long customerId = ensureCustomer(request);

        LocalDateTime createdAt = LocalDateTime.now();
        String invoiceCode = generateInvoiceCode();

        // Ưu tiên lấy thông tin từ object newCustomer nếu có
        String recipientName;
        String recipientPhone;
        String recipientEmail;
        String recipientAddress;

        if (request.getNewCustomer() != null) {
            recipientName = firstNonBlank(
                    request.getRecipientName(),
                    request.getNewCustomer().getName(),
                    DEFAULT_CUSTOMER_NAME
            );

            // ONLINE -> fallback SHOP_PHONE, POS -> "Khách lẻ"
            recipientPhone = firstNonBlank(
                    request.getRecipientPhone(),
                    request.getNewCustomer().getPhone(),
                    request.isDelivery() ? SHOP_PHONE : "Khách lẻ"
            );

            recipientEmail = firstNonBlank(
                    request.getRecipientEmail(),
                    request.getNewCustomer().getEmail()
            );

            // ONLINE -> fallback SHOP_ADDRESS, POS -> "Tại Quầy"
            recipientAddress = firstNonBlank(
                    request.getRecipientAddress(),
                    request.getNewCustomer().getAddress(),
                    request.isDelivery() ? SHOP_ADDRESS : "Tại Quầy"
            );

        } else {
            // Fallback về các field riêng lẻ (backward compatibility)
            recipientName = firstNonBlank(
                    request.getRecipientName(),
                    request.getNewCustomerName(),
                    DEFAULT_CUSTOMER_NAME
            );

            recipientPhone = firstNonBlank(
                    request.getRecipientPhone(),
                    request.getNewCustomerPhone(),
                    request.isDelivery() ? SHOP_PHONE : "Khách Lẻ"
            );

            recipientEmail = firstNonBlank(
                    request.getRecipientEmail(),
                    request.getNewCustomerEmail()
            );

            recipientAddress = firstNonBlank(
                    request.getRecipientAddress(),
                    request.getNewCustomerAddress(),
                    request.isDelivery() ? SHOP_ADDRESS : "Tại Quầy"
            );
        }

        // Giữ nguyên fallback cũ, nhưng CHỈ dùng cho đơn online
        if (!StringUtils.hasText(recipientPhone) && request.isDelivery()) {
            recipientPhone = SHOP_PHONE;
        }

        Long voucherId = voucher != null ? voucher.voucher().id() : null;

        Long invoiceId = insertInvoice(cashierId, customerId, voucherId, invoiceCode, totalAmount, lineTotal,
                shippingFee, recipientName, recipientPhone, recipientEmail, recipientAddress, request.getNote(),
                request.isDelivery(), createdAt);

        // ✅ Đơn offline (POS): Set status = confirmed NGAY để trigger tự động trừ kho khi insert Invoice_Detail
        // Đơn online: giữ status = pending, đợi admin xác nhận
        if (!request.isDelivery()) {
            // Đơn offline - set confirmed ngay để trigger trừ kho
            int updated = jdbcTemplate.update(
                    "UPDATE Invoice SET status = 'confirmed' WHERE id_invoice = ?",
                    invoiceId
            );
            log.info("✅ Đã set invoice {} (POS offline) status = confirmed trước khi insert Invoice_Detail (updated rows: {})", invoiceId, updated);

            // Verify status đã được set
            String verifyStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM Invoice WHERE id_invoice = ?",
                    String.class,
                    invoiceId
            );
            log.info("🔍 Verified invoice {} status = {}", invoiceId, verifyStatus);
        }

        for (SaleLine line : saleLines) {
            // Tính actualQuantity (bao gồm cả số lượng tặng cho buy_x_get_y) TRƯỚC khi kiểm tra và trừ kho
            int actualQuantity = line.quantity();
            if (line.promotionInfo() != null && "buy_x_get_y".equalsIgnoreCase((String) line.promotionInfo().get("type"))) {
                Object valueObj = line.promotionInfo().get("value");
                Object descObj = line.promotionInfo().get("description");

                if (valueObj != null) {
                    int buyX = ((BigDecimal) valueObj).intValue();
                    int getY = extractYFromDescription(descObj != null ? descObj.toString() : "Tặng 1");

                    // Tính số lượng được tặng: (quantity / buyX) * getY
                    int times = line.quantity() / buyX; // Số lần được tặng
                    int freeQuantity = times * getY; // Tổng số lượng được tặng
                    actualQuantity = line.quantity() + freeQuantity;

                    log.info("🎁 Promotion buy_x_get_y: buy={}, buyX={}, getY={}, times={}, free={}, actual={}",
                            line.quantity(), buyX, getY, times, freeQuantity, actualQuantity);
                }
            }

            // Log trước khi insert
            log.info("📦 Inserting Invoice_Detail: invoiceId={}, productDetailId={}, quantity={}, actualQuantity={}",
                    invoiceId, line.snapshot().id(), line.quantity(), actualQuantity);

            // Kiểm tra số lượng trước khi insert (với actualQuantity bao gồm cả số lượng tặng)
            Integer currentQty = jdbcTemplate.queryForObject(
                    "SELECT quantity FROM Products_Detail WHERE id_product_detail = ?",
                    Integer.class,
                    line.snapshot().id()
            );
            log.info("📦 Current stock before insert: productDetailId={}, quantity={}", line.snapshot().id(), currentQty);

            // Kiểm tra tồn kho với actualQuantity (bao gồm cả số lượng tặng)
            if (currentQty < actualQuantity) {
                throw new IllegalStateException("Không đủ hàng cho sản phẩm " + line.snapshot().id() +
                        ". Cần: " + actualQuantity + " (mua: " + line.quantity() + " + tặng: " + (actualQuantity - line.quantity()) + "), Có: " + currentQty);
            }

            insertInvoiceDetail(invoiceId, line);

            // Kiểm tra số lượng sau khi insert (để verify trigger đã chạy)
            Integer newQty = jdbcTemplate.queryForObject(
                    "SELECT quantity FROM Products_Detail WHERE id_product_detail = ?",
                    Integer.class,
                    line.snapshot().id()
            );
            log.info("📦 Stock after insert: productDetailId={}, quantity={} (expected: {})",
                    line.snapshot().id(), newQty, currentQty - actualQuantity);

            // ✅ FALLBACK: Nếu trigger không trừ kho (đơn offline), trừ thủ công
            // SỬ DỤNG actualQuantity (bao gồm cả số lượng tặng) thay vì line.quantity()
            if (!request.isDelivery() && newQty != null && currentQty != null) {
                int expectedQty = currentQty - actualQuantity;
                if (newQty != expectedQty) {
                    log.error("❌ TRIGGER KHÔNG TRỪ KHO! Expected: {}, Actual: {}. Đang trừ thủ công với actualQuantity={} (buy={}, free={})...",
                            expectedQty, newQty, actualQuantity, line.quantity(), actualQuantity - line.quantity());

                    // Trừ kho thủ công như fallback - SỬ DỤNG actualQuantity
                    int updated = jdbcTemplate.update(
                            "UPDATE Products_Detail SET quantity = quantity - ? WHERE id_product_detail = ? AND quantity >= ?",
                            actualQuantity, // Sử dụng actualQuantity thay vì line.quantity()
                            line.snapshot().id(),
                            actualQuantity
                    );

                    if (updated > 0) {
                        Integer finalQty = jdbcTemplate.queryForObject(
                                "SELECT quantity FROM Products_Detail WHERE id_product_detail = ?",
                                Integer.class,
                                line.snapshot().id()
                        );
                        log.info("✅ Đã trừ kho thủ công: productDetailId={}, quantity={}", line.snapshot().id(), finalQty);
                    } else {
                        log.error("❌ KHÔNG THỂ TRỪ KHO THỦ CÔNG! Có thể không đủ hàng.");
                    }
                } else {
                    log.info("✅ Trigger đã trừ kho thành công!");
                }
            }
        }

        // Handle payment - Lưu vào bảng Payments với note chứa thông tin chi tiết
        String paymentNote = request.getNote();
        insertPayment(invoiceId, totalAmount, request.getPaymentMethod(), paymentNote);

        PosCheckoutResponse response = new PosCheckoutResponse();
        response.setInvoiceId(invoiceId);
        response.setInvoiceCode(invoiceCode);
        response.setCreatedAt(createdAt);
        response.setLineTotal(lineTotal);
        response.setVoucherDiscount(voucherDiscount);
        response.setShippingFee(shippingFee);
        response.setTotalAmount(totalAmount);
        response.setAmountReceived(amountReceived);
        response.setChangeAmount(changeAmount);
        response.setPaymentMethod(defaultPaymentMethod(request.getPaymentMethod()));
        if (voucher != null) {
            response.setVoucherId(voucher.voucher().id());
            response.setVoucherCode(voucher.voucher().code());
            response.setVoucherName(voucher.voucher().name());
        }
        response.setRecipientName(recipientName);
        response.setRecipientPhone(recipientPhone);
        response.setRecipientEmail(recipientEmail);
        response.setRecipientAddress(recipientAddress);
        response.setDelivery(request.isDelivery());
        response.setItems(toResponseItems(saleLines));

        // Handle QR code generation for bank_transfer
        String rawPaymentMethod = request.getPaymentMethod() != null ? request.getPaymentMethod().toLowerCase() : "cash";

        if ("bank_transfer".equals(rawPaymentMethod)) {
            // Payment by bank transfer - generate QR for full amount
            try {
                String qrCodeUrl = vnpayService.generateVietQR(
                        totalAmount.longValue(),
                        "Thanh toan hoa don " + invoiceCode
                );
                response.setQrCodeUrl(qrCodeUrl);
                response.setRequiresPayment(true);
            } catch (Exception e) {
                log.error("Failed to generate QR code for bank_transfer: {}", e.getMessage(), e);
                response.setRequiresPayment(false);
            }
        } else {
            response.setRequiresPayment(false);
        }

        // Mark draft as completed if this checkout was from a draft
        // DISABLED: invoice_drafts table not exists in database
        /*
        if (request.getDraftId() != null && !request.getDraftId().trim().isEmpty()) {
            if ("bank_transfer".equals(rawPaymentMethod)) {
                markDraftPendingPayment(request.getDraftId(), invoiceId, invoiceCode);
            } else {
                markDraftCompleted(request.getDraftId());
            }
        } else if ("bank_transfer".equals(rawPaymentMethod)) {
            createPendingPaymentDraft(invoiceId, invoiceCode, totalAmount, recipientName);
        }
        */

        return response;
    }




    public String buildBankQrBase64(Long invoiceId) {
        String sql = "SELECT total_amount, invoice_code FROM Invoice WHERE id_invoice = ?";
        return jdbcTemplate.query(sql, rs -> {
            if (!rs.next()) {
                throw new IllegalArgumentException("Không tìm thấy hóa đơn");
            }
            BigDecimal totalAmount = rs.getBigDecimal("total_amount");
            String invoiceCode = rs.getString("invoice_code");
            String content = String.format(Locale.ROOT,
                    "STK: 123456789 - MB Bank - %s | Thanh toán hóa đơn %s | Số tiền: %s",
                    SHOP_NAME,
                    invoiceCode,
                    totalAmount.toPlainString());
            return generateQr(content);
        }, invoiceId);
    }

    private List<PosCheckoutResponse.Item> toResponseItems(List<SaleLine> saleLines) {
        List<PosCheckoutResponse.Item> items = new ArrayList<>();
        for (SaleLine line : saleLines) {
            ProductSnapshot snapshot = line.snapshot();
            items.add(new PosCheckoutResponse.Item(
                    snapshot.id(),
                    snapshot.name(),
                    snapshot.color(),
                    snapshot.size(),
                    line.quantity(),
                    line.unitPrice(),
                    line.lineTotal()
            ));
        }
        return items;
    }

    private ProductSnapshot loadProductSnapshot(Long productDetailId) {
        if (productDetailId == null) {
            return null;
        }
        String sql = "SELECT pd.id_product_detail, pd.quantity, pd.price, p.products_name, col.color_name, s.size_name " +
                "FROM Products_Detail pd " +
                "JOIN Products p ON pd.id_product = p.id_Product " +
                "JOIN Color col ON pd.id_color = col.id_color " +
                "JOIN Size s ON pd.id_size = s.id_size " +
                "WHERE pd.id_product_detail = ?";
        List<ProductSnapshot> snapshots = jdbcTemplate.query(sql, (rs, rowNum) -> new ProductSnapshot(
                rs.getLong("id_product_detail"),
                rs.getString("products_name"),
                rs.getString("color_name"),
                normalizeSize(rs.getString("size_name")),
                rs.getBigDecimal("price"),
                rs.getInt("quantity")
        ), productDetailId);
        return snapshots.isEmpty() ? null : snapshots.get(0);
    }

    private Long ensureCustomer(PosCheckoutRequest request) {
        if (request.getCustomerId() != null) {
            Integer exists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM Customers WHERE customer_id = ?",
                    Integer.class,
                    request.getCustomerId()
            );
            if (exists == null || exists == 0) {
                throw new IllegalArgumentException("Khách hàng không tồn tại");
            }
            return request.getCustomerId();
        }

        // Ưu tiên lấy từ object newCustomer nếu có
        String name;
        String phone;
        String email;
        String address;

        if (request.getNewCustomer() != null) {
            name = firstNonBlank(request.getNewCustomer().getName(), DEFAULT_CUSTOMER_NAME);
            phone = trimToNull(request.getNewCustomer().getPhone());
            email = trimToNull(request.getNewCustomer().getEmail());
            address = trimToNull(request.getNewCustomer().getAddress());
        } else {
            // Fallback về các field riêng lẻ (backward compatibility)
            name = firstNonBlank(request.getNewCustomerName(), DEFAULT_CUSTOMER_NAME);
            phone = trimToNull(request.getNewCustomerPhone());
            email = trimToNull(request.getNewCustomerEmail());
            address = trimToNull(request.getNewCustomerAddress());
        }

        Long customerId = findCustomerByContact(phone, email);
        if (customerId != null) {
            return customerId;
        }

        Long userId = ensureUserRecord(name, phone, email, address);
        String customerCode = generateCustomerCode();

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO Customers (user_id, customer_code, customer_name, gender, phone_number, email, note, status) " +
                            "VALUES (?, ?, ?, 'other', ?, ?, ?, 'active')",
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, userId);
            ps.setString(2, customerCode);
            ps.setString(3, name);
            ps.setString(4, phone);
            ps.setString(5, email);
            ps.setString(6, address);
            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Không thể tạo khách hàng mới");
        }
        Long newCustomerId = key.longValue();

        if (StringUtils.hasText(address)) {
            insertAddress(newCustomerId, address);
        }
        return newCustomerId;
    }

    private Long findCustomerByContact(String phone, String email) {
        if (StringUtils.hasText(phone)) {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT TOP 1 customer_id FROM Customers WHERE phone_number = ?",
                    Long.class,
                    phone
            );
            if (!ids.isEmpty()) {
                return ids.get(0);
            }
        }
        if (StringUtils.hasText(email)) {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT TOP 1 customer_id FROM Customers WHERE email = ?",
                    Long.class,
                    email
            );
            if (!ids.isEmpty()) {
                return ids.get(0);
            }
        }
        return null;
    }

    private void insertAddress(Long customerId, String address) {
        // Parse địa chỉ để tách thành city, district, ward, street
        String[] parts = address != null ? address.split(",") : new String[0];

        String city = "";
        String district = "";
        String ward = "";
        String street = "";


        if (parts.length >= 1) {
            city = parts[parts.length - 1].trim(); // Phần cuối là tỉnh/thành
        }
        if (parts.length >= 2) {
            district = parts[parts.length - 2].trim(); // Phần trước cuối là quận/huyện
        }
        if (parts.length >= 3) {
            ward = parts[parts.length - 3].trim(); // Phần trước nữa là phường/xã
        }
        if (parts.length >= 4) {
            // Phần còn lại là số nhà/đường
            street = String.join(", ", java.util.Arrays.copyOfRange(parts, 0, parts.length - 3));
        }

        jdbcTemplate.update(
                "INSERT INTO Addresses (customer_id, city, district, ward, street, note, is_default) VALUES (?, ?, ?, ?, ?, ?, 1)",
                customerId,
                city.isEmpty() ? "" : city,
                district.isEmpty() ? "" : district,
                ward.isEmpty() ? "" : ward,
                street.isEmpty() ? "" : street,
                "Địa chỉ tạo từ POS"
        );
    }

    private Long ensureUserRecord(String name, String phone, String email, String address) {
        if (StringUtils.hasText(phone)) {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT user_id FROM Users WHERE phone_number = ?",
                    Long.class,
                    phone
            );
            if (!ids.isEmpty()) {
                return ids.get(0);
            }
        }
        if (StringUtils.hasText(email)) {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT user_id FROM Users WHERE email = ?",
                    Long.class,
                    email
            );
            if (!ids.isEmpty()) {
                return ids.get(0);
            }
        }

        String generatedEmail = email;
        if (!StringUtils.hasText(phone) && !StringUtils.hasText(email)) {
            generatedEmail = "guest" + System.currentTimeMillis() + "@pos.local";
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        String finalEmail = generatedEmail;
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO Users (full_name, email, phone_number, password, gender, address, role, provider) " +
                            "VALUES (?, ?, ?, ?, 'other', ?, 'USER', 'local')",
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, name);
            ps.setString(2, finalEmail);
            ps.setString(3, phone);
            ps.setString(4, "POS_DEFAULT");
            ps.setString(5, address);
            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Không thể tạo user cho khách hàng");
        }
        return key.longValue();
    }

    private Long insertInvoice(Long cashierId, Long customerId, Long voucherId, String code, BigDecimal totalAmount,
                               BigDecimal lineTotal, BigDecimal shippingFee, String recipientName,
                               String recipientPhone, String recipientEmail, String recipientAddress,
                               String note, boolean delivery, LocalDateTime createdAt) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO Invoice (user_id, customer_id, voucher_id, invoice_code, order_type, total_amount, line_total, shipping_fee, " +
                            "recipient_name, number_phone, email, address, delivery_date, note, status) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, cashierId);
            if (customerId != null) {
                ps.setLong(2, customerId);
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            if (voucherId != null) {
                ps.setLong(3, voucherId);
            } else {
                ps.setNull(3, Types.BIGINT);
            }
            ps.setString(4, code);
            ps.setString(5, delivery ? "online" : "offline");

            // Validate và giới hạn giá trị để phù hợp với DECIMAL(10,2) - tối đa 99,999,999.99
            BigDecimal maxValue = new BigDecimal("99999999.99");
            BigDecimal minValue = BigDecimal.ZERO;

            // Làm tròn và giới hạn totalAmount
            BigDecimal safeTotalAmount = totalAmount != null ? totalAmount : BigDecimal.ZERO;
            safeTotalAmount = safeTotalAmount.setScale(2, RoundingMode.HALF_UP);
            if (safeTotalAmount.compareTo(maxValue) > 0) {
                safeTotalAmount = maxValue;
            }
            if (safeTotalAmount.compareTo(minValue) < 0) {
                safeTotalAmount = minValue;
            }

            // Làm tròn và giới hạn lineTotal
            BigDecimal safeLineTotal = lineTotal != null ? lineTotal : BigDecimal.ZERO;
            safeLineTotal = safeLineTotal.setScale(2, RoundingMode.HALF_UP);
            if (safeLineTotal.compareTo(maxValue) > 0) {
                safeLineTotal = maxValue;
            }
            if (safeLineTotal.compareTo(minValue) < 0) {
                safeLineTotal = minValue;
            }

            // Làm tròn và giới hạn shippingFee
            BigDecimal safeShippingFee = shippingFee != null ? shippingFee : BigDecimal.ZERO;
            safeShippingFee = safeShippingFee.setScale(2, RoundingMode.HALF_UP);
            if (safeShippingFee.compareTo(maxValue) > 0) {
                safeShippingFee = maxValue;
            }
            if (safeShippingFee.compareTo(minValue) < 0) {
                safeShippingFee = minValue;
            }

            ps.setBigDecimal(6, safeTotalAmount);
            ps.setBigDecimal(7, safeLineTotal);
            ps.setBigDecimal(8, safeShippingFee);
            ps.setString(9, recipientName);
            ps.setString(10, recipientPhone);
            ps.setString(11, recipientEmail);
            ps.setString(12, recipientAddress);
            // Lưu delivery_date: đơn online = ngày giao hàng dự kiến, đơn offline (POS) = ngày tạo đơn
            if (delivery) {
                // Đơn online: ngày giao hàng dự kiến (có thể là createdAt + 3 ngày)
                ps.setDate(13, java.sql.Date.valueOf(createdAt.toLocalDate().plusDays(3)));
            } else {
                // Đơn offline (POS): lưu ngày tạo đơn vào delivery_date
                ps.setDate(13, java.sql.Date.valueOf(createdAt.toLocalDate()));
            }
            ps.setString(14, note);

            // All orders start as pending, require manual confirmation
            ps.setString(15, "pending");

            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Không thể tạo hóa đơn");
        }
        return key.longValue();
    }

    private void insertInvoiceDetail(Long invoiceId, SaleLine line) {
        int actualQuantity = line.quantity();
        BigDecimal lineTotal = line.lineTotal();

        // ✅ Lưu thông tin khuyến mãi
        Long promotionId = null;
        String promotionType = null;
        BigDecimal promotionDiscountValue = null;
        String promotionDescription = null;
        BigDecimal originalPrice = line.snapshot().price();
        BigDecimal discountedPrice = line.unitPrice();

        // Xử lý buy_x_get_y promotion
        if (line.promotionInfo() != null && "buy_x_get_y".equalsIgnoreCase((String) line.promotionInfo().get("type"))) {
            Object valueObj = line.promotionInfo().get("value");
            Object descObj = line.promotionInfo().get("description");

            if (valueObj != null) {
                int buyX = ((BigDecimal) valueObj).intValue();
                int getY = extractYFromDescription(descObj != null ? descObj.toString() : "Tặng 1");

                // Tính số lượng được tặng: (quantity / buyX) * getY
                int times = line.quantity() / buyX; // Số lần được tặng
                int freeQuantity = times * getY; // Tổng số lượng được tặng
                actualQuantity = line.quantity() + freeQuantity;

                log.info("🎁 Promotion buy_x_get_y: buy={}, buyX={}, getY={}, times={}, free={}, actual={}",
                        line.quantity(), buyX, getY, times, freeQuantity, actualQuantity);
            }
        }

        // Lấy thông tin promotion từ promotionInfo
        if (line.promotionInfo() != null) {
            try {
                Object idObj = line.promotionInfo().get("id");
                if (idObj != null) {
                    promotionId = ((Number) idObj).longValue();
                }
                promotionType = (String) line.promotionInfo().get("type");
                Object valueObj = line.promotionInfo().get("value");
                if (valueObj instanceof BigDecimal) {
                    promotionDiscountValue = (BigDecimal) valueObj;
                } else if (valueObj instanceof Number) {
                    promotionDiscountValue = BigDecimal.valueOf(((Number) valueObj).doubleValue());
                }
                promotionDescription = (String) line.promotionInfo().get("description");
            } catch (Exception e) {
                log.error("Error extracting promotion info: {}", e.getMessage());
            }
        }

        jdbcTemplate.update(
                "INSERT INTO Invoice_Detail (id_invoice, id_product_detail, quantity, unit_price, line_total, status, " +
                        "promotion_id, promotion_type, promotion_discount_value, promotion_description, original_price, discounted_price) " +
                        "VALUES (?, ?, ?, ?, ?, 'confirmed', ?, ?, ?, ?, ?, ?)",
                invoiceId,
                line.snapshot().id(),
                actualQuantity, // Số lượng thực tế (mua + tặng)
                line.unitPrice(),
                lineTotal, // Chỉ tính tiền cho số lượng mua
                promotionId,
                promotionType,
                promotionDiscountValue,
                promotionDescription,
                originalPrice,
                discountedPrice
        );
    }

    /**
     * Extract Y từ description (ví dụ: "Tặng 1" -> 1, "Tặng 2" -> 2)
     */
    private int extractYFromDescription(String description) {
        if (description == null || description.isEmpty()) {
            return 1; // Default: tặng 1
        }
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("(\\d+)");
        java.util.regex.Matcher matcher = pattern.matcher(description);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return 1; // Default: tặng 1
    }

    /**
     * Trừ số lượng sản phẩm trong kho khi thanh toán POS
     */
    private void decreaseProductQuantity(Long productDetailId, int quantity) {
        log.info("📦 Trừ kho: productDetailId={}, quantity={}", productDetailId, quantity);
        int updated = jdbcTemplate.update(
                "UPDATE Products_Detail SET quantity = quantity - ? WHERE id_product_detail = ? AND quantity >= ?",
                quantity,
                productDetailId,
                quantity
        );
        if (updated == 0) {
            log.error("❌ Không thể trừ kho cho productDetailId={}, quantity={}", productDetailId, quantity);
            throw new IllegalStateException("Không đủ hàng trong kho để trừ cho sản phẩm " + productDetailId);
        }
        log.info("✅ Đã trừ kho thành công: productDetailId={}, quantity={}", productDetailId, quantity);
    }


    private void insertPayment(Long invoiceId, BigDecimal amount, String paymentMethod, String note) {
        log.info("💳 insertPayment: invoiceId={}, amount={}, paymentMethod={}", invoiceId, amount, paymentMethod);

        // Bank transfer payments start as 'pending', others are 'completed'
        String paymentStatus = "bank_transfer".equals(defaultPaymentMethod(paymentMethod)) ? "pending" : "completed";
        log.info("💳 Payment status sẽ được set: {}", paymentStatus);

        jdbcTemplate.update(
                "INSERT INTO Payments (invoice_id, amount, payment_method, note, status) VALUES (?, ?, ?, ?, ?)",
                invoiceId,
                amount,
                defaultPaymentMethod(paymentMethod),
                note,
                paymentStatus
        );
        log.info("💳 Đã tạo payment record với status: {}", paymentStatus);

        // Nếu payment status = "completed", gọi updatePaymentStatus để auto-confirm invoice
        // Nhưng KHÔNG trừ kho vì đã trừ trong checkout() rồi
        if ("completed".equals(paymentStatus)) {
            log.info("💳 Payment status = completed, bắt đầu xử lý email và auto-confirm");

            // Chỉ auto-confirm invoice, KHÔNG gọi decreaseForInvoice
            String currentStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM Invoice WHERE id_invoice = ?",
                    String.class,
                    invoiceId
            );
            log.info("💳 Invoice current status: {}", currentStatus);

            // Kiểm tra xem đơn hàng là online hay offline
            String orderType = jdbcTemplate.queryForObject(
                    "SELECT order_type FROM Invoice WHERE id_invoice = ?",
                    String.class,
                    invoiceId
            );
            log.info("💳 Order type: {}", orderType);

            if ("pending".equals(currentStatus)) {
                // Đơn online đã thanh toán → confirmed (đã xác nhận, đợi giao hàng)
                // Lưu ý: Đơn online cần admin xác nhận mới trừ kho, nên giữ pending
                // Chỉ set confirmed khi admin xác nhận (trong AdminInvoiceController)
                log.info("ℹ️ Invoice {} là đơn online, giữ status = pending, đợi admin xác nhận", invoiceId);
            } else if ("confirmed".equals(currentStatus) && "offline".equals(orderType)) {
                // Đơn offline đã được set confirmed (đã trừ kho) → chuyển sang delivered khi thanh toán xong
                jdbcTemplate.update(
                        "UPDATE Invoice SET status = 'delivered' WHERE id_invoice = ?",
                        invoiceId
                );
                log.info("✅ Đơn offline {} đã thanh toán xong → chuyển sang delivered", invoiceId);
            }

            // Gửi email thông báo đơn hàng thành công cho shop - LUÔN GỬI khi payment completed
            log.info("📧 ========================================");
            log.info("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG");
            log.info("📧 InvoiceId: {}", invoiceId);
            log.info("📧 PaymentMethod: {}", paymentMethod);
            log.info("📧 Shop Email: {}", SHOP_EMAIL);
            log.info("📧 ========================================");

            // Gửi email ngay lập tức (không dùng thread để dễ debug)
            try {
                sendOrderSuccessEmail(invoiceId, paymentMethod);
                log.info("✅ Đã gửi email thông báo đơn hàng thành công cho invoiceId: {}", invoiceId);
            } catch (Exception e) {
                log.error("❌ ========================================");
                log.error("❌ LỖI KHI GỬI EMAIL THÔNG BÁO ĐƠN HÀNG:");
                log.error("❌ InvoiceId: {}", invoiceId);
                log.error("❌ Error: {}", e.getMessage());
                log.error("❌ Error Type: {}", e.getClass().getName());
                if (e.getMessage() != null && e.getMessage().contains("Authentication failed")) {
                    log.error("❌ VẤN ĐỀ: App Password Gmail không đúng hoặc đã hết hạn!");
                    log.error("❌ GIẢI PHÁP: Tạo App Password mới tại: https://myaccount.google.com/apppasswords");
                    log.error("❌ Sau đó cập nhật spring.mail.password trong application.properties");
                }
                log.error("❌ ========================================");
                e.printStackTrace();
                // Không throw exception để không làm gián đoạn quá trình thanh toán
            }
        } else {
            log.info("💳 Payment status = {}, không gửi email (chỉ gửi khi completed)", paymentStatus);
        }
    }

    public void updatePaymentStatus(Long invoiceId, String status, String transactionId) {
        log.info("💳 updatePaymentStatus: invoiceId={}, status={}, transactionId={}", invoiceId, status, transactionId);

        // Update payment status
        int paymentUpdated = jdbcTemplate.update(
                "UPDATE Payments SET status = ? WHERE invoice_id = ?",
                status,
                invoiceId
        );

        if (paymentUpdated > 0) {
            log.info("✅ Updated payment status for invoice {}: {}", invoiceId, status);
        } else {
            log.warn("⚠️ No payment row found to update for invoice {}", invoiceId);
        }

        // Auto-confirm invoice when payment is completed
        if ("completed".equals(status)) {
            // First check current invoice status
            String currentStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM Invoice WHERE id_invoice = ?",
                    String.class,
                    invoiceId
            );

            // Auto-confirm if invoice is still pending
            if ("pending".equals(currentStatus)) {
                int invoiceUpdated = jdbcTemplate.update(
                        "UPDATE Invoice SET status = 'confirmed' WHERE id_invoice = ?",
                        invoiceId
                );

                if (invoiceUpdated > 0) {
                    log.info("✅ Auto-confirmed invoice {} after successful payment", invoiceId);
                }
            }

            // GỬI EMAIL THÔNG BÁO ĐƠN HÀNG THÀNH CÔNG KHI PAYMENT STATUS = COMPLETED
            log.info("📧 Payment status = completed, bắt đầu gửi email thông báo đơn hàng...");
            try {
                // Lấy payment method từ database
                String paymentMethod = jdbcTemplate.queryForObject(
                        "SELECT payment_method FROM Payments WHERE invoice_id = ?",
                        String.class,
                        invoiceId
                );
                if (paymentMethod == null) paymentMethod = "cash";

                log.info("📧 Payment method: {}", paymentMethod);
                sendOrderSuccessEmail(invoiceId, paymentMethod);
                log.info("📧 Đã gửi email thông báo đơn hàng thành công qua updatePaymentStatus");
            } catch (Exception e) {
                log.error("❌ Lỗi khi gửi email thông báo đơn hàng trong updatePaymentStatus: {}", e.getMessage(), e);
                e.printStackTrace();
                // Không throw exception để không làm gián đoạn quá trình
            }
        }
    }

    /**
     * Confirm payment for pending payment invoice (manual confirmation by staff)
     */
    public Map<String, Object> confirmPayment(Long invoiceId) {
        Map<String, Object> response = new HashMap<>();
        try {
            // Update payment status to completed
            updatePaymentStatus(invoiceId, "completed", null);

            // Kiểm tra order_type để quyết định status mới
            String orderType = jdbcTemplate.queryForObject(
                    "SELECT order_type FROM Invoice WHERE id_invoice = ?",
                    String.class,
                    invoiceId
            );

            // Đơn offline → delivered (Đã xong)
            // Đơn online → confirmed (Đã xác nhận, đợi giao hàng)
            String newStatus = "offline".equals(orderType) ? "delivered" : "confirmed";

            // Update invoice status from pending to new status
            int updated = jdbcTemplate.update(
                    "UPDATE Invoice SET status = ? WHERE id_invoice = ? AND status = 'pending'",
                    newStatus,
                    invoiceId
            );

            // Also update invoice detail status
            if (updated > 0) {
                jdbcTemplate.update(
                        "UPDATE Invoice_Detail SET status = ? WHERE id_invoice = ? AND status != ?",
                        newStatus,
                        invoiceId,
                        newStatus
                );
            }

            response.put("success", true);
            response.put("message", "Đã xác nhận thanh toán thành công");

        } catch (Exception e) {
            response.put("success", false);
            response.put("message", "Lỗi khi xác nhận thanh toán: " + e.getMessage());
        }

        return response;
    }

    public Map<String, Object> createPaymentUrl(Long invoiceId, String paymentType, jakarta.servlet.http.HttpServletRequest request) {
        Map<String, Object> result = new HashMap<>();

        try {
            // Get invoice information
            String sql = "SELECT total_amount, invoice_code FROM Invoice WHERE id_invoice = ?";
            Map<String, Object> invoiceInfo = jdbcTemplate.queryForMap(sql, invoiceId);

            if (invoiceInfo == null || invoiceInfo.isEmpty()) {
                result.put("success", false);
                result.put("message", "Không tìm thấy hóa đơn");
                return result;
            }

            BigDecimal totalAmount = (BigDecimal) invoiceInfo.get("total_amount");
            String invoiceCode = (String) invoiceInfo.get("invoice_code");

            if ("vnpay".equals(paymentType)) {
                String paymentUrl = vnpayService.createPaymentUrl(
                        invoiceId,
                        totalAmount.longValue(),
                        "Thanh toan hoa don " + invoiceCode,
                        request
                );

                result.put("success", true);
                result.put("paymentUrl", paymentUrl);
                result.put("paymentType", "vnpay");
                result.put("message", "Tạo URL thanh toán VNPay thành công");

            } else if ("qr_transfer".equals(paymentType)) {
                String qrCodeUrl = vnpayService.generateVietQR(
                        totalAmount.longValue(),
                        "Thanh toan hoa don " + invoiceCode
                );

                result.put("success", true);
                result.put("qrCodeUrl", qrCodeUrl);
                result.put("paymentType", "qr_transfer");
                result.put("message", "Tạo mã QR chuyển khoản thành công");

            } else {
                result.put("success", false);
                result.put("message", "Loại thanh toán không được hỗ trợ");
            }

        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "Lỗi khi tạo thanh toán: " + e.getMessage());
        }

        return result;
    }

    private VoucherSelection applyVoucher(Long voucherId, BigDecimal lineTotal) {
        if (voucherId == null || lineTotal == null || lineTotal.signum() <= 0) {
            return null;
        }
        String sql = "SELECT TOP 1 voucher_id, voucher_code, voucher_name, voucher_type, discount_value, max_value, min_value, start_date, end_date, description " +
                "FROM Vouchers WHERE voucher_id = ? AND status = 'active' " +
                "AND (start_date IS NULL OR start_date <= CAST(GETDATE() AS DATE)) " +
                "AND (end_date IS NULL OR end_date >= CAST(GETDATE() AS DATE))";
        List<VoucherMeta> vouchers = jdbcTemplate.query(sql, (rs, rowNum) -> readVoucher(rs), voucherId);
        if (vouchers.isEmpty()) {
            throw new IllegalArgumentException("Voucher không hợp lệ hoặc đã hết hạn");
        }
        VoucherMeta voucher = vouchers.get(0);
        if (!voucher.hasConfiguredDiscount()) {
            throw new IllegalArgumentException("Voucher chưa được cấu hình mức giảm");
        }
        if (voucher.minOrder() != null && lineTotal.compareTo(voucher.minOrder()) < 0) {
            // Instead of throwing an exception, return null to proceed without voucher
            // This allows the checkout to continue without the discount
            return null;
        }
        BigDecimal discount = voucher.calculateDiscount(lineTotal);
        if (discount.compareTo(BigDecimal.ZERO) < 0) {
            discount = BigDecimal.ZERO;
        }
        return new VoucherSelection(voucher, discount);
    }

    private String defaultPaymentMethod(String method) {
        if (!StringUtils.hasText(method)) {
            return "cash";
        }
        String normalized = method.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "cash", "bank_transfer" -> normalized;
            default -> "cash";
        };
    }

    private VoucherMeta readVoucher(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        String type = rs.getString("voucher_type");
        BigDecimal rawMaxValue = rs.getBigDecimal("max_value");
        BigDecimal minOrder = rs.getBigDecimal("min_value");

        BigDecimal discountValue = resolveDecimal(rs, meta, "discount_value");
        BigDecimal percentage = null;
        BigDecimal fixedAmount = null;
        BigDecimal maxDiscount = resolveDecimal(rs, meta, "max_discount");

        if ("percentage".equalsIgnoreCase(type)) {
            percentage = discountValue;
            // Lấy percentage từ discount_value (cột chính)
            if (percentage == null) {
                percentage = resolveDecimal(rs, meta, "discount_percent");
            }
            // Fallback: Parse từ description nếu có
            if (percentage == null) {
                percentage = parsePercent(rs.getString("description"));
            }
            // Validate percentage: phải trong khoảng 0-100
            if (percentage != null) {
                if (percentage.compareTo(BigDecimal.ZERO) < 0) {
                    percentage = BigDecimal.ZERO;
                }
                if (percentage.compareTo(BigDecimal.valueOf(100)) > 0) {
                    percentage = BigDecimal.valueOf(100);
                }
            }
            // maxDiscount cho percentage: lấy từ max_value (giới hạn số tiền giảm tối đa)
            if (maxDiscount == null && rawMaxValue != null && rawMaxValue.compareTo(BigDecimal.ZERO) > 0) {
                maxDiscount = rawMaxValue;
            }
        } else if ("fixed_amount".equalsIgnoreCase(type)) {
            // Voucher giảm số tiền: lấy từ discount_value (cột chính)
            fixedAmount = discountValue;
            if (fixedAmount == null) {
                // Fallback: nếu không có discount_value, thử lấy từ max_value
                fixedAmount = rawMaxValue;
            }
            if (fixedAmount != null && fixedAmount.compareTo(BigDecimal.ZERO) < 0) {
                fixedAmount = BigDecimal.ZERO;
            }
            // maxDiscount cho fixed_amount không áp dụng (vì đã là số tiền cố định)
        }

        LocalDate startDate = toLocalDate(rs.getDate("start_date"));
        LocalDate endDate = toLocalDate(rs.getDate("end_date"));

        return new VoucherMeta(
                rs.getLong("voucher_id"),
                rs.getString("voucher_code"),
                rs.getString("voucher_name"),
                type,
                percentage,
                fixedAmount,
                minOrder,
                maxDiscount,
                startDate,
                endDate,
                rs.getString("description")
        );
    }

    private PosVoucherDto toVoucherDto(VoucherMeta voucher) {
        return new PosVoucherDto(
                voucher.id(),
                voucher.code(),
                voucher.name(),
                voucher.type(),
                voucher.displayDiscountValue(),
                voucher.minOrder(),
                voucher.maxDiscount(),
                voucher.startDate(),
                voucher.endDate(),
                voucher.description()
        );
    }

    private boolean hasColumn(ResultSetMetaData meta, String column) throws SQLException {
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            if (column.equalsIgnoreCase(meta.getColumnLabel(i))) {
                return true;
            }
        }
        return false;
    }

    private LocalDate toLocalDate(java.sql.Date date) {
        return date != null ? date.toLocalDate() : null;
    }

    private BigDecimal defaultZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String generateInvoiceCode() {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int random = (int) (Math.random() * 900) + 100;
        return "INV" + timestamp + random;
    }

    private String generateCustomerCode() {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMddHHmmss"));
        return "CUST" + timestamp;
    }

    private String generateQr(String content) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            var matrix = writer.encode(content, BarcodeFormat.QR_CODE, 320, 320);
            BufferedImage image = MatrixToImageWriter.toBufferedImage(matrix);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (WriterException | java.io.IOException e) {
            throw new IllegalStateException("Không thể tạo mã QR", e);
        }
    }

    private record ProductSnapshot(Long id, String name, String color, String size, BigDecimal price, int quantity) {
    }

    private record SaleLine(ProductSnapshot snapshot, int quantity, BigDecimal unitPrice, BigDecimal lineTotal, Map<String, Object> promotionInfo) {
        SaleLine(ProductSnapshot snapshot, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
            this(snapshot, quantity, unitPrice, lineTotal, null);
        }
    }

    private BigDecimal resolveDecimal(ResultSet rs, ResultSetMetaData meta, String column) throws SQLException {
        if (!hasColumn(meta, column)) {
            return null;
        }
        return rs.getBigDecimal(column);
    }

    private BigDecimal parsePercent(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        Matcher matcher = PERCENT_PATTERN.matcher(description);
        if (matcher.find()) {
            String numeric = matcher.group(1).replace(',', '.');
            try {
                BigDecimal value = new BigDecimal(numeric);
                if (value.compareTo(BigDecimal.ZERO) < 0) {
                    return BigDecimal.ZERO;
                }
                return value;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private record VoucherMeta(Long id, String code, String name, String type,
                               BigDecimal percentage, BigDecimal fixedAmount, BigDecimal minOrder,
                               BigDecimal maxDiscount, LocalDate startDate, LocalDate endDate, String description) {

        private BigDecimal calculateDiscount(BigDecimal lineTotal) {
            if (lineTotal == null || lineTotal.signum() <= 0) {
                return BigDecimal.ZERO;
            }
            BigDecimal discount = BigDecimal.ZERO;
            if ("percentage".equalsIgnoreCase(type)) {
                if (percentage == null) {
                    return BigDecimal.ZERO;
                }
                discount = lineTotal.multiply(percentage).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                if (maxDiscount != null && maxDiscount.signum() > 0) {
                    discount = discount.min(maxDiscount);
                }
            } else if (fixedAmount != null) {
                discount = fixedAmount;
            }
            if (discount.compareTo(lineTotal) > 0) {
                discount = lineTotal;
            }
            return discount.max(BigDecimal.ZERO);
        }

        private BigDecimal displayDiscountValue() {
            if ("percentage".equalsIgnoreCase(type)) {
                return percentage;
            }
            return fixedAmount;
        }

        private boolean hasConfiguredDiscount() {
            if ("percentage".equalsIgnoreCase(type)) {
                return percentage != null && percentage.compareTo(BigDecimal.ZERO) > 0;
            }
            return fixedAmount != null && fixedAmount.compareTo(BigDecimal.ZERO) > 0;
        }
    }

    private record VoucherSelection(VoucherMeta voucher, BigDecimal discount) {
    }


    /**
     * Delete invoice and all related records
     */
    public void deleteInvoice(Long invoiceId) {
        try {
            // 1. Lấy danh sách sản phẩm trong hóa đơn để hoàn lại số lượng
            String getItemsSql = "SELECT id_product_detail, quantity FROM Invoice_Detail WHERE id_invoice = ?";
            List<Map<String, Object>> items = jdbcTemplate.queryForList(getItemsSql, invoiceId);

            // 2. Hoàn lại số lượng sản phẩm vào kho
            String restoreStockSql = "UPDATE Products_Detail SET quantity = quantity + ? WHERE id_product_detail = ?";
            for (Map<String, Object> item : items) {
                Long productDetailId = ((Number) item.get("id_product_detail")).longValue();
                Integer quantity = ((Number) item.get("quantity")).intValue();
                jdbcTemplate.update(restoreStockSql, quantity, productDetailId);
            }

            // 3. Xóa payments
            jdbcTemplate.update("DELETE FROM Payments WHERE invoice_id = ?", invoiceId);

            // 4. Xóa invoice detail
            jdbcTemplate.update("DELETE FROM Invoice_Detail WHERE id_invoice = ?", invoiceId);

            // 5. Xóa invoice
            jdbcTemplate.update("DELETE FROM Invoice WHERE id_invoice = ?", invoiceId);

            System.out.println("✅ Đã xóa hóa đơn ID=" + invoiceId + " và hoàn lại " + items.size() + " sản phẩm vào kho");

        } catch (Exception e) {
            throw new RuntimeException("Không thể xóa hóa đơn: " + e.getMessage(), e);
        }
    }

    /**
     * Parse chi tiết thanh toán kết hợp từ note
     */
    public Map<String, Object> parseCombinationPayment(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();

        try {
            String sql = "SELECT note, amount, payment_method FROM Payments WHERE invoice_id = ?";
            List<Map<String, Object>> payments = jdbcTemplate.query(sql, (rs, rowNum) -> {
                Map<String, Object> payment = new HashMap<>();
                payment.put("note", rs.getString("note"));
                payment.put("amount", rs.getBigDecimal("amount"));
                payment.put("paymentMethod", rs.getString("payment_method"));
                return payment;
            }, invoiceId);

            if (payments.isEmpty()) {
                result.put("isCombination", false);
                result.put("message", "Không tìm thấy thanh toán");
                return result;
            }

            Map<String, Object> payment = payments.get(0);
            String note = (String) payment.get("note");

            if (note != null && note.contains("Thanh toán kết hợp")) {
                result.put("isCombination", true);

                // Parse tiền mặt
                BigDecimal cashAmount = parseAmountFromNote(note, "Tiền mặt:");
                result.put("cashAmount", cashAmount);

                // Parse chuyển khoản
                BigDecimal bankAmount = parseAmountFromNote(note, "Chuyển khoản:");
                result.put("bankAmount", bankAmount);

                // Parse QR Code
                BigDecimal qrAmount = parseAmountFromNote(note, "QR Code:");
                result.put("qrAmount", qrAmount != null ? qrAmount : BigDecimal.ZERO);

                // Parse tiền thừa (nếu có)
                BigDecimal changeAmount = parseAmountFromNote(note, "Tiền thừa:");
                result.put("changeAmount", changeAmount != null ? changeAmount : BigDecimal.ZERO);

                // Tổng thanh toán
                BigDecimal totalPaid = cashAmount.add(bankAmount).add(qrAmount != null ? qrAmount : BigDecimal.ZERO);
                result.put("totalPaid", totalPaid);

                // Tổng hóa đơn
                BigDecimal totalAmount = (BigDecimal) payment.get("amount");
                result.put("totalAmount", totalAmount);

                // Ghi chú thêm (phần sau dấu chấm)
                String additionalNote = extractAdditionalNote(note);
                result.put("additionalNote", additionalNote);

            } else {
                result.put("isCombination", false);
                result.put("paymentMethod", payment.get("paymentMethod"));
                result.put("amount", payment.get("amount"));
            }

        } catch (Exception e) {
            result.put("isCombination", false);
            result.put("error", e.getMessage());
        }

        return result;
    }

    /**
     * Parse số tiền từ note theo keyword
     */
    private BigDecimal parseAmountFromNote(String note, String keyword) {
        try {
            int startIdx = note.indexOf(keyword);
            if (startIdx == -1) {
                return BigDecimal.ZERO;
            }

            startIdx += keyword.length();
            int endIdx = note.indexOf(" đ", startIdx);
            if (endIdx == -1) {
                endIdx = note.indexOf(",", startIdx);
                if (endIdx == -1) {
                    endIdx = note.indexOf(".", startIdx);
                }
            }

            if (endIdx == -1) {
                return BigDecimal.ZERO;
            }

            String amountStr = note.substring(startIdx, endIdx).trim();
            // Loại bỏ dấu phẩy và khoảng trắng
            amountStr = amountStr.replace(",", "").replace(" ", "");

            return new BigDecimal(amountStr);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * Extract ghi chú thêm từ note (phần sau dấu chấm cuối cùng)
     */
    private String extractAdditionalNote(String note) {
        int lastDotIdx = note.lastIndexOf(".");
        if (lastDotIdx != -1 && lastDotIdx < note.length() - 1) {
            String additional = note.substring(lastDotIdx + 1).trim();
            // Loại bỏ "Tiền thừa" nếu có
            if (additional.startsWith("Tiền thừa:")) {
                return "";
            }
            return additional;
        }
        return "";
    }

    /**
     * Lấy báo cáo thanh toán kết hợp
     */
    public Map<String, Object> getCombinationPaymentReport(String startDate, String endDate) {
        Map<String, Object> result = new HashMap<>();

        try {
            String sql = "SELECT " +
                    "COUNT(*) as total_count, " +
                    "SUM(amount) as total_amount, " +
                    "AVG(amount) as avg_amount " +
                    "FROM Payments " +
                    "WHERE note LIKE N'Thanh toán kết hợp%' " +
                    "AND created_at >= ? AND created_at <= ?";

            Map<String, Object> stats = jdbcTemplate.queryForMap(sql, startDate, endDate);

            result.put("success", true);
            result.put("totalCount", stats.get("total_count"));
            result.put("totalAmount", stats.get("total_amount"));
            result.put("avgAmount", stats.get("avg_amount"));

        } catch (Exception e) {
            result.put("success", false);
            result.put("message", e.getMessage());
        }

        return result;
    }

    /**
     * Kiểm tra trạng thái thanh toán của invoice
     * Trả về true nếu đã thanh toán, false nếu chưa
     */
    public Map<String, Object> getPaymentStatus(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();
        try {
            String sql = "SELECT p.status, p.amount, i.invoice_code " +
                    "FROM Payments p " +
                    "JOIN Invoice i ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";

            Map<String, Object> row = jdbcTemplate.queryForMap(sql, invoiceId);
            String status = (String) row.get("status");

            result.put("paid", "completed".equalsIgnoreCase(status));
            result.put("status", status);
            result.put("paymentStatus", status);
            result.put("amount", row.get("amount"));
            result.put("invoiceCode", row.get("invoice_code"));

        } catch (Exception e) {
            log.error("Error getting payment status for invoice {}: {}", invoiceId, e.getMessage());
            result.put("paid", false);
            result.put("status", "unknown");
            result.put("error", e.getMessage());
        }

        return result;
    }

    /**
     * Lấy thông tin chi tiết invoice và payment
     */
    public Map<String, Object> getPaymentInfo(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();
        try {
            String sql = "SELECT i.invoice_code, i.total_amount, p.created_at, " +
                    "p.status as payment_status, p.amount as payment_amount, " +
                    "p.payment_method, p.note " +
                    "FROM Invoice i " +
                    "LEFT JOIN Payments p ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";

            Map<String, Object> row = jdbcTemplate.queryForMap(sql, invoiceId);

            result.put("invoiceCode", row.get("invoice_code"));
            result.put("totalAmount", row.get("total_amount"));
            result.put("createdAt", row.get("created_at"));
            result.put("paymentStatus", row.get("payment_status"));
            result.put("paymentAmount", row.get("payment_amount"));
            result.put("paymentMethod", row.get("payment_method"));
            result.put("note", row.get("note"));

        } catch (Exception e) {
            log.error("Error getting payment info for invoice {}: {}", invoiceId, e.getMessage());
            result.put("error", e.getMessage());
        }

        return result;
    }

    /**
     * Gửi email thông báo đơn hàng thành công cho shop
     * Method này có thể được gọi từ bên ngoài để test
     */
    public void sendOrderSuccessEmail(Long invoiceId, String paymentMethod) {
        try {
            log.info("📧 ========================================");
            log.info("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG");
            log.info("📧 InvoiceId: {}", invoiceId);
            log.info("📧 PaymentMethod: {}", paymentMethod);
            log.info("📧 ========================================");

            // Kiểm tra emailService có null không
            if (emailService == null) {
                log.error("❌ LỖI: emailService là NULL! Không thể gửi email.");
                throw new IllegalStateException("EmailService chưa được inject");
            }

            // Lấy thông tin invoice và payment
            String invoiceSql = "SELECT i.invoice_code, i.total_amount, i.recipient_name, " +
                    "c.customer_name, p.created_at as payment_created_at " +
                    "FROM Invoice i " +
                    "LEFT JOIN Customers c ON i.customer_id = c.customer_id " +
                    "LEFT JOIN Payments p ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";
            Map<String, Object> invoiceInfo = jdbcTemplate.queryForMap(invoiceSql, invoiceId);

            String invoiceCode = (String) invoiceInfo.get("invoice_code");
            BigDecimal totalAmount = (BigDecimal) invoiceInfo.get("total_amount");
            String customerName = (String) invoiceInfo.get("customer_name");
            if (customerName == null || customerName.trim().isEmpty()) {
                customerName = (String) invoiceInfo.get("recipient_name");
            }
            if (customerName == null || customerName.trim().isEmpty()) {
                customerName = DEFAULT_CUSTOMER_NAME;
            }

            log.info("📧 Thông tin đơn hàng: code={}, customer={}, amount={}", invoiceCode, customerName, totalAmount);

            // Format số tiền
            String totalAmountFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", totalAmount.longValue());

            // Format ngày giờ - lấy từ payment hoặc dùng thời gian hiện tại
            Object paymentCreatedAtObj = invoiceInfo.get("payment_created_at");
            String orderDate;
            if (paymentCreatedAtObj instanceof java.sql.Timestamp) {
                java.sql.Timestamp timestamp = (java.sql.Timestamp) paymentCreatedAtObj;
                LocalDateTime dateTime = timestamp.toLocalDateTime();
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.forLanguageTag("vi-VN"));
                orderDate = dateTime.format(formatter);
            } else {
                orderDate = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.forLanguageTag("vi-VN")));
            }

            // Lấy danh sách sản phẩm
            String itemsSql = "SELECT p.products_name, id.quantity, id.unit_price, id.line_total, " +
                    "col.color_name, s.size_name " +
                    "FROM Invoice_Detail id " +
                    "JOIN Products_Detail pd ON id.id_product_detail = pd.id_product_detail " +
                    "JOIN Products p ON pd.id_product = p.id_Product " +
                    "LEFT JOIN Color col ON pd.id_color = col.id_color " +
                    "LEFT JOIN Size s ON pd.id_size = s.id_size " +
                    "WHERE id.id_invoice = ? " +
                    "ORDER BY id.id_invoice_detail";
            List<Map<String, Object>> items = jdbcTemplate.queryForList(itemsSql, invoiceId);

            // Format danh sách sản phẩm
            StringBuilder itemsHtml = new StringBuilder();
            for (Map<String, Object> item : items) {
                String productName = (String) item.get("products_name");
                Integer quantity = (Integer) item.get("quantity");
                BigDecimal unitPrice = (BigDecimal) item.get("unit_price");
                BigDecimal lineTotal = (BigDecimal) item.get("line_total");
                String color = (String) item.get("color_name");
                String size = (String) item.get("size_name");

                // Tạo tên sản phẩm với màu và size
                StringBuilder productNameFull = new StringBuilder(productName);
                if (color != null && !color.trim().isEmpty()) {
                    productNameFull.append(" - ").append(color);
                }
                if (size != null && !size.trim().isEmpty()) {
                    productNameFull.append(" - Size ").append(size);
                }

                String unitPriceFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", unitPrice.longValue());
                String lineTotalFormatted = String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", lineTotal.longValue());

                itemsHtml.append("<div class='item-row'>")
                        .append("<strong>").append(escapeHtml(productNameFull.toString())).append("</strong><br>")
                        .append("Số lượng: ").append(quantity)
                        .append(" × ").append(unitPriceFormatted)
                        .append(" = <strong style='color: #28a745;'>").append(lineTotalFormatted).append("</strong>")
                        .append("</div>");
            }

            // Gửi email
            log.info("📧 Đang gửi email đến: {}", SHOP_EMAIL);
            emailService.sendOrderSuccessNotification(
                    SHOP_EMAIL,
                    invoiceCode,
                    customerName,
                    totalAmountFormatted,
                    paymentMethod,
                    orderDate,
                    itemsHtml.toString()
            );

            log.info("✅ Đã gửi email thông báo đơn hàng {} thành công đến shop {}", invoiceCode, SHOP_EMAIL);
        } catch (Exception e) {
            log.error("❌ ========================================");
            log.error("❌ LỖI KHI GỬI EMAIL THÔNG BÁO ĐƠN HÀNG:");
            log.error("❌ InvoiceId: {}", invoiceId);
            log.error("❌ Error: {}", e.getMessage());
            log.error("❌ Error Type: {}", e.getClass().getName());
            if (e.getCause() != null) {
                log.error("❌ Cause: {}", e.getCause().getMessage());
            }
            if (e.getMessage() != null && e.getMessage().contains("Authentication failed")) {
                log.error("❌ VẤN ĐỀ: App Password Gmail không đúng hoặc đã hết hạn!");
                log.error("❌ GIẢI PHÁP: Tạo App Password mới tại: https://myaccount.google.com/apppasswords");
                log.error("❌ Sau đó cập nhật spring.mail.password trong application.properties và RESTART ứng dụng");
            }
            log.error("❌ ========================================");
            e.printStackTrace();
            // KHÔNG throw exception để không làm gián đoạn quá trình thanh toán
            // Email sẽ được gửi lại khi payment status được update
        }
    }

    /**
     * Hủy thanh toán cho hóa đơn đang chờ thanh toán chuyển khoản
     * Hoàn trả lại số lượng sản phẩm vào kho
     */
    @Transactional
    public Map<String, Object> cancelPayment(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();

        try {
            // Kiểm tra hóa đơn tồn tại và đang ở trạng thái pending
            String checkSql = "SELECT i.status, i.invoice_code, p.payment_method, p.status as payment_status " +
                    "FROM Invoice i " +
                    "LEFT JOIN Payments p ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(checkSql, invoiceId);
            if (rows.isEmpty()) {
                result.put("success", false);
                result.put("message", "Không tìm thấy hóa đơn");
                return result;
            }

            Map<String, Object> invoiceInfo = rows.get(0);
            String invoiceStatus = (String) invoiceInfo.get("status");
            String paymentStatus = (String) invoiceInfo.get("payment_status");
            String invoiceCode = (String) invoiceInfo.get("invoice_code");

            // Chỉ cho phép hủy khi invoice pending và payment pending
            if (!"pending".equals(invoiceStatus)) {
                result.put("success", false);
                result.put("message", "Chỉ có thể hủy hóa đơn đang chờ thanh toán (trạng thái: " + invoiceStatus + ")");
                return result;
            }

            log.info("🚫 Bắt đầu hủy thanh toán cho hóa đơn: {} (ID: {})", invoiceCode, invoiceId);

            // 1. Hoàn trả số lượng sản phẩm vào kho
            String itemsSql = "SELECT id_product_detail, quantity FROM Invoice_Detail WHERE id_invoice = ?";
            List<Map<String, Object>> items = jdbcTemplate.queryForList(itemsSql, invoiceId);

            for (Map<String, Object> item : items) {
                Long productDetailId = ((Number) item.get("id_product_detail")).longValue();
                Integer quantity = (Integer) item.get("quantity");

                // Cộng lại số lượng vào kho
                int updated = jdbcTemplate.update(
                        "UPDATE Products_Detail SET quantity = quantity + ? WHERE id_product_detail = ?",
                        quantity,
                        productDetailId
                );

                if (updated > 0) {
                    log.info("✅ Đã hoàn trả {} sản phẩm (ID: {}) vào kho", quantity, productDetailId);
                }
            }

            // 2. Cập nhật trạng thái invoice thành cancelled
            jdbcTemplate.update(
                    "UPDATE Invoice SET status = 'cancelled' WHERE id_invoice = ?",
                    invoiceId
            );

            // 3. Xóa payment record (vì CHECK constraint không cho phép status 'cancelled')
            jdbcTemplate.update(
                    "DELETE FROM Payments WHERE invoice_id = ?",
                    invoiceId
            );

            // 4. Xóa invoice_detail records (vì CHECK constraint không cho phép status 'cancelled')
            // Việc này an toàn vì đã hoàn trả kho ở bước 1
            jdbcTemplate.update(
                    "DELETE FROM Invoice_Detail WHERE id_invoice = ?",
                    invoiceId
            );

            log.info("✅ Đã hủy thanh toán cho hóa đơn: {}", invoiceCode);

            result.put("success", true);
            result.put("message", "Đã hủy thanh toán và hoàn trả sản phẩm vào kho");
            result.put("invoiceCode", invoiceCode);

        } catch (Exception e) {
            log.error("❌ Lỗi khi hủy thanh toán: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("message", "Lỗi khi hủy thanh toán: " + e.getMessage());
        }

        return result;
    }

    /**
     * Lấy thông tin chi tiết hóa đơn để tiếp tục chỉnh sửa
     */
    public Map<String, Object> getInvoiceForEdit(Long invoiceId) {
        Map<String, Object> result = new HashMap<>();

        try {
            // Lấy thông tin invoice
            String invoiceSql = "SELECT i.*, c.customer_name, c.phone_number as customer_phone, c.email as customer_email, " +
                    "v.voucher_code, v.voucher_name, p.payment_method, p.status as payment_status " +
                    "FROM Invoice i " +
                    "LEFT JOIN Customers c ON i.customer_id = c.customer_id " +
                    "LEFT JOIN Vouchers v ON i.voucher_id = v.voucher_id " +
                    "LEFT JOIN Payments p ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";

            Map<String, Object> invoiceInfo = jdbcTemplate.queryForMap(invoiceSql, invoiceId);

            // Kiểm tra trạng thái - chỉ cho phép edit khi pending
            String status = (String) invoiceInfo.get("status");
            if (!"pending".equals(status)) {
                result.put("success", false);
                result.put("message", "Chỉ có thể chỉnh sửa hóa đơn đang chờ thanh toán");
                result.put("currentStatus", status);
                return result;
            }

            result.put("success", true);
            result.put("invoice", invoiceInfo);

            // Lấy danh sách sản phẩm trong hóa đơn
            String itemsSql = "SELECT id.id_product_detail, id.quantity, id.unit_price, id.line_total, " +
                    "p.products_name, col.color_name, s.size_name, img.url_name, " +
                    "pd.quantity as stock_quantity, pd.price as current_price " +
                    "FROM Invoice_Detail id " +
                    "JOIN Products_Detail pd ON id.id_product_detail = pd.id_product_detail " +
                    "JOIN Products p ON pd.id_product = p.id_Product " +
                    "LEFT JOIN Color col ON pd.id_color = col.id_color " +
                    "LEFT JOIN Size s ON pd.id_size = s.id_size " +
                    "LEFT JOIN Images img ON pd.id_images = img.id_images " +
                    "WHERE id.id_invoice = ?";

            List<Map<String, Object>> items = jdbcTemplate.queryForList(itemsSql, invoiceId);
            result.put("items", items);

        } catch (Exception e) {
            log.error("❌ Lỗi khi lấy thông tin hóa đơn để chỉnh sửa: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("message", "Lỗi khi lấy thông tin hóa đơn: " + e.getMessage());
        }

        return result;
    }

    /**
     * Cập nhật hóa đơn đang chờ thanh toán (thêm/xóa/sửa sản phẩm)
     */
    @Transactional
    public Map<String, Object> updatePendingInvoice(Long invoiceId, PosCheckoutRequest request) {
        Map<String, Object> result = new HashMap<>();

        try {
            // Kiểm tra hóa đơn tồn tại và đang pending
            String checkSql = "SELECT status, invoice_code FROM Invoice WHERE id_invoice = ?";
            Map<String, Object> invoiceInfo = jdbcTemplate.queryForMap(checkSql, invoiceId);
            String status = (String) invoiceInfo.get("status");
            String invoiceCode = (String) invoiceInfo.get("invoice_code");

            if (!"pending".equals(status)) {
                result.put("success", false);
                result.put("message", "Chỉ có thể cập nhật hóa đơn đang chờ thanh toán");
                return result;
            }

            log.info("📝 Bắt đầu cập nhật hóa đơn: {} (ID: {})", invoiceCode, invoiceId);

            // 1. Hoàn trả số lượng sản phẩm cũ vào kho
            String oldItemsSql = "SELECT id_product_detail, quantity FROM Invoice_Detail WHERE id_invoice = ?";
            List<Map<String, Object>> oldItems = jdbcTemplate.queryForList(oldItemsSql, invoiceId);

            for (Map<String, Object> item : oldItems) {
                Long productDetailId = ((Number) item.get("id_product_detail")).longValue();
                Integer quantity = (Integer) item.get("quantity");

                jdbcTemplate.update(
                        "UPDATE Products_Detail SET quantity = quantity + ? WHERE id_product_detail = ?",
                        quantity,
                        productDetailId
                );
                log.info("↩️ Hoàn trả {} sản phẩm (ID: {}) vào kho", quantity, productDetailId);
            }

            // 2. Xóa chi tiết hóa đơn cũ
            jdbcTemplate.update("DELETE FROM Invoice_Detail WHERE id_invoice = ?", invoiceId);

            // 3. Tính toán và thêm chi tiết mới
            List<PosCheckoutRequest.Item> items = request.getItems();
            if (items == null || items.isEmpty()) {
                result.put("success", false);
                result.put("message", "Giỏ hàng trống");
                return result;
            }

            BigDecimal lineTotal = BigDecimal.ZERO;
            for (PosCheckoutRequest.Item item : items) {
                ProductSnapshot snapshot = loadProductSnapshot(item.getProductDetailId());
                if (snapshot == null) {
                    throw new IllegalArgumentException("Không tìm thấy sản phẩm với mã chi tiết " + item.getProductDetailId());
                }
                if (snapshot.quantity() < item.getQuantity()) {
                    throw new IllegalArgumentException("Sản phẩm " + snapshot.name() + " chỉ còn " + snapshot.quantity() + " sản phẩm trong kho");
                }

                BigDecimal unitPrice = item.getUnitPrice() != null ? item.getUnitPrice() : snapshot.price();
                BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()));
                lineTotal = lineTotal.add(lineAmount);

                // Insert invoice detail (trigger sẽ tự trừ kho)
                jdbcTemplate.update(
                        "INSERT INTO Invoice_Detail (id_invoice, id_product_detail, quantity, unit_price, line_total, status) " +
                                "VALUES (?, ?, ?, ?, ?, 'confirmed')",
                        invoiceId,
                        item.getProductDetailId(),
                        item.getQuantity(),
                        unitPrice,
                        lineAmount
                );
            }

            // 4. Tính lại tổng tiền với voucher
            VoucherSelection voucher = applyVoucher(request.getVoucherId(), lineTotal);
            BigDecimal voucherDiscount = voucher != null ? voucher.discount() : BigDecimal.ZERO;
            BigDecimal shippingFee = request.isDelivery() ? DEFAULT_SHIP_FEE : BigDecimal.ZERO;
            BigDecimal totalAmount = lineTotal.subtract(voucherDiscount).add(shippingFee);
            if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
                totalAmount = BigDecimal.ZERO;
            }

            // 5. Cập nhật invoice
            Long voucherId = voucher != null ? voucher.voucher().id() : null;

            // Đảm bảo số điện thoại không null (column không cho phép null)
            String recipientPhone = firstNonBlank(request.getRecipientPhone(), SHOP_PHONE);
            String recipientName = firstNonBlank(request.getRecipientName(), "Khách lẻ");
            String recipientEmail = request.getRecipientEmail() != null ? request.getRecipientEmail() : "";
            String recipientAddress = request.getRecipientAddress() != null ? request.getRecipientAddress() : "";
            String note = request.getNote() != null ? request.getNote() : "";

            jdbcTemplate.update(
                    "UPDATE Invoice SET total_amount = ?, line_total = ?, shipping_fee = ?, voucher_id = ?, " +
                            "recipient_name = ?, number_phone = ?, email = ?, address = ?, note = ? " +
                            "WHERE id_invoice = ?",
                    totalAmount,
                    lineTotal,
                    shippingFee,
                    voucherId,
                    recipientName,
                    recipientPhone,
                    recipientEmail,
                    recipientAddress,
                    note,
                    invoiceId
            );

            // 6. Cập nhật payment - xử lý theo phương thức thanh toán
            String paymentMethod = defaultPaymentMethod(request.getPaymentMethod());
            String paymentStatus = "bank_transfer".equals(paymentMethod) ? "pending" : "completed";

            jdbcTemplate.update(
                    "UPDATE Payments SET amount = ?, payment_method = ?, status = ? WHERE invoice_id = ?",
                    totalAmount,
                    paymentMethod,
                    paymentStatus,
                    invoiceId
            );

            // 7. Nếu thanh toán tiền mặt (completed), cập nhật invoice status thành delivered
            if ("completed".equals(paymentStatus)) {
                jdbcTemplate.update(
                        "UPDATE Invoice SET status = 'delivered' WHERE id_invoice = ?",
                        invoiceId
                );
                log.info("✅ Đơn hàng {} đã được thanh toán tiền mặt - chuyển sang trạng thái 'delivered'", invoiceCode);
            }

            log.info("✅ Đã cập nhật hóa đơn: {} với tổng tiền mới: {}, phương thức: {}", invoiceCode, totalAmount, paymentMethod);

            // 8. Tạo QR code mới nếu là bank_transfer
            String qrCodeUrl = null;
            if ("bank_transfer".equals(paymentMethod)) {
                try {
                    qrCodeUrl = vnpayService.generateVietQR(
                            totalAmount.longValue(),
                            "Thanh toan hoa don " + invoiceCode
                    );
                } catch (Exception e) {
                    log.error("Failed to generate QR code: {}", e.getMessage());
                }
            }

            result.put("success", true);
            result.put("message", "Đã cập nhật hóa đơn thành công");
            result.put("invoiceId", invoiceId);
            result.put("invoiceCode", invoiceCode);
            result.put("totalAmount", totalAmount);
            result.put("lineTotal", lineTotal);
            result.put("voucherDiscount", voucherDiscount);
            result.put("shippingFee", shippingFee);
            result.put("qrCodeUrl", qrCodeUrl);
            result.put("paymentMethod", paymentMethod);
            result.put("requiresPayment", "bank_transfer".equals(paymentMethod));

            if (voucher != null) {
                result.put("voucherId", voucher.voucher().id());
                result.put("voucherCode", voucher.voucher().code());
            }

        } catch (Exception e) {
            log.error("❌ Lỗi khi cập nhật hóa đơn: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("message", "Lỗi khi cập nhật hóa đơn: " + e.getMessage());
        }

        return result;
    }

    /**
     * Escape HTML để tránh XSS
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * Lấy thông tin promotion cho product detail
     */
    public Map<String, Object> getPromotionInfo(Long productDetailId) {
        Map<String, Object> result = new HashMap<>();
        try {
            String promoQuery =
                    "SELECT p.promotion_id, p.promotion_type, p.discount_value, p.description " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            List<Map<String, Object>> promoResults = jdbcTemplate.query(promoQuery,
                    new Object[]{productDetailId},
                    (rs, rowNum) -> {
                        Map<String, Object> promo = new HashMap<>();
                        promo.put("id", rs.getObject("promotion_id"));
                        promo.put("type", rs.getString("promotion_type"));
                        promo.put("value", rs.getBigDecimal("discount_value"));
                        promo.put("description", rs.getString("description"));
                        return promo;
                    });

            if (promoResults != null && !promoResults.isEmpty()) {
                return promoResults.get(0);
            }
        } catch (Exception e) {
            log.error("Error getting promotion info for productDetailId {}: {}", productDetailId, e.getMessage());
        }
        return null;
    }

    /**
     * Tính giá sau khi áp dụng promotion
     */
    public BigDecimal computeDiscountedPrice(BigDecimal basePrice, String promotionType, BigDecimal discountValue) {
        if (basePrice == null || promotionType == null || discountValue == null) {
            return basePrice;
        }

        try {
            if ("percentage".equalsIgnoreCase(promotionType)) {
                BigDecimal hundred = new BigDecimal("100");
                BigDecimal factor = hundred.subtract(discountValue).max(BigDecimal.ZERO)
                        .divide(hundred, 2, RoundingMode.HALF_UP);
                return basePrice.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(promotionType)) {
                BigDecimal minimumPrice = new BigDecimal("100000"); // 100k
                BigDecimal discountedPrice = basePrice.subtract(discountValue);

                // Nếu giá sau giảm < 100k, không áp dụng khuyến mãi
                if (discountedPrice.compareTo(minimumPrice) < 0) {
                    log.warn("⚠️ Không áp dụng khuyến mãi fixed_amount: Giá sản phẩm ({}) - Giảm ({}) = {} < {}",
                            basePrice, discountValue, discountedPrice, minimumPrice);
                    return basePrice; // Trả về giá gốc
                }

                return discountedPrice.setScale(2, RoundingMode.HALF_UP);
            }
            // buy_x_get_y không thay đổi giá, chỉ tặng thêm sản phẩm
            return basePrice;
        } catch (Exception e) {
            log.error("Error computing discounted price: {}", e.getMessage());
            return basePrice;
        }
    }
}
