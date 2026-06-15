package com.example.datn_meta.Controller;
import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Repository.SizeRepository;
import com.example.datn_meta.Repository.ColorRepository;
import com.example.datn_meta.Repository.ProductsRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.BrandRepository;
import com.example.datn_meta.Repository.TypeRepository;
import com.example.datn_meta.Repository.CategoryRepository;
import com.example.datn_meta.Repository.PromotionRepository;
import com.example.datn_meta.Repository.PromotionDetailRepository;
import com.example.datn_meta.Repository.CustomerRepository;
import com.example.datn_meta.Repository.AddressRepository;
import com.example.datn_meta.Service.CustomerService;
import com.example.datn_meta.Service.EmailService;
import com.example.datn_meta.Service.ContactService;
import com.example.datn_meta.Service.ContactMessageService;
import com.example.datn_meta.Entity.ContactMessage;
import com.example.datn_meta.Entity.Contact;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.propertyeditors.CustomDateEditor;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.security.Principal;
import java.text.SimpleDateFormat;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin")
public class AdminController {
    @Autowired
    private Environment environment;
    @Autowired
    private UserDao userDao;

    @Autowired
    private SizeRepository sizeRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private ProductsRepository productsRepository;

    @Autowired
    private ProductDetailRepository productDetailRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TypeRepository typeRepository;

    @Autowired
    private PromotionRepository promotionRepository;
    @Autowired
    private com.example.datn_meta.Repository.ImagesRepository imagesRepository;
    // productDetailRepository no longer required after switching to productsRepository.sumQuantity

    @Autowired
    private PromotionDetailRepository promotionDetailRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private ContactService contactService;

    @Autowired
    private ContactMessageService contactMessageService;

    @Autowired
    private com.example.datn_meta.Repository.InvoiceRepository invoiceRepository;

    @Autowired
    private com.example.datn_meta.Repository.InvoiceDetailRepository invoiceDetailRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        dateFormat.setLenient(false);
        binder.registerCustomEditor(java.util.Date.class, new CustomDateEditor(dateFormat, true));
    }

    // Truy cập trang quản trị
    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    public String dashboard(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate fromDate,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate toDate,
            Model model, Principal principal) {
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        }

        // Tính doanh thu theo thời gian
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.LocalDateTime startOfDay = now.toLocalDate().atStartOfDay();
        java.time.LocalDateTime startOfWeek = now.toLocalDate().minusDays(now.getDayOfWeek().getValue() - 1).atStartOfDay();
        java.time.LocalDateTime startOfMonth = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
        java.time.LocalDateTime startOfYear = now.toLocalDate().withDayOfYear(1).atStartOfDay();

        // Load tất cả invoice details với eager fetch để tránh lazy loading
        List<InvoiceDetail> allDetails = invoiceDetailRepository.findAllDeliveredWithInvoiceAndProduct();

        // Tính doanh thu từ Invoice.totalAmount
        // Group InvoiceDetail theo invoice để lấy tổng tiền từ Invoice.totalAmount
        // và ngày từ InvoiceDetail.createDate đầu tiên
        Map<Long, BigDecimal> invoiceTotals = new HashMap<>();
        Map<Long, java.time.LocalDateTime> invoiceDates = new HashMap<>();

        for (InvoiceDetail detail : allDetails) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();

            // Lưu totalAmount của invoice (chỉ lấy 1 lần)
            if (!invoiceTotals.containsKey(invoiceId)) {
                invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
            }

            // Lưu createDate đầu tiên (ngày tạo đơn hàng)
            if (!invoiceDates.containsKey(invoiceId)) {
                invoiceDates.put(invoiceId, detail.getCreateDate());
            }
        }

        // Doanh thu hôm nay
        BigDecimal revenueToday = invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && invoiceDate.isAfter(startOfDay);
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Doanh thu tuần này
        BigDecimal revenueWeek = invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && invoiceDate.isAfter(startOfWeek);
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Doanh thu tháng này
        BigDecimal revenueMonth = invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && invoiceDate.isAfter(startOfMonth);
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Doanh thu năm này
        BigDecimal revenueYear = invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && invoiceDate.isAfter(startOfYear);
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Top sản phẩm bán được nhiều nhất (tính từ đơn hàng đã xác nhận, đang vận chuyển, và đã giao)
        // Lọc theo thời gian nếu có fromDate và toDate
        Map<Long, Integer> productSales = new HashMap<>();
        Map<Long, String> productNames = new HashMap<>();

        allDetails.stream()
                .filter(detail -> {
                    Invoice.InvoiceStatus status = detail.getInvoice().getStatus();
                    // Tính cả đơn hàng đã xác nhận, đang vận chuyển, và đã giao
                    boolean statusMatch = status == Invoice.InvoiceStatus.confirmed ||
                            status == Invoice.InvoiceStatus.shipping ||
                            status == Invoice.InvoiceStatus.delivered;

                    if (!statusMatch) return false;

                    // Lọc theo thời gian nếu có
                    if (fromDate != null || toDate != null) {
                        Invoice invoice = detail.getInvoice();
                        java.time.LocalDate deliveryDate = invoice.getDeliveryDate();
                        java.time.LocalDateTime transactionDate = invoice.getTransactionDate();
                        java.time.LocalDate invoiceDate = null;

                        if (deliveryDate != null) {
                            invoiceDate = deliveryDate;
                        } else if (transactionDate != null) {
                            invoiceDate = transactionDate.toLocalDate();
                        }

                        if (invoiceDate != null) {
                            if (fromDate != null && invoiceDate.isBefore(fromDate)) {
                                return false;
                            }
                            if (toDate != null && invoiceDate.isAfter(toDate)) {
                                return false;
                            }
                        } else {
                            // Nếu không có ngày, bỏ qua nếu có filter
                            if (fromDate != null || toDate != null) {
                                return false;
                            }
                        }
                    }

                    return true;
                })
                .forEach(detail -> {
                    ProductDetail productDetail = detail.getProductDetail();
                    Products product = productDetail.getProduct();
                    Long productId = product.getId();
                    String productName = product.getName();
                    int quantity = detail.getQuantity();
                    productSales.put(productId, productSales.getOrDefault(productId, 0) + quantity);
                    productNames.put(productId, productName);
                });

        List<Map<String, Object>> topProducts = productSales.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                .limit(3)
                .map(entry -> {
                    Map<String, Object> productInfo = new HashMap<>();
                    productInfo.put("id", entry.getKey());
                    productInfo.put("name", productNames.get(entry.getKey()));
                    productInfo.put("quantity", entry.getValue());
                    return productInfo;
                })
                .collect(Collectors.toList());

        // Thông tin shop (hardcode thông tin shop, không phải từ admin account)
        Map<String, String> shopInfo = new HashMap<>();
        shopInfo.put("name", "META SHOP");
        shopInfo.put("email", "meta.shop.officia@gmail.com"); // Email shop
        shopInfo.put("phone", "1900-1234"); // Hotline shop
        shopInfo.put("address", "Số 6, Trịnh Văn Bô, Phường Phương Canh, Quận Nam Từ Liêm, TP. Hà Nội"); // Địa chỉ shop ở Trịnh Văn Bô

        model.addAttribute("revenueToday", revenueToday);
        model.addAttribute("revenueWeek", revenueWeek);
        model.addAttribute("revenueMonth", revenueMonth);
        model.addAttribute("revenueYear", revenueYear);
        model.addAttribute("topProducts", topProducts);
        model.addAttribute("shopInfo", shopInfo);
        model.addAttribute("fromDate", fromDate);
        model.addAttribute("toDate", toDate);

        return "admin/dashboard";
    }

    // API để lấy chi tiết biến thể của sản phẩm bán chạy
    @GetMapping("/dashboard/product/{productId}/variants")
    @ResponseBody
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> getProductVariantsSales(@PathVariable Long productId) {
        // Lấy tất cả invoice details của sản phẩm này (đã xác nhận trở lên)
        List<InvoiceDetail> allDetails = invoiceDetailRepository.findAllDeliveredWithInvoiceAndProduct();

        // Tính số lượng bán được cho từng ProductDetail (biến thể)
        Map<Long, Integer> variantSales = new HashMap<>();
        Map<Long, Map<String, Object>> variantInfo = new HashMap<>();

        allDetails.stream()
                .filter(detail -> {
                    Invoice.InvoiceStatus status = detail.getInvoice().getStatus();
                    return (status == Invoice.InvoiceStatus.confirmed ||
                            status == Invoice.InvoiceStatus.shipping ||
                            status == Invoice.InvoiceStatus.delivered) &&
                            detail.getProductDetail().getProduct().getId().equals(productId);
                })
                .forEach(detail -> {
                    ProductDetail productDetail = detail.getProductDetail();
                    Long variantId = productDetail.getId();
                    int quantity = detail.getQuantity();

                    // Tính tổng số lượng bán được cho biến thể này
                    variantSales.put(variantId, variantSales.getOrDefault(variantId, 0) + quantity);

                    // Lưu thông tin biến thể (nếu chưa có)
                    if (!variantInfo.containsKey(variantId)) {
                        Map<String, Object> info = new HashMap<>();
                        info.put("id", variantId);
                        info.put("color", productDetail.getColor() != null ? productDetail.getColor().getName() : "N/A");
                        info.put("size", productDetail.getSize() != null ? productDetail.getSize().getName() : "N/A");
                        info.put("price", productDetail.getPrice());
                        variantInfo.put(variantId, info);
                    }
                });

        // Tạo danh sách biến thể với số lượng bán được, sắp xếp giảm dần
        List<Map<String, Object>> variants = variantSales.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                .map(entry -> {
                    Map<String, Object> variant = new HashMap<>(variantInfo.get(entry.getKey()));
                    variant.put("quantity", entry.getValue());
                    return variant;
                })
                .collect(Collectors.toList());

        // Lấy tên sản phẩm
        Optional<Products> productOpt = productsRepository.findById(productId);
        String productName = productOpt.map(Products::getName).orElse("Sản phẩm không xác định");

        Map<String, Object> response = new HashMap<>();
        response.put("productId", productId);
        response.put("productName", productName);
        response.put("variants", variants);
        response.put("totalVariants", variants.size());

        return ResponseEntity.ok(response);
    }

    // API để lấy top products theo filter thời gian (không reload trang)
    @GetMapping("/dashboard/api/top-products")
    @ResponseBody
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> getTopProducts(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate fromDate,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate toDate) {

        // Load tất cả invoice details với eager fetch
        List<InvoiceDetail> allDetails = invoiceDetailRepository.findAllDeliveredWithInvoiceAndProduct();

        // Top sản phẩm bán được nhiều nhất
        Map<Long, Integer> productSales = new HashMap<>();
        Map<Long, String> productNames = new HashMap<>();

        allDetails.stream()
                .filter(detail -> {
                    Invoice.InvoiceStatus status = detail.getInvoice().getStatus();
                    boolean statusMatch = status == Invoice.InvoiceStatus.confirmed ||
                            status == Invoice.InvoiceStatus.shipping ||
                            status == Invoice.InvoiceStatus.delivered;

                    if (!statusMatch) return false;

                    // Lọc theo thời gian nếu có
                    if (fromDate != null || toDate != null) {
                        Invoice invoice = detail.getInvoice();
                        java.time.LocalDate deliveryDate = invoice.getDeliveryDate();
                        java.time.LocalDateTime transactionDate = invoice.getTransactionDate();
                        java.time.LocalDate invoiceDate = null;

                        if (deliveryDate != null) {
                            invoiceDate = deliveryDate;
                        } else if (transactionDate != null) {
                            invoiceDate = transactionDate.toLocalDate();
                        }

                        if (invoiceDate != null) {
                            if (fromDate != null && invoiceDate.isBefore(fromDate)) {
                                return false;
                            }
                            if (toDate != null && invoiceDate.isAfter(toDate)) {
                                return false;
                            }
                        } else {
                            if (fromDate != null || toDate != null) {
                                return false;
                            }
                        }
                    }

                    return true;
                })
                .forEach(detail -> {
                    ProductDetail productDetail = detail.getProductDetail();
                    Products product = productDetail.getProduct();
                    Long productId = product.getId();
                    String productName = product.getName();
                    int quantity = detail.getQuantity();
                    productSales.put(productId, productSales.getOrDefault(productId, 0) + quantity);
                    productNames.put(productId, productName);
                });

        List<Map<String, Object>> topProducts = productSales.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                .limit(3)
                .map(entry -> {
                    Map<String, Object> productInfo = new HashMap<>();
                    productInfo.put("id", entry.getKey());
                    productInfo.put("name", productNames.get(entry.getKey()));
                    productInfo.put("quantity", entry.getValue());
                    return productInfo;
                })
                .collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        response.put("topProducts", topProducts);
        response.put("fromDate", fromDate != null ? fromDate.toString() : null);
        response.put("toDate", toDate != null ? toDate.toString() : null);

        return ResponseEntity.ok(response);
    }

    @Autowired
    private com.example.datn_meta.Service.StaffStatisticsService staffStatisticsService;

    @GetMapping("/pos")
    public String pos(Model model, Principal principal) {
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
            model.addAttribute("currentUser", user);
            // Lấy thống kê thực từ database
            com.example.datn_meta.dto.StaffStatisticsDto stats = staffStatisticsService.getStaffStatistics(user.getUserId());
            model.addAttribute("stats", stats);
        }
        // Add POS data
        model.addAttribute("shopName", com.example.datn_meta.Service.PosService.SHOP_NAME);
        model.addAttribute("shopAddress", com.example.datn_meta.Service.PosService.SHOP_ADDRESS);
        model.addAttribute("shopPhone", com.example.datn_meta.Service.PosService.SHOP_PHONE);
        model.addAttribute("shipFee", com.example.datn_meta.Service.PosService.DEFAULT_SHIP_FEE);
        return "admin/pos";
    }

    @GetMapping("/under-development")
    public String underDevelopment(Model model, Principal principal) {
        // Redirect to POS page
        return "redirect:/admin/pos";
    }
    @GetMapping({"/user", "/user-info"})
    public String userInfo(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            Model model, Principal principal) {
        try {
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            } else {
                model.addAttribute("fullName", "");
            }

            // Chỉ lấy danh sách khách hàng (USER) và loại bỏ "Khách lẻ"
            // Sử dụng Native Query để tránh lỗi enum khi database có giá trị 'user' thay vì 'USER'
            String sql = "SELECT user_id, full_name, email, phone_number, password, gender, date_of_birth, address, role, provider, provider_id, created_at " +
                    "FROM Users " +
                    "WHERE UPPER(role) = 'USER' " +
                    "AND (full_name NOT LIKE N'%Khách lẻ%' OR full_name IS NULL) " +
                    "AND (email NOT LIKE '%@pos.local%' OR email IS NULL) " +
                    "ORDER BY created_at DESC";

            List<Users> customerUsers = jdbcTemplate.query(sql, (rs, rowNum) -> {
                Users u = new Users();
                u.setUserId(rs.getLong("user_id"));
                u.setFullName(rs.getString("full_name"));
                u.setEmail(rs.getString("email"));
                u.setPhoneNumber(rs.getString("phone_number"));
                u.setPassword(rs.getString("password"));
                u.setGender(rs.getString("gender"));
                u.setAddress(rs.getString("address"));
                u.setProvider(rs.getString("provider"));
                u.setProviderId(rs.getString("provider_id"));
                // Xử lý role - convert sang uppercase trước khi parse enum
                String roleStr = rs.getString("role");
                if (roleStr != null) {
                    try {
                        u.setRole(Users.Role.valueOf(roleStr.toUpperCase()));
                    } catch (IllegalArgumentException e) {
                        u.setRole(Users.Role.USER); // Default to USER if invalid
                    }
                }
                // Xử lý date
                java.sql.Date dob = rs.getDate("date_of_birth");
                if (dob != null) {
                    u.setDateOfBirth(dob);
                }
                java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
                if (createdAt != null) {
                    u.setCreatedAt(createdAt.toLocalDateTime());
                }
                return u;
            });

            // Filter by search query
            if (q != null && !q.trim().isEmpty()) {
                String searchTerm = q.trim().toLowerCase();
                customerUsers = customerUsers.stream()
                        .filter(u ->
                                (u.getFullName() != null && u.getFullName().toLowerCase().contains(searchTerm)) ||
                                        (u.getEmail() != null && u.getEmail().toLowerCase().contains(searchTerm)) ||
                                        (u.getPhoneNumber() != null && u.getPhoneNumber().contains(searchTerm))
                        )
                        .collect(Collectors.toList());
            }

            // Filter by gender
            if (gender != null && !gender.trim().isEmpty()) {
                String genderFilter = gender.trim().toLowerCase();
                customerUsers = customerUsers.stream()
                        .filter(u -> {
                            if (u.getGender() == null) return false;
                            return u.getGender().toLowerCase().equals(genderFilter);
                        })
                        .collect(Collectors.toList());
            }

            // Tạo Map để lưu địa chỉ theo User ID
            Map<Long, String> addressMap = new HashMap<>();
            // Tạo Map để lưu trạng thái theo User ID
            Map<Long, String> statusMap = new HashMap<>();
            List<Users> filteredUsers = new ArrayList<>();

            for (Users u : customerUsers) {
                // Tìm Customer từ User
                Optional<Customers> customerOpt = customerRepository.findByUser_UserId(u.getUserId());
                String userStatus = "active";

                if (customerOpt.isPresent()) {
                    Customers customer = customerOpt.get();
                    // Lấy trạng thái từ Customer
                    userStatus = customer.getStatus() != null ? customer.getStatus().name() : "active";

                    // Filter by status
                    if (status != null && !status.trim().isEmpty()) {
                        if (!userStatus.equalsIgnoreCase(status.trim())) {
                            continue; // Skip this user if status doesn't match
                        }
                    }

                    // Lấy địa chỉ mặc định hoặc địa chỉ đầu tiên
                    Optional<Addresses> defaultAddress = addressRepository.findFirstByCustomer_IdAndIsDefaultTrue(customer.getId());
                    if (defaultAddress.isEmpty()) {
                        // Nếu không có địa chỉ mặc định, lấy địa chỉ đầu tiên
                        List<Addresses> addresses = addressRepository.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());
                        if (!addresses.isEmpty()) {
                            defaultAddress = Optional.of(addresses.get(0));
                        }
                    }

                    // Format địa chỉ
                    if (defaultAddress.isPresent()) {
                        Addresses addr = defaultAddress.get();
                        String addressText = buildAddressText(addr);
                        addressMap.put(u.getUserId(), addressText);
                    } else {
                        // Nếu không có địa chỉ trong bảng Addresses, dùng địa chỉ từ Users.address
                        addressMap.put(u.getUserId(), u.getAddress() != null ? u.getAddress() : "-");
                    }
                } else {
                    // Nếu không có Customer, dùng địa chỉ từ Users.address và status mặc định
                    addressMap.put(u.getUserId(), u.getAddress() != null ? u.getAddress() : "-");
                    userStatus = "active";

                    // Filter by status - if no customer, check if filter is for inactive
                    if (status != null && !status.trim().isEmpty()) {
                        if (!userStatus.equalsIgnoreCase(status.trim())) {
                            continue; // Skip this user if status doesn't match
                        }
                    }
                }

                statusMap.put(u.getUserId(), userStatus);
                filteredUsers.add(u);
            }

            // Sort: active trước, rồi mới nhất trước (theo createdAt DESC)
            filteredUsers.sort((u1, u2) -> {
                String status1 = statusMap.get(u1.getUserId());
                String status2 = statusMap.get(u2.getUserId());

                // Active trước inactive
                if ("active".equals(status1) && !"active".equals(status2)) {
                    return -1;
                }
                if (!"active".equals(status1) && "active".equals(status2)) {
                    return 1;
                }

                // Trong cùng status, mới nhất trước (createdAt DESC)
                if (u1.getCreatedAt() != null && u2.getCreatedAt() != null) {
                    return u2.getCreatedAt().compareTo(u1.getCreatedAt());
                }
                if (u1.getCreatedAt() != null) return -1;
                if (u2.getCreatedAt() != null) return 1;
                return 0;
            });

            // Pagination: 15 items per page
            int pageSize = 15;
            int totalItems = filteredUsers.size();
            int totalPages = totalItems > 0 ? (int) Math.ceil((double) totalItems / pageSize) : 1;

            // Validate page number
            if (page < 0) page = 0;
            if (totalPages > 0 && page >= totalPages) page = totalPages - 1;

            // Calculate pagination
            List<Users> pagedUsers;
            if (totalItems == 0) {
                pagedUsers = new ArrayList<>();
            } else {
                int start = page * pageSize;
                int end = Math.min(start + pageSize, totalItems);
                pagedUsers = filteredUsers.subList(start, end);
            }

            // Create Page object
            Pageable pageable = PageRequest.of(page, pageSize);
            Page<Users> userPage = new PageImpl<>(pagedUsers, pageable, totalItems);

            model.addAttribute("users", pagedUsers);
            model.addAttribute("userPage", userPage);
            model.addAttribute("addressMap", addressMap);
            model.addAttribute("statusMap", statusMap);
            model.addAttribute("q", q != null ? q : ""); // Preserve search query
            model.addAttribute("gender", gender != null ? gender : ""); // Preserve gender filter
            model.addAttribute("status", status != null ? status : ""); // Preserve status filter
            model.addAttribute("currentPage", page);
            model.addAttribute("totalPages", totalPages);

            // Calculate pagination range for display
            List<Integer> pageNumbers = new ArrayList<>();
            if (totalPages > 0) {
                int startPage = Math.max(0, page - 2);
                int endPage = Math.min(totalPages - 1, page + 2);
                for (int i = startPage; i <= endPage; i++) {
                    pageNumbers.add(i);
                }
            }
            model.addAttribute("pageNumbers", pageNumbers);

            return "admin/user";
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("Error in userInfo: " + e.getMessage());
            model.addAttribute("error", "Có lỗi xảy ra: " + e.getMessage());
            return "admin/user";
        }
    }

    // Helper method để format địa chỉ từ Addresses (xuống dòng sau ward/xã)
    private String buildAddressText(Addresses a) {
        if (a == null) return "-";
        String street = a.getStreet() == null ? "" : a.getStreet();
        String ward = a.getWard() == null ? "" : a.getWard();
        String district = (a.getDistrict() == null || a.getDistrict().isBlank())
                ? "" : a.getDistrict();
        String city = a.getCity() == null ? "" : a.getCity();

        // Format: street, ward<br>district, city
        if (district.isEmpty()) {
            return street + ", " + ward + "<br>" + city;
        } else {
            return street + ", " + ward + "<br>" + district + ", " + city;
        }
    }

    // API endpoint để toggle status
    @PostMapping("/user/{id}/toggle-status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleUserStatus(@PathVariable Long id) {
        try {
            System.out.println("toggleUserStatus called for user ID: " + id);

            // Get user first
            Optional<Users> userOpt = userDao.findById(id);
            if (userOpt.isEmpty()) {
                System.out.println("User not found for ID: " + id);
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "Không tìm thấy người dùng với ID: " + id);
                return ResponseEntity.badRequest().body(response);
            }

            Users user = userOpt.get();

            // Get or create customer - this ensures customer always exists
            Customers customer = customerService.getOrCreateFor(user);
            System.out.println("Customer found/created. Current status: " + customer.getStatus());

            // Toggle status
            if (customer.getStatus() == Customers.Status.active) {
                customer.setStatus(Customers.Status.inactive);
                System.out.println("Changing status to: inactive");
            } else {
                customer.setStatus(Customers.Status.active);
                System.out.println("Changing status to: active");
            }

            customerRepository.save(customer);
            System.out.println("Status updated successfully");

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("status", customer.getStatus().name());
            response.put("statusText", customer.getStatus() == Customers.Status.active ? "Hoạt động" : "Không hoạt động");

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("Error in toggleUserStatus: " + e.getMessage());
            e.printStackTrace();
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "Lỗi: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    @PostMapping("/staff/{id}/toggle-status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> toggleStaffStatus(@PathVariable Long id) {
        try {
            System.out.println("toggleStaffStatus called for staff ID: " + id);

            // Get user first
            Optional<Users> userOpt = userDao.findById(id);
            if (userOpt.isEmpty()) {
                System.out.println("Staff not found for ID: " + id);
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "Không tìm thấy nhân viên với ID: " + id);
                return ResponseEntity.badRequest().body(response);
            }

            Users user = userOpt.get();

            // Verify this is a STAFF user
            if (user.getRole() != Users.Role.STAFF) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "Người dùng này không phải là nhân viên");
                return ResponseEntity.badRequest().body(response);
            }

            // Get or create customer - this ensures customer always exists
            Customers customer = customerService.getOrCreateFor(user);
            System.out.println("Customer found/created. Current status: " + customer.getStatus());

            // Toggle status
            if (customer.getStatus() == Customers.Status.active) {
                customer.setStatus(Customers.Status.inactive);
                System.out.println("Changing status to: inactive");
            } else {
                customer.setStatus(Customers.Status.active);
                System.out.println("Changing status to: active");
            }

            customerRepository.save(customer);
            System.out.println("Status updated successfully");

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("status", customer.getStatus().name());
            response.put("statusText", customer.getStatus() == Customers.Status.active ? "Hoạt động" : "Không hoạt động");

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("Error in toggleStaffStatus: " + e.getMessage());
            e.printStackTrace();
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "Lỗi: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    // API endpoint để lấy thông tin staff theo ID (JSON)
    @GetMapping("/staff/{id}/api")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getStaffById(@PathVariable Long id) {
        // Sử dụng JdbcTemplate để tránh lỗi enum khi database có 'staff' thay vì 'STAFF'
        String sql = "SELECT user_id, full_name, email, phone_number, gender, date_of_birth, address, role " +
                "FROM Users WHERE user_id = ?";

        List<Map<String, Object>> results = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new HashMap<>();
            row.put("userId", rs.getLong("user_id"));
            row.put("fullName", rs.getString("full_name"));
            row.put("email", rs.getString("email"));
            row.put("phoneNumber", rs.getString("phone_number"));
            row.put("gender", rs.getString("gender"));
            row.put("dateOfBirth", rs.getDate("date_of_birth"));
            row.put("address", rs.getString("address"));
            // Xử lý role - convert sang uppercase
            String roleStr = rs.getString("role");
            row.put("role", roleStr != null ? roleStr.toUpperCase() : "STAFF");
            return row;
        }, id);

        if (results.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Map<String, Object> response = results.get(0);

        // Verify this is a STAFF user
        String role = (String) response.get("role");
        if (!"STAFF".equalsIgnoreCase(role)) {
            return ResponseEntity.badRequest().build();
        }

        // Tìm địa chỉ từ bảng Addresses (qua Customers)
        Optional<Customers> customerOpt = customerRepository.findByUser_UserId(id);
        if (customerOpt.isPresent()) {
            Customers customer = customerOpt.get();
            // Lấy địa chỉ mặc định hoặc địa chỉ đầu tiên
            Optional<Addresses> defaultAddress = addressRepository.findFirstByCustomer_IdAndIsDefaultTrue(customer.getId());
            if (defaultAddress.isEmpty()) {
                List<Addresses> addresses = addressRepository.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());
                if (!addresses.isEmpty()) {
                    defaultAddress = Optional.of(addresses.get(0));
                }
            }

            if (defaultAddress.isPresent()) {
                Addresses addr = defaultAddress.get();
                // Format địa chỉ: street, ward, district, city
                String formattedAddress = addr.getStreet() + ", " + addr.getWard() + ", " +
                        (addr.getDistrict() != null && !addr.getDistrict().isBlank() ? addr.getDistrict() + ", " : "") +
                        addr.getCity();
                response.put("address", formattedAddress);
                // Thêm thông tin chi tiết để parse
                response.put("addressDetails", Map.of(
                        "street", addr.getStreet() != null ? addr.getStreet() : "",
                        "ward", addr.getWard() != null ? addr.getWard() : "",
                        "district", addr.getDistrict() != null ? addr.getDistrict() : "",
                        "city", addr.getCity() != null ? addr.getCity() : ""
                ));
            }
        }

        return ResponseEntity.ok(response);
    }

    @PostMapping("/staff/{id}")
    public String updateStaff(@PathVariable Long id,
                              @ModelAttribute("user") Users form,
                              @RequestParam(required = false) String address,
                              @RequestParam(required = false) String userId,
                              @RequestParam(required = false) String dateOfBirth) {
        try {
            System.out.println("=== updateStaff called ===");
            System.out.println("ID: " + id);
            System.out.println("Address param: " + address);
            System.out.println("UserId param: " + userId);
            System.out.println("DateOfBirth param (String): " + dateOfBirth);
            System.out.println("Form fullName: " + form.getFullName());
            System.out.println("Form email: " + form.getEmail());
            System.out.println("Form phoneNumber: " + form.getPhoneNumber());
            System.out.println("Form gender: " + form.getGender());

            Users db = userDao.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Invalid staff id: " + id));

            // Verify this is a STAFF user
            if (db.getRole() != Users.Role.STAFF) {
                System.out.println("ERROR: User is not a staff member. Role: " + db.getRole());
                throw new IllegalArgumentException("User is not a staff member");
            }

            // Nếu chỉ cập nhật địa chỉ (từ form sửa địa chỉ)
            if (address != null && (form.getFullName() == null || form.getFullName().trim().isEmpty())
                    && (form.getEmail() == null || form.getEmail().trim().isEmpty())) {
                System.out.println("Updating only address: " + address);
                db.setAddress(address);
                userDao.save(db);
                System.out.println("Address updated successfully");
                return "redirect:/admin/staff-info?updated=" + id;
            }

            // Cập nhật các trường khác (từ form sửa thông tin staff)
            // Chỉ cập nhật các trường không null để tránh làm mất dữ liệu
            boolean hasUpdates = false;

            if (form.getFullName() != null && !form.getFullName().trim().isEmpty()) {
                System.out.println("Updating fullName: " + form.getFullName());
                db.setFullName(form.getFullName());
                hasUpdates = true;
            }
            if (form.getEmail() != null && !form.getEmail().trim().isEmpty()) {
                System.out.println("Updating email: " + form.getEmail());
                db.setEmail(form.getEmail());
                hasUpdates = true;
            }
            if (form.getPhoneNumber() != null && !form.getPhoneNumber().trim().isEmpty()) {
                System.out.println("Updating phoneNumber: " + form.getPhoneNumber());
                db.setPhoneNumber(form.getPhoneNumber());
                hasUpdates = true;
            }
            if (form.getGender() != null && !form.getGender().trim().isEmpty()) {
                System.out.println("Updating gender: " + form.getGender());
                db.setGender(form.getGender());
                hasUpdates = true;
            }
            if (form.getAddress() != null) {
                System.out.println("Updating address: " + form.getAddress());
                db.setAddress(form.getAddress());
                hasUpdates = true;
            }

            // Parse dateOfBirth from String to Date
            if (dateOfBirth != null && !dateOfBirth.trim().isEmpty()) {
                try {
                    System.out.println("Parsing dateOfBirth: " + dateOfBirth);
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd");
                    java.util.Date parsedDate = sdf.parse(dateOfBirth);
                    System.out.println("Parsed date: " + parsedDate);
                    db.setDateOfBirth(parsedDate);
                    hasUpdates = true;
                } catch (java.text.ParseException e) {
                    System.err.println("Error parsing dateOfBirth: " + dateOfBirth + " - " + e.getMessage());
                    // Try alternative format DD/MM/YYYY if needed
                    try {
                        java.text.SimpleDateFormat sdf2 = new java.text.SimpleDateFormat("dd/MM/yyyy");
                        java.util.Date parsedDate = sdf2.parse(dateOfBirth);
                        db.setDateOfBirth(parsedDate);
                        hasUpdates = true;
                    } catch (java.text.ParseException e2) {
                        System.err.println("Failed to parse dateOfBirth with both formats");
                    }
                }
            }

            if (!hasUpdates) {
                System.out.println("WARNING: No fields to update");
            }

            // ❌ KHÔNG đụng vào password, provider, providerId, createdAt, role
            // db.setPassword(...);  // bỏ qua
            // db.setProvider(...);  // bỏ qua
            // db.setProviderId(...); // bỏ qua
            // db.setCreatedAt(...); // bỏ qua
            // db.setRole(...); // bỏ qua - không cho phép thay đổi role từ trang này

            System.out.println("Saving user...");
            userDao.save(db);
            System.out.println("User saved successfully!");
            return "redirect:/admin/staff-info?updated=" + id;
        } catch (Exception e) {
            System.err.println("ERROR in updateStaff: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }

    @GetMapping({"/staff", "/staff-info"})
    public String staffInfo(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            Model model, Principal principal) {
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        }

        // Chỉ lấy danh sách nhân viên (STAFF)
        List<Users> staffUsers = userDao.findByRole(Users.Role.STAFF);

        // Filter by search query
        if (q != null && !q.trim().isEmpty()) {
            String searchTerm = q.trim().toLowerCase();
            staffUsers = staffUsers.stream()
                    .filter(u ->
                            (u.getFullName() != null && u.getFullName().toLowerCase().contains(searchTerm)) ||
                                    (u.getEmail() != null && u.getEmail().toLowerCase().contains(searchTerm)) ||
                                    (u.getPhoneNumber() != null && u.getPhoneNumber().contains(searchTerm))
                    )
                    .collect(Collectors.toList());
        }

        // Filter by gender
        if (gender != null && !gender.trim().isEmpty()) {
            String genderFilter = gender.trim().toLowerCase();
            staffUsers = staffUsers.stream()
                    .filter(u -> {
                        if (u.getGender() == null) return false;
                        return u.getGender().toLowerCase().equals(genderFilter);
                    })
                    .collect(Collectors.toList());
        }

        // Tạo Map để lưu địa chỉ theo User ID
        Map<Long, String> addressMap = new HashMap<>();
        // Tạo Map để lưu trạng thái theo User ID (tạm thời tất cả là active)
        Map<Long, String> statusMap = new HashMap<>();
        List<Users> filteredStaffs = new ArrayList<>();

        for (Users u : staffUsers) {
            // Tìm Customer từ User (nếu có - staff có thể từng là customer)
            Optional<Customers> customerOpt = customerRepository.findByUser_UserId(u.getUserId());
            String userStatus = "active";

            if (customerOpt.isPresent()) {
                Customers customer = customerOpt.get();
                // Lấy trạng thái từ Customer
                userStatus = customer.getStatus() != null ? customer.getStatus().name() : "active";

                // Filter by status
                if (status != null && !status.trim().isEmpty()) {
                    if (!userStatus.equalsIgnoreCase(status.trim())) {
                        continue; // Skip this user if status doesn't match
                    }
                }

                // Lấy địa chỉ mặc định hoặc địa chỉ đầu tiên
                Optional<Addresses> defaultAddress = addressRepository.findFirstByCustomer_IdAndIsDefaultTrue(customer.getId());
                if (defaultAddress.isEmpty()) {
                    List<Addresses> addresses = addressRepository.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());
                    if (!addresses.isEmpty()) {
                        defaultAddress = Optional.of(addresses.get(0));
                    }
                }

                // Format địa chỉ
                if (defaultAddress.isPresent()) {
                    Addresses addr = defaultAddress.get();
                    String addressText = buildAddressText(addr);
                    addressMap.put(u.getUserId(), addressText);
                } else {
                    addressMap.put(u.getUserId(), u.getAddress() != null ? u.getAddress() : "-");
                }
            } else {
                // Nếu không có Customer, dùng địa chỉ từ Users.address và status mặc định
                addressMap.put(u.getUserId(), u.getAddress() != null ? u.getAddress() : "-");
                userStatus = "active";

                // Filter by status - if no customer, check if filter is for inactive
                if (status != null && !status.trim().isEmpty()) {
                    if (!userStatus.equalsIgnoreCase(status.trim())) {
                        continue; // Skip this user if status doesn't match
                    }
                }
            }

            statusMap.put(u.getUserId(), userStatus);
            filteredStaffs.add(u);
        }

        // Sort: active trước, rồi mới nhất trước (theo createdAt DESC)
        filteredStaffs.sort((u1, u2) -> {
            String status1 = statusMap.get(u1.getUserId());
            String status2 = statusMap.get(u2.getUserId());

            // Active trước inactive
            if ("active".equals(status1) && !"active".equals(status2)) {
                return -1;
            }
            if (!"active".equals(status1) && "active".equals(status2)) {
                return 1;
            }

            // Trong cùng status, mới nhất trước (createdAt DESC)
            if (u1.getCreatedAt() != null && u2.getCreatedAt() != null) {
                return u2.getCreatedAt().compareTo(u1.getCreatedAt());
            }
            if (u1.getCreatedAt() != null) return -1;
            if (u2.getCreatedAt() != null) return 1;
            return 0;
        });

        // Pagination: 15 items per page
        int pageSize = 15;
        int totalItems = filteredStaffs.size();
        int totalPages = totalItems > 0 ? (int) Math.ceil((double) totalItems / pageSize) : 1;

        // Validate page number
        if (page < 0) page = 0;
        if (totalPages > 0 && page >= totalPages) page = totalPages - 1;

        // Calculate pagination
        List<Users> pagedStaffs;
        if (totalItems == 0) {
            pagedStaffs = new ArrayList<>();
        } else {
            int start = page * pageSize;
            int end = Math.min(start + pageSize, totalItems);
            pagedStaffs = filteredStaffs.subList(start, end);
        }

        // Create Page object
        Pageable pageable = PageRequest.of(page, pageSize);
        Page<Users> staffPage = new PageImpl<>(pagedStaffs, pageable, totalItems);

        model.addAttribute("staffs", pagedStaffs);
        model.addAttribute("staffPage", staffPage);
        model.addAttribute("addressMap", addressMap);
        model.addAttribute("statusMap", statusMap);
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("gender", gender != null ? gender : "");
        model.addAttribute("status", status != null ? status : "");
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", totalPages);

        // Calculate pagination range for display
        List<Integer> pageNumbers = new ArrayList<>();
        if (totalPages > 0) {
            int startPage = Math.max(0, page - 2);
            int endPage = Math.min(totalPages - 1, page + 2);
            for (int i = startPage; i <= endPage; i++) {
                pageNumbers.add(i);
            }
        }
        model.addAttribute("pageNumbers", pageNumbers);

        return "admin/staff";
    }

    // API endpoint để tạo nhân viên mới
    @PostMapping("/staff/create")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createStaff(@RequestBody Map<String, String> request) {
        Map<String, Object> response = new HashMap<>();
        try {
            String fullName = request.get("fullName");
            String email = request.get("email");
            String phoneNumber = request.get("phoneNumber");
            String gender = request.get("gender");
            String address = request.get("address");
            String dateOfBirthStr = request.get("dateOfBirth");

            // Validation
            if (fullName == null || fullName.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "Họ tên là bắt buộc!");
                return ResponseEntity.badRequest().body(response);
            }

            if (email == null || email.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "Email là bắt buộc!");
                return ResponseEntity.badRequest().body(response);
            }

            // Validate phone number - phải bắt đầu bằng 0 và đúng 10 số
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                String cleanPhone = phoneNumber.trim().replaceAll("[^0-9]", "");
                if (cleanPhone.length() != 10 || !cleanPhone.startsWith("0")) {
                    response.put("success", false);
                    response.put("message", "Số điện thoại phải bắt đầu bằng số 0 và đủ 10 chữ số!");
                    return ResponseEntity.badRequest().body(response);
                }
                phoneNumber = cleanPhone;
            }

            // Tạo mật khẩu random
            String password = generateRandomPassword();

            // Kiểm tra email đã tồn tại chưa
            if (userDao.findByEmail(email).isPresent()) {
                response.put("success", false);
                response.put("message", "Email đã được sử dụng!");
                return ResponseEntity.badRequest().body(response);
            }

            // Kiểm tra số điện thoại đã tồn tại chưa (nếu có)
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                if (userDao.findByPhoneNumber(phoneNumber).isPresent()) {
                    response.put("success", false);
                    response.put("message", "Số điện thoại đã được sử dụng!");
                    return ResponseEntity.badRequest().body(response);
                }
            }

            // Tạo nhân viên mới
            Users newStaff = new Users();
            newStaff.setFullName(fullName.trim());
            newStaff.setEmail(email.trim());
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                newStaff.setPhoneNumber(phoneNumber.trim());
            }
            newStaff.setPassword(password); // Lưu mật khẩu plain text (theo cách hiện tại của hệ thống)
            newStaff.setRole(Users.Role.STAFF);
            newStaff.setProvider("local");
            newStaff.setProviderId(email);
            newStaff.setCreatedAt(java.time.LocalDateTime.now());

            if (gender != null && !gender.trim().isEmpty()) {
                newStaff.setGender(gender.trim());
            }

            if (address != null && !address.trim().isEmpty()) {
                newStaff.setAddress(address.trim());
            }

            if (dateOfBirthStr != null && !dateOfBirthStr.trim().isEmpty()) {
                try {
                    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
                    java.util.Date dateOfBirth = dateFormat.parse(dateOfBirthStr);
                    newStaff.setDateOfBirth(dateOfBirth);
                } catch (Exception e) {
                    System.err.println("Lỗi parse ngày sinh: " + e.getMessage());
                }
            }

            // Lưu nhân viên
            Users savedStaff = userDao.save(newStaff);

            // Gửi email thông báo cho nhân viên
            try {
                emailService.sendEmployeeCreationEmail(
                        savedStaff.getEmail(),
                        savedStaff.getFullName(),
                        savedStaff.getEmail(),
                        password
                );
                System.out.println("Email đã được gửi thành công đến nhân viên: " + savedStaff.getEmail());
            } catch (Exception emailException) {
                System.err.println("Lỗi khi gửi email: " + emailException.getMessage());
                // Không throw exception để không làm gián đoạn việc tạo nhân viên
                // Chỉ log lỗi và tiếp tục
            }

            response.put("success", true);
            response.put("message", "Tạo nhân viên thành công!");
            response.put("staffId", savedStaff.getUserId());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            System.err.println("Lỗi khi tạo nhân viên: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Lỗi khi tạo nhân viên: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    /**
     * Tạo mật khẩu random (8-12 ký tự, bao gồm chữ hoa, chữ thường, số)
     */
    private String generateRandomPassword() {
        String upperCase = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        String lowerCase = "abcdefghijklmnopqrstuvwxyz";
        String numbers = "0123456789";
        String allChars = upperCase + lowerCase + numbers;

        java.util.Random random = new java.util.Random();
        int length = 10; // Độ dài mật khẩu

        StringBuilder password = new StringBuilder();

        // Đảm bảo có ít nhất 1 chữ hoa, 1 chữ thường, 1 số
        password.append(upperCase.charAt(random.nextInt(upperCase.length())));
        password.append(lowerCase.charAt(random.nextInt(lowerCase.length())));
        password.append(numbers.charAt(random.nextInt(numbers.length())));

        // Thêm các ký tự ngẫu nhiên còn lại
        for (int i = 3; i < length; i++) {
            password.append(allChars.charAt(random.nextInt(allChars.length())));
        }

        // Trộn ngẫu nhiên các ký tự
        char[] passwordArray = password.toString().toCharArray();
        for (int i = passwordArray.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            char temp = passwordArray[i];
            passwordArray[i] = passwordArray[j];
            passwordArray[j] = temp;
        }

        return new String(passwordArray);
    }

    // API endpoint để tạo khách hàng mới
    @PostMapping("/user/create")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createUser(@RequestBody Map<String, String> request) {
        Map<String, Object> response = new HashMap<>();
        try {
            String fullName = request.get("fullName");
            String email = request.get("email");
            String phoneNumber = request.get("phoneNumber");
            String gender = request.get("gender");
            String address = request.get("address");
            String dateOfBirthStr = request.get("dateOfBirth");

            // Validation
            if (fullName == null || fullName.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "Họ tên là bắt buộc!");
                return ResponseEntity.badRequest().body(response);
            }

            if (email == null || email.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "Email là bắt buộc!");
                return ResponseEntity.badRequest().body(response);
            }

            // Validate phone number - phải bắt đầu bằng 0 và đúng 10 số
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                String cleanPhone = phoneNumber.trim().replaceAll("[^0-9]", "");
                if (cleanPhone.length() != 10 || !cleanPhone.startsWith("0")) {
                    response.put("success", false);
                    response.put("message", "Số điện thoại phải bắt đầu bằng số 0 và đủ 10 chữ số!");
                    return ResponseEntity.badRequest().body(response);
                }
                phoneNumber = cleanPhone;
            }

            // Tạo mật khẩu random
            String password = generateRandomPassword();

            // Kiểm tra email đã tồn tại chưa
            if (userDao.findByEmail(email).isPresent()) {
                response.put("success", false);
                response.put("message", "Email đã được sử dụng!");
                return ResponseEntity.badRequest().body(response);
            }

            // Kiểm tra số điện thoại đã tồn tại chưa (nếu có)
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                if (userDao.findByPhoneNumber(phoneNumber).isPresent()) {
                    response.put("success", false);
                    response.put("message", "Số điện thoại đã được sử dụng!");
                    return ResponseEntity.badRequest().body(response);
                }
            }

            // Tạo khách hàng mới
            Users newUser = new Users();
            newUser.setFullName(fullName.trim());
            newUser.setEmail(email.trim());
            if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                newUser.setPhoneNumber(phoneNumber.trim());
            }
            newUser.setPassword(password); // Lưu mật khẩu plain text (theo cách hiện tại của hệ thống)
            newUser.setRole(Users.Role.USER);
            newUser.setProvider("local");
            newUser.setProviderId(email);
            newUser.setCreatedAt(java.time.LocalDateTime.now());

            if (gender != null && !gender.trim().isEmpty()) {
                newUser.setGender(gender.trim());
            }

            if (address != null && !address.trim().isEmpty()) {
                newUser.setAddress(address.trim());
            }

            if (dateOfBirthStr != null && !dateOfBirthStr.trim().isEmpty()) {
                try {
                    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
                    java.util.Date dateOfBirth = dateFormat.parse(dateOfBirthStr);
                    newUser.setDateOfBirth(dateOfBirth);
                } catch (Exception e) {
                    System.err.println("Lỗi parse ngày sinh: " + e.getMessage());
                }
            }

            // Lưu khách hàng
            Users savedUser = userDao.save(newUser);

            // Tạo Customer record
            Customers customer = customerService.getOrCreateFor(savedUser);

            // Gửi email thông báo cho khách hàng
            try {
                emailService.sendCustomerCreationEmail(
                        savedUser.getEmail(),
                        savedUser.getFullName(),
                        savedUser.getEmail(),
                        password
                );
                System.out.println("Email đã được gửi thành công đến khách hàng: " + savedUser.getEmail());
            } catch (Exception emailException) {
                System.err.println("Lỗi khi gửi email: " + emailException.getMessage());
                // Không throw exception để không làm gián đoạn việc tạo khách hàng
                // Chỉ log lỗi và tiếp tục
            }

            response.put("success", true);
            response.put("message", "Tạo khách hàng thành công!");
            response.put("userId", savedUser.getUserId());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            System.err.println("Lỗi khi tạo khách hàng: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Lỗi khi tạo khách hàng: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    @GetMapping("/promotions/{promotionId}/products-ids")
    @ResponseBody
    public java.util.List<Long> getProductDetailIdsByPromotion(@PathVariable Long promotionId){
        try {
            java.util.List<PromotionDetail> details = promotionDetailRepository.findByPromotionId(promotionId);
            java.util.List<Long> ids = new java.util.ArrayList<>();
            for (PromotionDetail d : details){
                if (d.getProductDetail() != null) ids.add(d.getProductDetail().getId());
            }
            return ids;
        } catch (Exception e){
            System.out.println("Error fetching promotion product ids: " + e.getMessage());
            return java.util.List.of();
        }
    }

    // ✅ Mở form edit
    @GetMapping("/user/{id}/edit")
    public String editUserForm(@PathVariable Long id, Model model) {
        Users user = userDao.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Invalid user id: " + id));
        model.addAttribute("user", user);
        return "admin/user-edit"; // templates/admin/user-edit.html
    }

    // API endpoint để lấy thông tin user theo ID (JSON)
    @GetMapping("/user/{id}/api")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getUserById(@PathVariable Long id) {
        // Sử dụng JdbcTemplate để tránh lỗi enum khi database có 'user' thay vì 'USER'
        String sql = "SELECT user_id, full_name, email, phone_number, gender, date_of_birth, address, role " +
                "FROM Users WHERE user_id = ?";

        List<Map<String, Object>> results = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new HashMap<>();
            row.put("userId", rs.getLong("user_id"));
            row.put("fullName", rs.getString("full_name"));
            row.put("email", rs.getString("email"));
            row.put("phoneNumber", rs.getString("phone_number"));
            row.put("gender", rs.getString("gender"));
            row.put("dateOfBirth", rs.getDate("date_of_birth"));
            row.put("address", rs.getString("address"));
            // Xử lý role - convert sang uppercase
            String roleStr = rs.getString("role");
            row.put("role", roleStr != null ? roleStr.toUpperCase() : "USER");
            return row;
        }, id);

        if (results.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Map<String, Object> response = results.get(0);

        // Tìm địa chỉ từ bảng Addresses (qua Customers)
        Optional<Customers> customerOpt = customerRepository.findByUser_UserId(id);
        if (customerOpt.isPresent()) {
            Customers customer = customerOpt.get();
            // Lấy địa chỉ mặc định hoặc địa chỉ đầu tiên
            Optional<Addresses> defaultAddress = addressRepository.findFirstByCustomer_IdAndIsDefaultTrue(customer.getId());
            if (defaultAddress.isEmpty()) {
                List<Addresses> addresses = addressRepository.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());
                if (!addresses.isEmpty()) {
                    defaultAddress = Optional.of(addresses.get(0));
                }
            }

            if (defaultAddress.isPresent()) {
                Addresses addr = defaultAddress.get();
                // Format địa chỉ: street, ward, district, city
                String formattedAddress = addr.getStreet() + ", " + addr.getWard() + ", " +
                        (addr.getDistrict() != null && !addr.getDistrict().isBlank() ? addr.getDistrict() + ", " : "") +
                        addr.getCity();
                response.put("address", formattedAddress);
                // Thêm thông tin chi tiết để parse
                response.put("addressDetails", Map.of(
                        "street", addr.getStreet() != null ? addr.getStreet() : "",
                        "ward", addr.getWard() != null ? addr.getWard() : "",
                        "district", addr.getDistrict() != null ? addr.getDistrict() : "",
                        "city", addr.getCity() != null ? addr.getCity() : ""
                ));
            }
        }

        return ResponseEntity.ok(response);
    }

    @PutMapping("/user/{id}")
    public ResponseEntity<?> updateUser(@PathVariable Long id,
                                        @ModelAttribute("user") Users form,
                                        @RequestParam(required = false) String address,
                                        @RequestParam(required = false) String userId,
                                        @RequestParam(required = false) String role,
                                        @RequestHeader(value = "X-Requested-With", required = false) String requestedWith) {
        try {
            System.out.println("updateUser called - id: " + id + ", address: " + address);

            Users db = userDao.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Invalid user id: " + id));

            // Nếu chỉ cập nhật địa chỉ (từ form sửa địa chỉ)
            if (address != null && (form.getFullName() == null || form.getFullName().trim().isEmpty())
                    && (form.getEmail() == null || form.getEmail().trim().isEmpty())) {
                System.out.println("Updating only address: " + address);
                db.setAddress(address);
                userDao.save(db);
                System.out.println("Address updated successfully");
                // Nếu là AJAX request, trả về JSON; nếu không, redirect
                if ("XMLHttpRequest".equals(requestedWith)) {
                    return ResponseEntity.ok(Map.of("success", true, "message", "Địa chỉ đã được cập nhật"));
                }
                return ResponseEntity.status(302).header("Location", "/admin/user-info?updated=" + id).build();
            }

            // Cập nhật các trường khác (từ form sửa thông tin user)
            // Chỉ cập nhật các trường không null để tránh làm mất dữ liệu
            if (form.getFullName() != null && !form.getFullName().trim().isEmpty()) {
                db.setFullName(form.getFullName());
            }
            if (form.getEmail() != null && !form.getEmail().trim().isEmpty()) {
                // Kiểm tra email trùng lặp
                Optional<Users> existingUserByEmail = userDao.findByEmail(form.getEmail().trim());
                if (existingUserByEmail.isPresent() && !existingUserByEmail.get().getUserId().equals(id)) {
                    String errorMsg = "Email '" + form.getEmail().trim() + "' đã được sử dụng bởi người dùng khác.";
                    if ("XMLHttpRequest".equals(requestedWith)) {
                        return ResponseEntity.status(400).body(Map.of("success", false, "message", errorMsg));
                    }
                    throw new IllegalArgumentException(errorMsg);
                }
                db.setEmail(form.getEmail().trim());
            }
            if (form.getPhoneNumber() != null && !form.getPhoneNumber().trim().isEmpty()) {
                String newPhoneNumber = form.getPhoneNumber().trim();
                // Kiểm tra xem số điện thoại mới có trùng với user khác không (trừ user hiện tại)
                Optional<Users> existingUser = userDao.findByPhoneNumber(newPhoneNumber);
                if (existingUser.isPresent() && !existingUser.get().getUserId().equals(id)) {
                    // Số điện thoại đã tồn tại và thuộc về user khác
                    String errorMsg = "Số điện thoại '" + newPhoneNumber + "' đã được sử dụng bởi người dùng khác.";
                    if ("XMLHttpRequest".equals(requestedWith)) {
                        return ResponseEntity.status(400).body(Map.of("success", false, "message", errorMsg));
                    }
                    throw new IllegalArgumentException(errorMsg);
                }
                // Nếu số điện thoại không trùng hoặc là của chính user này, cập nhật bình thường
                db.setPhoneNumber(newPhoneNumber);
            } else if (form.getPhoneNumber() != null && form.getPhoneNumber().trim().isEmpty()) {
                // Cho phép xóa số điện thoại (set null)
                db.setPhoneNumber(null);
            }
            if (form.getGender() != null && !form.getGender().trim().isEmpty()) {
                db.setGender(form.getGender());
            }
            if (form.getAddress() != null) {
                db.setAddress(form.getAddress());
            }
            // Handle role update - normalize to uppercase enum
            // Priority: @RequestParam role > form.getRole()
            if (role != null && !role.trim().isEmpty()) {
                try {
                    String roleUpper = role.trim().toUpperCase();
                    Users.Role normalizedRole = Users.Role.valueOf(roleUpper);
                    db.setRole(normalizedRole);
                    System.out.println("Role updated from request param: " + roleUpper);
                } catch (IllegalArgumentException e) {
                    System.err.println("Invalid role value from request param: " + role + ", keeping existing role: " + db.getRole());
                    // Keep existing role instead of defaulting
                }
            } else if (form.getRole() != null) {
                try {
                    // form.getRole() is already an enum, but ensure it's valid
                    db.setRole(form.getRole());
                    System.out.println("Role updated from form: " + form.getRole());
                } catch (Exception e) {
                    System.err.println("Error setting role from form: " + e.getMessage() + ", keeping existing role: " + db.getRole());
                    // Keep existing role instead of defaulting
                }
            }
            if (form.getDateOfBirth() != null) {
                db.setDateOfBirth(form.getDateOfBirth());
            }

            // ❌ KHÔNG đụng vào password, provider, providerId, createdAt
            // db.setPassword(...);  // bỏ qua
            // db.setProvider(...);  // bỏ qua
            // db.setProviderId(...); // bỏ qua
            // db.setCreatedAt(...); // bỏ qua

            userDao.save(db);

            // Nếu là AJAX request, trả về JSON; nếu không, redirect
            if ("XMLHttpRequest".equals(requestedWith)) {
                return ResponseEntity.ok(Map.of("success", true, "message", "Thông tin đã được cập nhật thành công"));
            }
            return ResponseEntity.status(302).header("Location", "/admin/user-info?updated=" + id).build();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Xử lý lỗi vi phạm ràng buộc (duplicate key)
            String errorMessage = "Không thể cập nhật: ";
            if (e.getMessage().contains("UQ_Users_Phone")) {
                errorMessage += "Số điện thoại đã được sử dụng bởi người dùng khác.";
            } else if (e.getMessage().contains("UQ_Users_Email")) {
                errorMessage += "Email đã được sử dụng bởi người dùng khác.";
            } else {
                errorMessage += "Dữ liệu không hợp lệ hoặc trùng lặp.";
            }
            if ("XMLHttpRequest".equals(requestedWith)) {
                return ResponseEntity.status(400).body(Map.of("success", false, "message", errorMessage));
            }
            throw e;
        } catch (IllegalArgumentException e) {
            // Xử lý lỗi validation
            if ("XMLHttpRequest".equals(requestedWith)) {
                return ResponseEntity.status(400).body(Map.of("success", false, "message", e.getMessage()));
            }
            throw e;
        } catch (Exception e) {
            System.err.println("Error updating user: " + e.getMessage());
            e.printStackTrace();
            String errorMsg = "Có lỗi xảy ra khi cập nhật thông tin: " + e.getMessage();
            if ("XMLHttpRequest".equals(requestedWith)) {
                return ResponseEntity.status(500).body(Map.of("success", false, "message", errorMsg));
            }
            throw new RuntimeException(errorMsg, e);
        }
    }

    // ✅ Xoá (dùng POST cho đơn giản; khỏi cấu hình HiddenHttpMethod)
    @DeleteMapping("/user/{id}/delete")
    public String deleteUser(@PathVariable Long id) {
        userDao.deleteById(id);
        return "redirect:/admin/user?deleted=" + id;
    }

    // Categories page (admin UI)
    @GetMapping("/categories")
    public String categories(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/categories";
    }

    // Category API endpoints
    @GetMapping("/categories/api")
    @ResponseBody
    public List<Category> getAllCategories() {
        try {
            return categoryRepository.findAll();
        } catch (Exception e) {
            System.out.println("Error fetching categories: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    @PostMapping("/categories/api")
    @ResponseBody
    public ResponseEntity<Category> createCategory(@RequestBody Category category) {
        try {
            System.out.println("Creating category: " + category.getName());

            // Validation
            if (category.getName() == null || category.getName().trim().isEmpty()) {
                System.out.println("Category name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            // Check for duplicate names
            List<Category> existingCategories = categoryRepository.findAll();
            for (Category existingCategory : existingCategories) {
                if (existingCategory.getName().trim().equalsIgnoreCase(category.getName().trim())) {
                    System.out.println("Category name already exists: " + category.getName());
                    return ResponseEntity.badRequest().build();
                }
            }

            Category savedCategory = categoryRepository.save(category);
            System.out.println("Category created successfully: " + savedCategory.getId());
            return ResponseEntity.ok(savedCategory);
        } catch (Exception e) {
            System.out.println("Error creating category: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/categories/api/{id}")
    @ResponseBody
    public ResponseEntity<Category> updateCategory(@PathVariable Long id, @RequestBody Category category) {
        try {
            System.out.println("Updating category ID: " + id + " with name: " + category.getName());

            // Validation
            if (category.getName() == null || category.getName().trim().isEmpty()) {
                System.out.println("Category name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            Optional<Category> existingCategory = categoryRepository.findById(id);
            if (existingCategory.isPresent()) {
                // Check for duplicate names (excluding current category)
                List<Category> allCategories = categoryRepository.findAll();
                for (Category otherCategory : allCategories) {
                    if (!otherCategory.getId().equals(id) &&
                            otherCategory.getName().trim().equalsIgnoreCase(category.getName().trim())) {
                        System.out.println("Category name already exists: " + category.getName());
                        return ResponseEntity.badRequest().build();
                    }
                }

                Category categoryToUpdate = existingCategory.get();
                categoryToUpdate.setName(category.getName().trim());
                Category updatedCategory = categoryRepository.save(categoryToUpdate);
                System.out.println("Category updated successfully: " + updatedCategory.getId());
                return ResponseEntity.ok(updatedCategory);
            }
            System.out.println("Category not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error updating category: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/categories/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteCategory(@PathVariable Long id) {
        try {
            if (categoryRepository.existsById(id)) {
                categoryRepository.deleteById(id);
                System.out.println("Category deleted successfully: " + id);
                return ResponseEntity.ok().build();
            }
            System.out.println("Category not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error deleting category: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Update product detail category API endpoint
    @PostMapping("/update-product-category")
    @ResponseBody
    public ResponseEntity<String> updateProductDetailCategory(@RequestBody java.util.Map<String, Object> request) {
        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long newCategoryId = Long.valueOf(request.get("newCategoryId").toString());

            System.out.println("Updating product detail category - ProductDetailId: " + productDetailId + ", NewCategoryId: " + newCategoryId);

            // Find the product detail
            Optional<ProductDetail> productDetailOpt = productDetailRepository.findById(productDetailId);
            if (!productDetailOpt.isPresent()) {
                System.out.println("Product detail not found with ID: " + productDetailId);
                return ResponseEntity.notFound().build();
            }

            // Find the new category
            Optional<Category> newCategoryOpt = categoryRepository.findById(newCategoryId);
            if (!newCategoryOpt.isPresent()) {
                System.out.println("Category not found with ID: " + newCategoryId);
                return ResponseEntity.badRequest().build();
            }

            // Update the product's category (not the product detail's category)
            ProductDetail productDetail = productDetailOpt.get();
            Products product = productDetail.getProduct();
            product.setCategory(newCategoryOpt.get());
            productsRepository.save(product);

            System.out.println("Product category updated successfully");
            return ResponseEntity.ok("Product category updated successfully");

        } catch (Exception e) {
            System.out.println("Error updating product category: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Sizes page (admin UI)
    @GetMapping("/sizes")
    public String sizes(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/size";
    }

    // Products page (admin UI)
    @GetMapping("/products")
    public String products(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/products";
    }

    // Add product page (admin UI)
    @GetMapping("/add-product")
    public String addProduct(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/add-product";
    }

    // API endpoints for adding new entities
    @PostMapping("/categories")
    @ResponseBody
    public ResponseEntity<Category> addCategory(@RequestBody java.util.Map<String, String> request) {
        try {
            String name = request.get("name");
            if (name == null || name.trim().isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            Category category = new Category();
            category.setName(name.trim());
            Category savedCategory = categoryRepository.save(category);
            return ResponseEntity.ok(savedCategory);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/brands")
    @ResponseBody
    public ResponseEntity<Brand> addBrand(@RequestBody java.util.Map<String, String> request) {
        try {
            String name = request.get("name");
            if (name == null || name.trim().isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            Brand brand = new Brand();
            brand.setName(name.trim());
            Brand savedBrand = brandRepository.save(brand);
            return ResponseEntity.ok(savedBrand);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/colors")
    @ResponseBody
    public ResponseEntity<Color> addColor(@RequestBody java.util.Map<String, String> request) {
        try {
            String name = request.get("name");
            String colorCode = request.get("color_code");

            if (name == null || name.trim().isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            Color color = new Color();
            color.setName(name.trim());
            color.setColorCode(colorCode != null ? colorCode.trim() : "#000000");
            Color savedColor = colorRepository.save(color);
            return ResponseEntity.ok(savedColor);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/sizes")
    @ResponseBody
    public ResponseEntity<Size> addSize(@RequestBody java.util.Map<String, String> request) {
        try {
            String name = request.get("name");
            if (name == null || name.trim().isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            Size size = new Size();
            size.setName(name.trim());
            Size savedSize = sizeRepository.save(size);
            return ResponseEntity.ok(savedSize);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    // Update product status API endpoint
    @PostMapping("/update-product-status")
    @ResponseBody
    public ResponseEntity<String> updateProductStatus(@RequestBody java.util.Map<String, Object> request) {
        try {
            Long productId = Long.valueOf(request.get("productId").toString());
            String newStatus = request.get("newStatus").toString();

            System.out.println("Updating product status - ProductId: " + productId + ", NewStatus: " + newStatus);

            // Find the product
            Optional<Products> productOpt = productsRepository.findById(productId);
            if (!productOpt.isPresent()) {
                System.out.println("Product not found with ID: " + productId);
                return ResponseEntity.notFound().build();
            }

            // Validate status
            try {
                Products.Status status = Products.Status.valueOf(newStatus);
                Products product = productOpt.get();
                product.setStatus(status);
                productsRepository.save(product);

                System.out.println("Product status updated successfully");
                return ResponseEntity.ok("Product status updated successfully");

            } catch (IllegalArgumentException e) {
                System.out.println("Invalid status: " + newStatus);
                return ResponseEntity.badRequest().build();
            }

        } catch (Exception e) {
            System.out.println("Error updating product status: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Test products page
    @GetMapping("/test-products")
    public String testProducts() {
        return "admin/test-products";
    }

    // Debug products page
    @GetMapping("/debug-products")
    public String debugProducts() {
        return "admin/debug-products";
    }

    // Test colors page
    @GetMapping("/test-colors")
    public String testColors() {
        return "admin/test-colors";
    }

    // Test products detail page
    @GetMapping("/test-products-detail")
    public String testProductsDetail() {
        return "admin/test-products-detail";
    }

    // Debug data page
    @GetMapping("/debug-data")
    public String debugData() {
        return "admin/debug-data";
    }

    // Colors page (admin UI)
    @GetMapping("/colors")
    public String colors(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/colors";
    }

    // Images page (admin UI)
    @GetMapping("/images")
    public String images(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/images";
    }

    // Images API
    @GetMapping("/images/api")
    @ResponseBody
    public List<com.example.datn_meta.Entity.Images> getAllImages(){
        // Auto-index files in configured folder if not present in DB
        try {
            String configured = new org.springframework.core.env.StandardEnvironment().getProperty("app.upload.dir");
            if (configured == null || configured.isBlank()) configured = "D:/DATN/Datn_clean/src/main/resources/static/images";
            java.nio.file.Path dir = java.nio.file.Paths.get(configured);
            if (java.nio.file.Files.exists(dir)) {
                try (java.util.stream.Stream<java.nio.file.Path> stream = java.nio.file.Files.list(dir)) {
                    stream.filter(p -> java.nio.file.Files.isRegularFile(p))
                            .filter(p -> {
                                String n = p.getFileName().toString().toLowerCase();
                                return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".gif") || n.endsWith(".webp");
                            })
                            .forEach(p -> {
                                String url = "/images/" + p.getFileName();
                                if (imagesRepository.findByUrl(url).isEmpty()) {
                                    com.example.datn_meta.Entity.Images img = new com.example.datn_meta.Entity.Images();
                                    img.setName(p.getFileName().toString());
                                    img.setUrl(url);
                                    try { imagesRepository.save(img); } catch (Exception ignored) {}
                                }
                            });
                }
            }
        } catch (Exception ignored) {}
        return imagesRepository.findAll();
    }

    @PostMapping("/images/api/upload")
    @ResponseBody
    public ResponseEntity<?> uploadImage(@RequestParam("file") MultipartFile file,
                                         @RequestParam(value = "name", required = false) String name){
        System.out.println("=== IMAGE UPLOAD REQUEST ===");
        System.out.println("File name: " + (file != null ? file.getOriginalFilename() : "null"));
        System.out.println("File size: " + (file != null ? file.getSize() : "null"));
        System.out.println("File content type: " + (file != null ? file.getContentType() : "null"));
        System.out.println("Name parameter: " + name);

        try {
            // Validate file
            if (file == null || file.isEmpty()) {
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "File không được để trống");
                return ResponseEntity.badRequest().body(error);
            }

            // Check file size (10MB limit)
            long fileSize = file.getSize();
            long maxSize = 10 * 1024 * 1024; // 10MB
            if (fileSize > maxSize) {
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "File quá lớn. Kích thước tối đa là 10MB");
                return ResponseEntity.badRequest().body(error);
            }

            // Validate file extension
            String original = file.getOriginalFilename();
            if (original == null || original.isEmpty()) {
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "Tên file không hợp lệ");
                return ResponseEntity.badRequest().body(error);
            }

            // Extract and validate file extension
            String ext = original.contains(".") ? original.substring(original.lastIndexOf('.')) : "";
            if (ext.isEmpty()) {
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "File phải có phần mở rộng");
                return ResponseEntity.badRequest().body(error);
            }

            // Normalize extension (lowercase, trim)
            String extLower = ext.toLowerCase().trim();
            System.out.println("File extension: [" + extLower + "] from original: [" + original + "]");

            // Validate image extension - check against allowed list
            java.util.List<String> allowedExtensions = java.util.Arrays.asList(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");
            if (!allowedExtensions.contains(extLower)) {
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "Chỉ chấp nhận file ảnh: JPG, JPEG, PNG, GIF, WEBP, BMP. File của bạn có extension: " + extLower);
                System.out.println("Extension validation failed: " + extLower + " not in " + allowedExtensions);
                return ResponseEntity.badRequest().body(error);
            }

            // Get upload directory from environment
            String configured = null;
            try {
                configured = environment.getProperty("app.upload.dir");
                System.out.println("Read upload dir from property: " + configured);
            } catch (Exception e) {
                e.printStackTrace();
            }

            // Resolve upload directory path
            if (configured == null || configured.isBlank()) {
                // Use absolute path as fallback
                configured = "D:/DATN/Datn_clean/src/main/resources/static/images";
                System.out.println("Using fallback path: " + configured);
            } else {
                // Handle relative path
                String originalConfig = configured;
                if (configured.startsWith("./")) {
                    String baseDir = System.getProperty("user.dir");
                    configured = baseDir + java.io.File.separator + configured.substring(2);
                    System.out.println("Resolved relative path (./): " + originalConfig + " -> " + configured);
                } else if (!java.nio.file.Paths.get(configured).isAbsolute()) {
                    // If relative path without ./, prepend user.dir
                    String baseDir = System.getProperty("user.dir");
                    configured = baseDir + java.io.File.separator + configured;
                    System.out.println("Resolved relative path: " + originalConfig + " -> " + configured);
                }
                // Normalize path (handle .. and .)
                String beforeNormalize = configured;
                configured = java.nio.file.Paths.get(configured).normalize().toString();
                System.out.println("Normalized path: " + beforeNormalize + " -> " + configured);
            }

            // Create upload directory if it doesn't exist
            java.nio.file.Path uploadDir = java.nio.file.Paths.get(configured);
            System.out.println("Final upload directory: " + uploadDir.toAbsolutePath());
            System.out.println("Directory exists: " + java.nio.file.Files.exists(uploadDir));
            System.out.println("Directory is writable: " + java.nio.file.Files.isWritable(uploadDir.getParent()));

            try {
                java.nio.file.Files.createDirectories(uploadDir);
                System.out.println("Successfully created/verified upload directory");
            } catch (java.io.IOException e) {
                e.printStackTrace();
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "Không thể tạo thư mục upload: " + configured + ". Lỗi: " + e.getMessage());
                System.out.println("Failed to create directory: " + e.getMessage());
                return ResponseEntity.badRequest().body(error);
            }

            // Generate unique filename
            String stored = java.util.UUID.randomUUID() + extLower;
            java.nio.file.Path dest = uploadDir.resolve(stored);

            System.out.println("=== IMAGE UPLOAD DEBUG ===");
            System.out.println("Saving file to: " + dest.toAbsolutePath());
            System.out.println("File will be accessible at: /images/" + stored);
            System.out.println("Upload directory exists: " + java.nio.file.Files.exists(uploadDir));
            System.out.println("Upload directory is writable: " + java.nio.file.Files.isWritable(uploadDir));

            // Save file
            try {
                // Ensure parent directory exists
                java.nio.file.Files.createDirectories(dest.getParent());

                // Transfer file
                file.transferTo(dest.toFile());

                // Verify file was saved
                if (!java.nio.file.Files.exists(dest)) {
                    throw new java.io.IOException("File transfer completed but file does not exist at destination");
                }

                System.out.println("✓ File saved successfully: " + dest.toAbsolutePath());
                System.out.println("✓ File exists after save: " + java.nio.file.Files.exists(dest));
                if (java.nio.file.Files.exists(dest)) {
                    long savedFileSize = java.nio.file.Files.size(dest);
                    System.out.println("✓ File size: " + savedFileSize + " bytes");
                    if (savedFileSize == 0) {
                        System.out.println("⚠ WARNING: File size is 0 bytes!");
                    }
                    // Double-check file is readable
                    if (!java.nio.file.Files.isReadable(dest)) {
                        System.out.println("⚠ WARNING: File is not readable!");
                    }
                }
            } catch (java.io.IOException e) {
                e.printStackTrace();
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "Không thể lưu file: " + e.getMessage());
                System.out.println("✗ Failed to save file: " + e.getMessage());
                System.out.println("✗ Destination path: " + dest.toAbsolutePath());
                return ResponseEntity.badRequest().body(error);
            }

            // Save to database
            com.example.datn_meta.Entity.Images img = new com.example.datn_meta.Entity.Images();
            img.setName(name != null && !name.isBlank() ? name.trim() : (original != null ? original.trim() : ""));
            // Normalize URL - ensure no spaces and correct format
            String normalizedUrl = "/images/" + stored.trim();
            img.setUrl(normalizedUrl);
            System.out.println("Saving to database with URL: " + normalizedUrl);
            System.out.println("=== END IMAGE UPLOAD DEBUG ===");

            try {
                com.example.datn_meta.Entity.Images saved = imagesRepository.save(img);
                System.out.println("Database saved image with URL: " + saved.getUrl());
                System.out.println("Returning response with saved image URL: " + saved.getUrl());
                // Ensure the returned URL is correct
                if (saved.getUrl() != null && !saved.getUrl().equals(normalizedUrl)) {
                    System.out.println("WARNING: Database URL differs from normalized URL!");
                    System.out.println("  Normalized: " + normalizedUrl);
                    System.out.println("  Database: " + saved.getUrl());
                    // Update to match
                    saved.setUrl(normalizedUrl);
                }
                return ResponseEntity.ok(saved);
            } catch (Exception e) {
                // If DB save fails, try to delete the file
                try {
                    java.nio.file.Files.deleteIfExists(dest);
                } catch (Exception ignored) {}
                e.printStackTrace();
                java.util.Map<String, String> error = new java.util.HashMap<>();
                error.put("error", "Không thể lưu vào database: " + e.getMessage());
                return ResponseEntity.badRequest().body(error);
            }
        } catch (org.springframework.web.multipart.MaxUploadSizeExceededException e) {
            System.out.println("✗ File size exceeds maximum limit");
            e.printStackTrace();
            java.util.Map<String, String> error = new java.util.HashMap<>();
            error.put("error", "File quá lớn. Kích thước tối đa là 10MB");
            return ResponseEntity.badRequest().body(error);
        } catch (org.springframework.web.multipart.MultipartException e) {
            System.out.println("✗ Multipart exception: " + e.getMessage());
            e.printStackTrace();
            java.util.Map<String, String> error = new java.util.HashMap<>();
            if (e.getCause() instanceof org.springframework.web.multipart.MaxUploadSizeExceededException) {
                error.put("error", "File quá lớn. Kích thước tối đa là 10MB");
            } else {
                error.put("error", "Lỗi khi upload file: " + e.getMessage());
            }
            return ResponseEntity.badRequest().body(error);
        } catch (Exception e){
            System.out.println("✗ Unexpected error during upload: " + e.getClass().getName());
            System.out.println("✗ Error message: " + e.getMessage());
            e.printStackTrace();
            java.util.Map<String, String> error = new java.util.HashMap<>();
            String errorMessage = "Lỗi upload: " + e.getMessage();
            if (e.getCause() != null) {
                errorMessage += " (Nguyên nhân: " + e.getCause().getMessage() + ")";
            }
            error.put("error", errorMessage);
            return ResponseEntity.badRequest().body(error);
        }
    }

    @DeleteMapping("/images/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteImage(@PathVariable Long id){
        try {
            var opt = imagesRepository.findById(id);
            if (opt.isEmpty()) return ResponseEntity.notFound().build();
            // Attempt to delete file on disk
            String url = opt.get().getUrl();
            if (url != null && url.startsWith("/images/")){
                String configured = null;
                try { configured = new org.springframework.core.env.StandardEnvironment().getProperty("app.upload.dir"); } catch (Exception ignored) {}
                if (configured == null || configured.isBlank()) configured = "D:/DATN/Datn_clean/src/main/resources/static/images";
                String filename = url.substring("/images/".length());
                try { java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get(configured, filename)); } catch (Exception ignored) {}
            }
            imagesRepository.deleteById(id);
            return ResponseEntity.ok().build();
        } catch (Exception e){
            return ResponseEntity.badRequest().build();
        }
    }

    // Brands page (admin UI)
    @GetMapping("/brands")
    public String brands(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/brands";
    }

    // Types page (admin UI)
    @GetMapping("/types")
    public String types(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/types";
    }

    // Size API endpoints
    @GetMapping("/sizes/api")
    @ResponseBody
    public List<Size> getAllSizes() {
        return sizeRepository.findAll();
    }

    @PostMapping("/sizes/api")
    @ResponseBody
    public ResponseEntity<Size> createSize(@RequestBody Size size) {
        try {
            Size savedSize = sizeRepository.save(size);
            return ResponseEntity.ok(savedSize);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/sizes/api/{id}")
    @ResponseBody
    public ResponseEntity<Size> updateSize(@PathVariable Long id, @RequestBody Size size) {
        try {
            Optional<Size> existingSize = sizeRepository.findById(id);
            if (existingSize.isPresent()) {
                Size sizeToUpdate = existingSize.get();
                sizeToUpdate.setName(size.getName());
                Size updatedSize = sizeRepository.save(sizeToUpdate);
                return ResponseEntity.ok(updatedSize);
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/sizes/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteSize(@PathVariable Long id) {
        try {
            if (sizeRepository.existsById(id)) {
                sizeRepository.deleteById(id);
                return ResponseEntity.ok().build();
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    // Color API endpoints
    @GetMapping("/colors/api")
    @ResponseBody
    public List<Color> getAllColors() {
        return colorRepository.findAll();
    }

    @PostMapping("/colors/api")
    @ResponseBody
    public ResponseEntity<Color> createColor(@RequestBody Color color) {
        try {
            Color savedColor = colorRepository.save(color);
            return ResponseEntity.ok(savedColor);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/colors/api/{id}")
    @ResponseBody
    public ResponseEntity<Color> updateColor(@PathVariable Long id, @RequestBody Color color) {
        try {
            Optional<Color> existingColor = colorRepository.findById(id);
            if (existingColor.isPresent()) {
                Color colorToUpdate = existingColor.get();
                colorToUpdate.setName(color.getName());
                colorToUpdate.setColorCode(color.getColorCode());
                Color updatedColor = colorRepository.save(colorToUpdate);
                return ResponseEntity.ok(updatedColor);
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/colors/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteColor(@PathVariable Long id) {
        try {
            if (colorRepository.existsById(id)) {
                colorRepository.deleteById(id);
                return ResponseEntity.ok().build();
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    // Products API endpoints
    @GetMapping("/api/admin/products")
    @ResponseBody
    public List<java.util.Map<String, Object>> getAllProducts() {
        java.util.List<Object[]> rows = productsRepository.fetchProductSummaries();
        java.util.List<java.util.Map<String,Object>> list = new java.util.ArrayList<>();

        System.out.println("Number of rows returned: " + rows.size());

        for (Object[] r : rows){
            System.out.println("Row data: " + java.util.Arrays.toString(r));

            java.util.Map<String,Object> m = new java.util.HashMap<>();
            m.put("id", r[0]);
            m.put("products_code", r[1]);
            m.put("products_name", r[2]);
            m.put("describe", r[3] != null ? r[3].toString() : null);
            m.put("status", r[4] != null ? r[4].toString() : null);
            m.put("brand_name", r[5]);
            m.put("category_name", r[6]);
            m.put("type_name", r[7]);
            m.put("total_quantity", r[8]);
            m.put("variant_count", r[9] != null ? ((Number) r[9]).longValue() : 0L); // Count of all variants regardless of status
            // Add brand_id, category_id, type_id for filtering
            m.put("brand_id", r[10]); // brand_id is at index 10
            m.put("category_id", r[11]); // category_id is at index 11
            m.put("type_id", r[12]); // type_id is at index 12
            m.put("last_updated_date", r[13]); // last_updated_date is at index 13

            System.out.println("Mapped data: " + m);
            list.add(m);
        }
        return list;
    }


    // Test API endpoint to check images data
    @GetMapping("/api/admin/test-images")
    @ResponseBody
    public java.util.Map<String, Object> getTestImages() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            // Check Images_Detail table
            String countQuery = "SELECT COUNT(*) FROM Images_Detail";
            Object countResult = entityManager.createNativeQuery(countQuery).getSingleResult();
            Long imagesDetailsCount = 0L;
            if (countResult instanceof Number) {
                imagesDetailsCount = ((Number) countResult).longValue();
            }

            // Check Images table
            String imagesCountQuery = "SELECT COUNT(*) FROM Images";
            Object imagesCountResult = entityManager.createNativeQuery(imagesCountQuery).getSingleResult();
            Long imagesCount = 0L;
            if (imagesCountResult instanceof Number) {
                imagesCount = ((Number) imagesCountResult).longValue();
            }

            // Check sample data
            String sampleQuery = "SELECT TOP 5 img.url_name, id.id_product_detail, pd.id_product " +
                    "FROM Images_Detail id " +
                    "JOIN Images img ON img.id_images = id.id_images " +
                    "JOIN Products_Detail pd ON pd.id_product_detail = id.id_product_detail";

            @SuppressWarnings("unchecked")
            List<Object[]> sampleRows = (List<Object[]>) entityManager
                    .createNativeQuery(sampleQuery)
                    .getResultList();

            result.put("images_details_count", imagesDetailsCount);
            result.put("images_count", imagesCount);
            result.put("sample_data", sampleRows);
            result.put("message", "Images data check completed");

        } catch (Exception e) {
            result.put("error", e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    // API endpoint to create sample images for testing
    @PostMapping("/api/admin/create-sample-images")
    @ResponseBody
    public java.util.Map<String, Object> createSampleImages() {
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

            // Get first 3 products
            String getProductsQuery = "SELECT TOP 3 p.id_Product, pd.id_product_detail FROM Products p " +
                    "LEFT JOIN Products_Detail pd ON pd.id_product = p.id_Product " +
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
            result.put("message", "Created " + createdCount + " sample images");
            result.put("created_count", createdCount);

        } catch (Exception e) {
            result.put("success", false);
            result.put("error", e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    // Public API endpoint to create sample images for testing (no authentication required)
    @PostMapping("/api/public/create-sample-images")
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

    // Simple test API endpoint (no authentication required)
    @GetMapping("/api/public/test")
    @ResponseBody
    public java.util.Map<String, Object> testPublicApi() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();
        result.put("success", true);
        result.put("message", "Public API is working!");
        result.put("timestamp", System.currentTimeMillis());
        return result;
    }

    // Test API endpoint to check data with direct query
    @GetMapping("/api/admin/test")
    @ResponseBody
    public List<java.util.Map<String, Object>> getTestData() {
        java.util.List<java.util.Map<String,Object>> list = new java.util.ArrayList<>();

        try {
            // Execute query using repository
            java.util.List<Object[]> rows = productsRepository.fetchProductSummaries();
            System.out.println("Debug - Database rows count: " + rows.size());

            for (Object[] r : rows){
                System.out.println("Debug - Row data: " + java.util.Arrays.toString(r));

                java.util.Map<String,Object> m = new java.util.HashMap<>();
                m.put("id", r[0]);
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("status", r[3] != null ? r[3].toString() : null);
                m.put("brand_name", r[4]);
                m.put("category_name", r[5]);
                m.put("type_name", r[6]);
                m.put("total_quantity", r[7]);
                m.put("brand_id", r[8]);
                m.put("category_id", r[9]);
                m.put("type_id", r[10]);

                System.out.println("Debug - Mapped data: " + m);
                list.add(m);
            }

        } catch (Exception e) {
            System.out.println("Debug - General error: " + e.getMessage());
            e.printStackTrace();
        }

        return list;
    }

    // Products with variants API endpoint
    @GetMapping("/api/admin/products-with-variants")
    @ResponseBody
    public List<java.util.Map<String, Object>> getAllProductsWithVariants() {
        java.util.List<Object[]> rows = productsRepository.fetchProductsWithVariants();
        java.util.List<java.util.Map<String,Object>> list = new java.util.ArrayList<>();
        for (Object[] r : rows){
            java.util.Map<String,Object> m = new java.util.HashMap<>();
            m.put("product_id", r[0]);
            m.put("products_code", r[1]);
            m.put("products_name", r[2]);
            m.put("brand_name", r[3]);
            m.put("category_name", r[4]);
            m.put("variant_id", r[5]);
            m.put("color_name", r[6]);
            m.put("size_name", r[7]);
            m.put("quantity", r[8]);
            m.put("price", r[9]);
            m.put("variant_status", r[10] != null ? r[10].toString() : null);

            // Normalize images_url - ensure correct format
            String imagesUrl = r[11] != null ? r[11].toString().trim() : "";
            // Remove any spaces in the middle of URL
            imagesUrl = imagesUrl.replaceAll("\\s+", "");
            // If URL doesn't start with /images/, add it
            if (!imagesUrl.isEmpty() && !imagesUrl.startsWith("/images/") && !imagesUrl.startsWith("http")) {
                if (imagesUrl.startsWith("/")) {
                    imagesUrl = "/images" + imagesUrl;
                } else {
                    imagesUrl = "/images/" + imagesUrl;
                }
            }
            // Remove any double slashes
            imagesUrl = imagesUrl.replaceAll("//+", "/");
            // Final trim to ensure no leading/trailing spaces
            imagesUrl = imagesUrl.trim();

            m.put("images_url", imagesUrl);
            list.add(m);
        }
        return list;
    }

    // Products detail for color management API endpoint
    @GetMapping("/products-detail")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductsDetail() {
        java.util.List<Object[]> rows = productsRepository.fetchProductsWithVariants();
        java.util.List<java.util.Map<String,Object>> list = new java.util.ArrayList<>();

        System.out.println("Products detail - Number of rows returned: " + rows.size());

        for (Object[] r : rows){
            System.out.println("Products detail - Row data: " + java.util.Arrays.toString(r));

            // Chỉ thêm vào list nếu có product_detail_id (không null)
            if (r[7] != null) { // product_detail_id is now at index 7
                java.util.Map<String,Object> m = new java.util.HashMap<>();
                m.put("product_detail_id", r[7]); // variant_id is now at index 7
                m.put("product_id", r[0]);
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("describe", r[3]); // describe is now at index 3
                m.put("brand_name", r[4]);
                m.put("category_name", r[5]);
                m.put("type_name", r[6]); // type_name is now at index 6
                m.put("color_name", r[8]); // color_name is now at index 8
                m.put("color_code", getColorCodeByName((String) r[8])); // Get color code
                m.put("size_name", r[9]); // size_name is now at index 9
                m.put("quantity", r[10]); // quantity is now at index 10
                m.put("price", r[11]); // price is now at index 11
                m.put("variant_status", r[12] != null ? r[12].toString() : null); // status is now at index 12

                // Normalize images_url - ensure correct format
                String imagesUrl = r[13] != null ? r[13].toString().trim() : "";
                // Remove any spaces in the middle of URL
                imagesUrl = imagesUrl.replaceAll("\\s+", "");
                // If URL doesn't start with /images/, add it
                if (!imagesUrl.isEmpty() && !imagesUrl.startsWith("/images/") && !imagesUrl.startsWith("http")) {
                    if (imagesUrl.startsWith("/")) {
                        imagesUrl = "/images" + imagesUrl;
                    } else {
                        imagesUrl = "/images/" + imagesUrl;
                    }
                }
                // Remove any double slashes
                imagesUrl = imagesUrl.replaceAll("//+", "/");
                // Final trim to ensure no leading/trailing spaces
                imagesUrl = imagesUrl.trim();

                System.out.println("Products detail images_url - Original: " + (r[13] != null ? r[13].toString() : "null") + ", Normalized: " + imagesUrl);
                m.put("images_url", imagesUrl);

                System.out.println("Products detail - Mapped data: " + m);
                list.add(m);
            }
        }

        System.out.println("Products detail - Final list size: " + list.size());
        return list;
    }

    // Helper method to get color code by color name
    private String getColorCodeByName(String colorName) {
        if (colorName == null) return null;
        try {
            return colorRepository.findByName(colorName)
                    .map(color -> color.getColorCode())
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    // API endpoint to get products by color
    @GetMapping("/api/products-by-color/{colorId}")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductsByColor(@PathVariable Long colorId) {
        java.util.List<java.util.Map<String, Object>> list = new java.util.ArrayList<>();

        try {
            String query = "SELECT p.id_Product, p.products_code, p.products_name, " +
                    "       pd.id_product_detail, s.size_name, pd.quantity, pd.price " +
                    "FROM Products_Detail pd " +
                    "JOIN Products p ON p.id_Product = pd.id_product " +
                    "LEFT JOIN Size s ON s.id_size = pd.id_size " +
                    "WHERE pd.id_color = ? " +
                    "ORDER BY p.id_Product ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, colorId)
                    .getResultList();

            for (Object[] r : rows) {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("size_name", r[4] != null ? r[4] : "N/A");
                m.put("quantity", r[5] != null ? r[5] : 0);
                m.put("price", r[6] != null ? r[6] : 0);
                list.add(m);
            }
        } catch (Exception e) {
            System.err.println("Error fetching products by color: " + e.getMessage());
            e.printStackTrace();
        }

        return list;
    }

    // API endpoint to get products by type
    @GetMapping("/api/products-by-type/{typeId}")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductsByType(@PathVariable Long typeId) {
        java.util.List<java.util.Map<String, Object>> list = new java.util.ArrayList<>();

        try {
            String query = "SELECT DISTINCT p.id_Product, p.products_code, p.products_name, " +
                    "       b.brand_name, c.category_name, pd.quantity, pd.price " +
                    "FROM Products_Detail pd " +
                    "JOIN Products p ON p.id_Product = pd.id_product " +
                    "LEFT JOIN Brand b ON b.id_brand = p.id_brand " +
                    "LEFT JOIN Category c ON c.id_category = p.id_category " +
                    "WHERE p.id_type = ? " +
                    "ORDER BY p.id_Product ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, typeId)
                    .getResultList();

            for (Object[] r : rows) {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("brand_name", r[3] != null ? r[3] : "N/A");
                m.put("category_name", r[4] != null ? r[4] : "N/A");
                m.put("quantity", r[5] != null ? r[5] : 0);
                m.put("price", r[6] != null ? r[6] : 0);
                list.add(m);
            }
        } catch (Exception e) {
            System.err.println("Error fetching products by type: " + e.getMessage());
            e.printStackTrace();
        }

        return list;
    }

    // API endpoint to get products by brand
    @GetMapping("/api/products-by-brand/{brandId}")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductsByBrand(@PathVariable Long brandId) {
        java.util.List<java.util.Map<String, Object>> list = new java.util.ArrayList<>();

        try {
            String query = "SELECT p.id_Product, p.products_code, p.products_name, " +
                    "       col.color_name, s.size_name, pd.quantity, pd.price " +
                    "FROM Products_Detail pd " +
                    "JOIN Products p ON p.id_Product = pd.id_product " +
                    "LEFT JOIN Color col ON col.id_color = pd.id_color " +
                    "LEFT JOIN Size s ON s.id_size = pd.id_size " +
                    "WHERE p.id_brand = ? " +
                    "ORDER BY p.id_Product ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, brandId)
                    .getResultList();

            for (Object[] r : rows) {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("color_name", r[3] != null ? r[3] : "N/A");
                m.put("size_name", r[4] != null ? r[4] : "N/A");
                m.put("quantity", r[5] != null ? r[5] : 0);
                m.put("price", r[6] != null ? r[6] : 0);
                list.add(m);
            }
        } catch (Exception e) {
            System.err.println("Error fetching products by brand: " + e.getMessage());
            e.printStackTrace();
        }

        return list;
    }

    // API endpoint to get products by size
    @GetMapping("/api/products-by-size/{sizeId}")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductsBySize(@PathVariable Long sizeId) {
        java.util.List<java.util.Map<String, Object>> list = new java.util.ArrayList<>();

        try {
            String query = "SELECT p.id_Product, p.products_code, p.products_name, " +
                    "       col.color_name, s.size_name, pd.quantity, pd.price " +
                    "FROM Products_Detail pd " +
                    "JOIN Products p ON p.id_Product = pd.id_product " +
                    "LEFT JOIN Color col ON col.id_color = pd.id_color " +
                    "LEFT JOIN Size s ON s.id_size = pd.id_size " +
                    "WHERE pd.id_size = ? " +
                    "ORDER BY p.id_Product ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, sizeId)
                    .getResultList();

            for (Object[] r : rows) {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("products_code", r[1]);
                m.put("products_name", r[2]);
                m.put("color_name", r[3] != null ? r[3] : "N/A");
                m.put("size_name", r[4] != null ? r[4] : "N/A");
                m.put("quantity", r[5] != null ? r[5] : 0);
                m.put("price", r[6] != null ? r[6] : 0);
                list.add(m);
            }
        } catch (Exception e) {
            System.err.println("Error fetching products by size: " + e.getMessage());
            e.printStackTrace();
        }

        return list;
    }

    // Simple test API to check database data
    @GetMapping("/test-db")
    @ResponseBody
    public java.util.Map<String, Object> testDatabase() {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            // Test Colors
            java.util.List<Color> colors = colorRepository.findAll();
            result.put("colors_count", colors.size());
            result.put("colors", colors);

            // Test Products
            java.util.List<Products> products = productsRepository.findAll();
            result.put("products_count", products.size());
            result.put("products", products);

            // Test Products_Detail using native query
            java.util.List<Object[]> productDetails = productsRepository.fetchProductsWithVariants();
            result.put("product_details_count", productDetails.size());
            result.put("product_details_raw", productDetails);

            result.put("status", "success");
        } catch (Exception e) {
            result.put("status", "error");
            result.put("error", e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    // Test API for specific product
    @GetMapping("/test-product/{productId}")
    @ResponseBody
    public java.util.Map<String, Object> testProduct(@PathVariable Long productId) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            // Check if product exists
            Optional<Products> product = productsRepository.findById(productId);
            result.put("product_exists", product.isPresent());
            if (product.isPresent()) {
                result.put("product", product.get());
            }

            // Check product details
            String query = "SELECT pd.id_product_detail, col.color_name, s.size_name, pd.quantity, pd.price " +
                    "FROM Products_Detail pd " +
                    "LEFT JOIN Color col ON col.id_color = pd.id_color " +
                    "LEFT JOIN Size s ON s.id_size = pd.id_size " +
                    "WHERE pd.id_product = ?";

            @SuppressWarnings("unchecked")
            List<Object[]> details = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, productId)
                    .getResultList();

            result.put("product_details_count", details.size());
            result.put("product_details", details);
            result.put("status", "success");
        } catch (Exception e) {
            result.put("status", "error");
            result.put("error", e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    // API endpoint to update product quantity
    @PostMapping("/update-product-quantity")
    @ResponseBody
    @Transactional
    public ResponseEntity<java.util.Map<String, Object>> updateProductQuantity(
            @RequestBody java.util.Map<String, Object> request,
            Principal principal) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Integer newQuantity = Integer.valueOf(request.get("newQuantity").toString());

            System.out.println("Updating quantity for product detail ID: " + productDetailId + " to: " + newQuantity);

            // Find the product detail
            Optional<ProductDetail> productDetailOpt = productDetailRepository.findById(productDetailId);
            if (!productDetailOpt.isPresent()) {
                result.put("success", false);
                result.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(result);
            }

            ProductDetail productDetail = productDetailOpt.get();
            Integer oldQuantity = productDetail.getQuantity() != null ? productDetail.getQuantity() : 0;
            Integer quantityChange = newQuantity - oldQuantity;

            // Không cho phép giảm số lượng (chỉ cho phép tăng)
            if (newQuantity < oldQuantity) {
                result.put("success", false);
                result.put("message", "Không được phép giảm số lượng. Chỉ có thể tăng số lượng hoặc giữ nguyên.");
                System.out.println("❌ Không cho phép giảm số lượng: " + oldQuantity + " -> " + newQuantity);
                return ResponseEntity.badRequest().body(result);
            }

            // Xác định loại thay đổi
            String changeType;
            if (oldQuantity == 0 && newQuantity > 0) {
                changeType = "create"; // Tạo mới
            } else if (quantityChange > 0) {
                changeType = "increase"; // Tăng số lượng
            } else {
                changeType = "set"; // Set trực tiếp (không thay đổi)
            }

            // Lấy thông tin người thay đổi
            String changedBy = principal != null ? principal.getName() : "system";

            // Lưu vào bảng Inventory_History (nếu bảng tồn tại)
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
                            .setParameter(1, productDetailId)
                            .setParameter(2, oldQuantity)
                            .setParameter(3, newQuantity)
                            .setParameter(4, quantityChange)
                            .setParameter(5, changeType)
                            .setParameter(6, changedBy)
                            .executeUpdate();

                    // Flush để đảm bảo insert được commit ngay
                    entityManager.flush();

                    System.out.println("✅ Đã lưu vào Inventory_History: " +
                            "productDetailId=" + productDetailId +
                            ", old=" + oldQuantity +
                            ", new=" + newQuantity +
                            ", change=" + quantityChange +
                            ", type=" + changeType +
                            ", rowsAffected=" + rowsAffected);
                } else {
                    System.out.println("⚠️ Bảng Inventory_History chưa tồn tại. Vui lòng chạy script SQL để tạo bảng.");
                }
            } catch (Exception historyError) {
                // Nếu bảng chưa tồn tại, chỉ log warning, không fail
                System.err.println("❌ LỖI KHI LƯU VÀO Inventory_History:");
                System.err.println("   Message: " + historyError.getMessage());
                System.err.println("   Class: " + historyError.getClass().getName());
                historyError.printStackTrace();
            }

            // Cập nhật số lượng
            productDetail.setQuantity(newQuantity);
            // Update create_date to current time so product appears at top when sorted
            productDetail.setCreateDate(java.time.LocalDateTime.now());
            productDetailRepository.save(productDetail);

            System.out.println("Quantity updated successfully");

            result.put("success", true);
            result.put("message", "Cập nhật số lượng thành công");
            result.put("newQuantity", newQuantity);

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            System.out.println("Error updating quantity: " + e.getMessage());
            e.printStackTrace();

            result.put("success", false);
            result.put("message", "Lỗi khi cập nhật số lượng: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    // API endpoint to update product price
    @PostMapping("/update-product-price")
    @ResponseBody
    @Transactional
    public ResponseEntity<java.util.Map<String, Object>> updateProductPrice(
            @RequestBody java.util.Map<String, Object> request,
            Principal principal) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            java.math.BigDecimal newPrice = new java.math.BigDecimal(request.get("newPrice").toString());

            System.out.println("Updating price for product detail ID: " + productDetailId + " to: " + newPrice);

            // Find the product detail
            Optional<ProductDetail> productDetailOpt = productDetailRepository.findById(productDetailId);
            if (!productDetailOpt.isPresent()) {
                result.put("success", false);
                result.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(result);
            }

            ProductDetail productDetail = productDetailOpt.get();
            java.math.BigDecimal oldPrice = productDetail.getPrice() != null ? productDetail.getPrice() : java.math.BigDecimal.ZERO;

            // Validate price
            if (newPrice.compareTo(java.math.BigDecimal.ZERO) < 0) {
                result.put("success", false);
                result.put("message", "Giá không được nhỏ hơn 0");
                return ResponseEntity.badRequest().body(result);
            }

            // Update price
            productDetail.setPrice(newPrice);
            productDetailRepository.save(productDetail);

            System.out.println("Price updated successfully from " + oldPrice + " to " + newPrice);

            result.put("success", true);
            result.put("message", "Cập nhật giá thành công");
            result.put("oldPrice", oldPrice);
            result.put("newPrice", newPrice);
            return ResponseEntity.ok(result);

        } catch (Exception e) {
            System.err.println("Error updating product price: " + e.getMessage());
            e.printStackTrace();
            result.put("success", false);
            result.put("message", "Lỗi khi cập nhật giá: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    // API endpoint to update product detail status
    @PostMapping("/update-product-detail-status")
    @ResponseBody
    public ResponseEntity<java.util.Map<String, Object>> updateProductDetailStatus(@RequestBody java.util.Map<String, Object> request) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            String newStatus = request.get("newStatus").toString();

            System.out.println("Updating product detail status - ProductDetailId: " + productDetailId + ", NewStatus: " + newStatus);

            // Find the product detail
            Optional<ProductDetail> productDetailOpt = productDetailRepository.findById(productDetailId);
            if (!productDetailOpt.isPresent()) {
                result.put("success", false);
                result.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(result);
            }

            // Validate status
            try {
                ProductDetail.Status status = ProductDetail.Status.valueOf(newStatus);
                ProductDetail productDetail = productDetailOpt.get();
                productDetail.setStatus(status);
                // Update create_date to current time so product appears at top when sorted
                productDetail.setCreateDate(java.time.LocalDateTime.now());
                productDetailRepository.save(productDetail);

                System.out.println("Product detail status updated successfully");

                result.put("success", true);
                result.put("message", "Cập nhật trạng thái thành công");
                result.put("newStatus", newStatus);

                return ResponseEntity.ok(result);

            } catch (IllegalArgumentException e) {
                System.out.println("Invalid status: " + newStatus);
                result.put("success", false);
                result.put("message", "Trạng thái không hợp lệ: " + newStatus);
                return ResponseEntity.badRequest().body(result);
            }

        } catch (Exception e) {
            System.out.println("Error updating product detail status: " + e.getMessage());
            e.printStackTrace();

            result.put("success", false);
            result.put("message", "Lỗi khi cập nhật trạng thái: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    // API endpoint to get images for a product detail
    @GetMapping("/api/admin/product-detail/{productDetailId}/images")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductDetailImages(@PathVariable Long productDetailId) {
        try {
            System.out.println("Fetching images for product detail ID: " + productDetailId);

            // First check if product detail exists
            String checkQuery = "SELECT COUNT(*) FROM Products_Detail WHERE id_product_detail = ?";
            Object countResult = entityManager
                    .createNativeQuery(checkQuery)
                    .setParameter(1, productDetailId)
                    .getSingleResult();

            Long count = 0L;
            if (countResult instanceof Number) {
                count = ((Number) countResult).longValue();
            }

            System.out.println("Product detail exists: " + (count > 0));

            if (count == 0) {
                System.out.println("Product detail not found");
                return List.of();
            }

            // Check if Images_Detail table has any data for this product detail
            String checkImagesQuery = "SELECT COUNT(*) FROM Images_Detail WHERE id_product_detail = ?";
            Object imageCountResult = entityManager
                    .createNativeQuery(checkImagesQuery)
                    .setParameter(1, productDetailId)
                    .getSingleResult();

            Long imageCount = 0L;
            if (imageCountResult instanceof Number) {
                imageCount = ((Number) imageCountResult).longValue();
            }

            System.out.println("Images_Detail count for product detail " + productDetailId + ": " + imageCount);

            // Query to get images for a specific product detail (from Images_Detail or fallback to Products_Detail.id_images)
            String query;
            if (imageCount == 0) {
                // Fallback to Products_Detail.id_images if no Images_Detail found
                System.out.println("No images found in Images_Detail table for product detail " + productDetailId + ", falling back to Products_Detail.id_images");
                query = "SELECT pd.id_images as id_images, img.images_name, img.url_name, 1 as thu_tu_anh, 1 as anh_chinh " +
                        "FROM Products_Detail pd " +
                        "JOIN Images img ON img.id_images = pd.id_images " +
                        "WHERE pd.id_product_detail = ?";
            } else {
                // Use Images_Detail table
                query = "SELECT i.id_images, i.images_name, i.url_name, id.thu_tu_anh, id.anh_chinh " +
                        "FROM Images_Detail id " +
                        "JOIN Images i ON i.id_images = id.id_images " +
                        "WHERE id.id_product_detail = ? " +
                        "ORDER BY id.thu_tu_anh ASC";
            }

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, productDetailId)
                    .getResultList();

            System.out.println("Found " + rows.size() + " images for product detail " + productDetailId);

            List<java.util.Map<String, Object>> images = new java.util.ArrayList<>();

            for (Object[] row : rows) {
                System.out.println("Image row: " + java.util.Arrays.toString(row));
                java.util.Map<String, Object> image = new java.util.HashMap<>();
                image.put("id", row[0]);
                image.put("name", row[1]);

                // Ensure URL has correct format - normalize URL
                String urlName = row[2] != null ? row[2].toString().trim() : "";
                // Remove any spaces in the middle of URL
                urlName = urlName.replaceAll("\\s+", "");
                // If URL doesn't start with /images/, add it
                if (!urlName.isEmpty() && !urlName.startsWith("/images/")) {
                    if (urlName.startsWith("/")) {
                        urlName = "/images" + urlName;
                    } else {
                        urlName = "/images/" + urlName;
                    }
                }
                // Remove any double slashes
                urlName = urlName.replaceAll("//+", "/");
                // Final trim to ensure no leading/trailing spaces
                urlName = urlName.trim();

                System.out.println("Original URL from DB: " + (row[2] != null ? row[2].toString() : "null") + ", Normalized: " + urlName);
                image.put("url", urlName);
                image.put("order", row[3]);
                image.put("isMain", row[4]);
                images.add(image);
            }

            return images;

        } catch (Exception e) {
            System.out.println("Error fetching product detail images: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    // API endpoint to upload general product images (shared by all variants)
    @PostMapping("/upload-general-product-images")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public ResponseEntity<java.util.Map<String, Object>> uploadGeneralProductImages(
            @RequestParam("productId") Long productId,
            @RequestParam("images") List<MultipartFile> files) {

        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            System.out.println("Starting general upload for productId: " + productId + ", files count: " + files.size());

            if (files.isEmpty()) {
                result.put("success", false);
                result.put("message", "Không có file nào được tải lên");
                return ResponseEntity.badRequest().body(result);
            }

            if (files.size() > 100) {
                result.put("success", false);
                result.put("message", "Chỉ được tải lên tối đa 100 hình ảnh");
                return ResponseEntity.badRequest().body(result);
            }

            // Check if product exists
            String checkProductQuery = "SELECT COUNT(*) FROM Products WHERE id_product = ?";
            Object productCountResult = entityManager
                    .createNativeQuery(checkProductQuery)
                    .setParameter(1, productId)
                    .getSingleResult();

            Long productCount = 0L;
            if (productCountResult instanceof Number) {
                productCount = ((Number) productCountResult).longValue();
            }

            if (productCount == 0) {
                result.put("success", false);
                result.put("message", "Không tìm thấy sản phẩm");
                return ResponseEntity.badRequest().body(result);
            }

            // Get current image count for this product
            String countQuery = "SELECT COUNT(*) FROM Images img " +
                    "JOIN Images_Detail id ON id.id_images = img.id_images " +
                    "JOIN Products_Detail pd ON pd.id_product_detail = id.id_product_detail " +
                    "WHERE pd.id_product = ?";
            Object countResult = entityManager
                    .createNativeQuery(countQuery)
                    .setParameter(1, productId)
                    .getSingleResult();

            Long currentCount = 0L;
            if (countResult instanceof Number) {
                currentCount = ((Number) countResult).longValue();
            }

            if (currentCount + files.size() > 100) {
                result.put("success", false);
                result.put("message", "Tổng số ảnh không được vượt quá 100. Hiện tại có " + currentCount + " ảnh");
                return ResponseEntity.badRequest().body(result);
            }

            // Resolve upload directory path (same logic as normal image upload)
            String configured = null;
            try {
                configured = environment.getProperty("app.upload.dir");
                System.out.println("Read upload dir from property: " + configured);
            } catch (Exception e) {
                e.printStackTrace();
            }

            // Resolve upload directory path
            if (configured == null || configured.isBlank()) {
                // Use absolute path as fallback
                configured = "D:/DATN/Datn_clean/src/main/resources/static/images";
                System.out.println("Using fallback path: " + configured);
            } else {
                // Handle relative path
                String originalConfig = configured;
                if (configured.startsWith("./")) {
                    String baseDir = System.getProperty("user.dir");
                    configured = baseDir + java.io.File.separator + configured.substring(2);
                    System.out.println("Resolved relative path (./): " + originalConfig + " -> " + configured);
                } else if (!java.nio.file.Paths.get(configured).isAbsolute()) {
                    // If relative path without ./, prepend user.dir
                    String baseDir = System.getProperty("user.dir");
                    configured = baseDir + java.io.File.separator + configured;
                    System.out.println("Resolved relative path: " + originalConfig + " -> " + configured);
                }
                // Normalize path (handle .. and .)
                String beforeNormalize = configured;
                configured = java.nio.file.Paths.get(configured).normalize().toString();
                System.out.println("Normalized path: " + beforeNormalize + " -> " + configured);
            }

            // Add /products subdirectory
            java.nio.file.Path uploadDir = java.nio.file.Paths.get(configured, "products");
            System.out.println("General images upload directory: " + uploadDir.toAbsolutePath());

            // Create upload directory if it doesn't exist
            try {
                java.nio.file.Files.createDirectories(uploadDir);
                System.out.println("Successfully created/verified general images upload directory");
            } catch (java.io.IOException e) {
                e.printStackTrace();
                result.put("success", false);
                result.put("message", "Không thể tạo thư mục upload: " + uploadDir.toAbsolutePath() + ". Lỗi: " + e.getMessage());
                return ResponseEntity.badRequest().body(result);
            }

            int uploadedCount = 0;

            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);

                if (file.isEmpty()) continue;

                try {
                    // Generate unique filename
                    String originalFilename = file.getOriginalFilename();
                    if (originalFilename == null || !originalFilename.contains(".")) {
                        throw new RuntimeException("Tên file không hợp lệ: " + originalFilename);
                    }

                    String extension = originalFilename.substring(originalFilename.lastIndexOf("."));
                    String filename = "product_" + productId + "_" + System.currentTimeMillis() + "_" + i + extension;

                    // Save file using resolved path
                    java.nio.file.Path destFile = uploadDir.resolve(filename);

                    // Save file
                    file.transferTo(destFile.toFile());

                    // Verify file was saved
                    if (!java.nio.file.Files.exists(destFile)) {
                        throw new java.io.IOException("File transfer completed but file does not exist at destination");
                    }

                    System.out.println("✓ General image saved successfully: " + destFile.toAbsolutePath());
                    System.out.println("✓ File exists after save: " + java.nio.file.Files.exists(destFile));

                    // Save to database using separate method
                    saveGeneralImageToDatabase(originalFilename, "/images/products/" + filename, productId, (int)(currentCount + i + 1), (currentCount == 0 && i == 0));

                    uploadedCount++;

                } catch (Exception e) {
                    System.err.println("Error processing file " + i + ": " + e.getMessage());
                    e.printStackTrace();
                    throw new RuntimeException("Lỗi khi xử lý file " + (i + 1) + ": " + e.getMessage());
                }
            }

            result.put("success", true);
            result.put("message", "Tải lên hình ảnh thành công");
            result.put("uploadedCount", uploadedCount);
            result.put("productId", productId);

        } catch (Exception e) {
            System.out.println("Error uploading general product images: " + e.getMessage());
            e.printStackTrace();

            result.put("success", false);
            result.put("message", "Lỗi khi tải lên hình ảnh: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }

        return ResponseEntity.ok(result);
    }

    // Helper method to save general image to database
    private void saveGeneralImageToDatabase(String originalFilename, String url, Long productId, int order, boolean isMain) {
        try {
            // Insert into Images table
            String insertImageQuery = "INSERT INTO Images (images_name, url_name) VALUES (?, ?)";
            entityManager.createNativeQuery(insertImageQuery)
                    .setParameter(1, originalFilename)
                    .setParameter(2, url)
                    .executeUpdate();

            // Flush to ensure the insert is committed
            entityManager.flush();

            // Get the inserted image ID
            String getIdQuery = "SELECT TOP 1 id_images FROM Images WHERE url_name = ? ORDER BY id_images DESC";
            Object imageIdResult = entityManager
                    .createNativeQuery(getIdQuery)
                    .setParameter(1, url)
                    .getSingleResult();

            Long imageId = 0L;
            if (imageIdResult instanceof Number) {
                imageId = ((Number) imageIdResult).longValue();
            }

            // Get the FIRST product detail for this product (to avoid duplicates)
            String getFirstProductDetailQuery = "SELECT TOP 1 id_product_detail FROM Products_Detail WHERE id_product = ? ORDER BY id_product_detail ASC";
            Object firstProductDetailResult = entityManager
                    .createNativeQuery(getFirstProductDetailQuery)
                    .setParameter(1, productId)
                    .getSingleResult();

            if (firstProductDetailResult != null) {
                Long productDetailId = 0L;
                if (firstProductDetailResult instanceof Number) {
                    productDetailId = ((Number) firstProductDetailResult).longValue();
                }

                // Insert into Images_Detail for the first product detail only
                String insertDetailQuery = "INSERT INTO Images_Detail (id_product_detail, id_images, thu_tu_anh, anh_chinh) VALUES (?, ?, ?, ?)";
                entityManager.createNativeQuery(insertDetailQuery)
                        .setParameter(1, productDetailId)
                        .setParameter(2, imageId)
                        .setParameter(3, order)
                        .setParameter(4, isMain ? 1 : 0)
                        .executeUpdate();

                // Flush to ensure the insert is committed
                entityManager.flush();

                System.out.println("Saved general image " + originalFilename + " with ID: " + imageId + " for product: " + productId + " (product detail: " + productDetailId + ")");
            }

        } catch (Exception e) {
            System.err.println("Error saving general image to database: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Lỗi khi lưu hình ảnh vào database: " + e.getMessage());
        }
    }

    // API endpoint to delete product image (remove from product only)
    @DeleteMapping("/delete-product-image/{imageId}")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public ResponseEntity<java.util.Map<String, Object>> deleteProductImage(
            @PathVariable Long imageId,
            @RequestParam(value = "productId", required = false) Long productId) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            // If productId is provided, check if image belongs to that product and delete only from that product
            if (productId != null) {
                // Check if image belongs to that product (only from Images_Detail)
                String checkInProductQuery = "SELECT COUNT(*) FROM Images_Detail id " +
                        "JOIN Products_Detail pd ON pd.id_product_detail = id.id_product_detail " +
                        "WHERE id.id_images = ? AND pd.id_product = ?";
                Long count = ((Number) entityManager
                        .createNativeQuery(checkInProductQuery)
                        .setParameter(1, imageId)
                        .setParameter(2, productId)
                        .getSingleResult()).longValue();

                if (count == 0) {
                    result.put("success", false);
                    result.put("message", "Hình ảnh không tồn tại trong sản phẩm này");
                    return ResponseEntity.badRequest().body(result);
                }

                // Delete from Images_Detail only for this product (remove from product)
                String deleteDetailQuery = "DELETE FROM Images_Detail WHERE id_images = ? " +
                        "AND id_product_detail IN (SELECT id_product_detail FROM Products_Detail WHERE id_product = ?)";
                int deletedRows = entityManager.createNativeQuery(deleteDetailQuery)
                        .setParameter(1, imageId)
                        .setParameter(2, productId)
                        .executeUpdate();

                if (deletedRows > 0) {
                    result.put("success", true);
                    result.put("message", "Đã xóa hình ảnh khỏi sản phẩm thành công");
                    return ResponseEntity.ok(result);
                }
            }

            // Fallback: Delete from Images_Detail only (remove from product)
            String deleteDetailQuery = "DELETE FROM Images_Detail WHERE id_images = ?";
            int deletedRows = entityManager.createNativeQuery(deleteDetailQuery)
                    .setParameter(1, imageId)
                    .executeUpdate();

            if (deletedRows > 0) {
                result.put("success", true);
                result.put("message", "Đã xóa hình ảnh khỏi sản phẩm thành công");
                return ResponseEntity.ok(result);
            } else {
                result.put("success", false);
                result.put("message", "Hình ảnh không tồn tại trong sản phẩm này");
                return ResponseEntity.badRequest().body(result);
            }

        } catch (Exception e) {
            System.out.println("Error removing image from product: " + e.getMessage());
            e.printStackTrace();

            result.put("success", false);
            result.put("message", "Lỗi khi xóa hình ảnh khỏi sản phẩm: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    // Update product detail color API endpoint
    @PostMapping("/update-product-color")
    @ResponseBody
    public ResponseEntity<java.util.Map<String, Object>> updateProductColor(@RequestBody java.util.Map<String, Object> request) {
        java.util.Map<String, Object> response = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long newColorId = Long.valueOf(request.get("newColorId").toString());

            System.out.println("Updating product detail color - ID: " + productDetailId + ", New Color ID: " + newColorId);

            // Tìm product detail
            java.util.Optional<com.example.datn_meta.Entity.ProductDetail> productDetailOpt =
                    productDetailRepository.findById(productDetailId);

            if (!productDetailOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(response);
            }

            // Tìm màu sắc mới
            java.util.Optional<Color> newColorOpt = colorRepository.findById(newColorId);
            if (!newColorOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy màu sắc");
                return ResponseEntity.badRequest().body(response);
            }

            // Cập nhật màu sắc
            com.example.datn_meta.Entity.ProductDetail productDetail = productDetailOpt.get();
            productDetail.setColor(newColorOpt.get());
            productDetailRepository.save(productDetail);

            response.put("status", "success");
            response.put("message", "Cập nhật màu sắc thành công");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            System.err.println("Error updating product color: " + e.getMessage());
            e.printStackTrace();
            response.put("status", "error");
            response.put("message", "Lỗi khi cập nhật màu sắc: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    // Update product detail size API endpoint
    @PostMapping("/update-product-size")
    @ResponseBody
    public ResponseEntity<java.util.Map<String, Object>> updateProductSize(@RequestBody java.util.Map<String, Object> request) {
        java.util.Map<String, Object> response = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long newSizeId = Long.valueOf(request.get("newSizeId").toString());

            System.out.println("Updating product detail size - ID: " + productDetailId + ", New Size ID: " + newSizeId);

            // Tìm product detail
            java.util.Optional<com.example.datn_meta.Entity.ProductDetail> productDetailOpt =
                    productDetailRepository.findById(productDetailId);

            if (!productDetailOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(response);
            }

            // Tìm kích thước mới
            java.util.Optional<Size> newSizeOpt = sizeRepository.findById(newSizeId);
            if (!newSizeOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy kích thước");
                return ResponseEntity.badRequest().body(response);
            }

            // Cập nhật kích thước
            com.example.datn_meta.Entity.ProductDetail productDetail = productDetailOpt.get();
            productDetail.setSize(newSizeOpt.get());
            productDetailRepository.save(productDetail);

            response.put("status", "success");
            response.put("message", "Cập nhật kích thước thành công");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            System.err.println("Error updating product size: " + e.getMessage());
            e.printStackTrace();
            response.put("status", "error");
            response.put("message", "Lỗi khi cập nhật kích thước: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    // Update product detail brand API endpoint
    @PostMapping("/update-product-brand")
    @ResponseBody
    public ResponseEntity<java.util.Map<String, Object>> updateProductBrand(@RequestBody java.util.Map<String, Object> request) {
        java.util.Map<String, Object> response = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long newBrandId = Long.valueOf(request.get("newBrandId").toString());

            System.out.println("Updating product detail brand - ID: " + productDetailId + ", New Brand ID: " + newBrandId);

            // Tìm product detail
            java.util.Optional<com.example.datn_meta.Entity.ProductDetail> productDetailOpt =
                    productDetailRepository.findById(productDetailId);

            if (!productDetailOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy chi tiết sản phẩm");
                return ResponseEntity.badRequest().body(response);
            }

            // Tìm thương hiệu mới
            java.util.Optional<Brand> newBrandOpt = brandRepository.findById(newBrandId);
            if (!newBrandOpt.isPresent()) {
                response.put("status", "error");
                response.put("message", "Không tìm thấy thương hiệu");
                return ResponseEntity.badRequest().body(response);
            }

            // Cập nhật thương hiệu
            com.example.datn_meta.Entity.ProductDetail productDetail = productDetailOpt.get();
            productDetail.getProduct().setBrand(newBrandOpt.get());
            productDetailRepository.save(productDetail);

            response.put("status", "success");
            response.put("message", "Cập nhật thương hiệu thành công");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            System.err.println("Error updating product brand: " + e.getMessage());
            e.printStackTrace();
            response.put("status", "error");
            response.put("message", "Lỗi khi cập nhật thương hiệu: " + e.getMessage());
            return ResponseEntity.badRequest().body(response);
        }
    }

    // Brand API endpoints
    @GetMapping("/brands/api")
    @ResponseBody
    public List<Brand> getAllBrands() {
        try {
            return brandRepository.findAll();
        } catch (Exception e) {
            System.out.println("Error fetching brands: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    @PostMapping("/brands/api")
    @ResponseBody
    public ResponseEntity<Brand> createBrand(@RequestBody Brand brand) {
        try {
            System.out.println("Creating brand: " + brand.getName());

            // Validation
            if (brand.getName() == null || brand.getName().trim().isEmpty()) {
                System.out.println("Brand name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            // Check for duplicate names
            List<Brand> existingBrands = brandRepository.findAll();
            for (Brand existingBrand : existingBrands) {
                if (existingBrand.getName().trim().equalsIgnoreCase(brand.getName().trim())) {
                    System.out.println("Brand name already exists: " + brand.getName());
                    return ResponseEntity.badRequest().build();
                }
            }

            Brand savedBrand = brandRepository.save(brand);
            System.out.println("Brand created successfully: " + savedBrand.getId());
            return ResponseEntity.ok(savedBrand);
        } catch (Exception e) {
            System.out.println("Error creating brand: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/brands/api/{id}")
    @ResponseBody
    public ResponseEntity<Brand> updateBrand(@PathVariable Long id, @RequestBody Brand brand) {
        try {
            System.out.println("Updating brand ID: " + id + " with name: " + brand.getName());

            // Validation
            if (brand.getName() == null || brand.getName().trim().isEmpty()) {
                System.out.println("Brand name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            Optional<Brand> existingBrand = brandRepository.findById(id);
            if (existingBrand.isPresent()) {
                // Check for duplicate names (excluding current brand)
                List<Brand> allBrands = brandRepository.findAll();
                for (Brand otherBrand : allBrands) {
                    if (!otherBrand.getId().equals(id) &&
                            otherBrand.getName().trim().equalsIgnoreCase(brand.getName().trim())) {
                        System.out.println("Brand name already exists: " + brand.getName());
                        return ResponseEntity.badRequest().build();
                    }
                }

                Brand brandToUpdate = existingBrand.get();
                brandToUpdate.setName(brand.getName().trim());
                Brand updatedBrand = brandRepository.save(brandToUpdate);
                System.out.println("Brand updated successfully: " + updatedBrand.getId());
                return ResponseEntity.ok(updatedBrand);
            }
            System.out.println("Brand not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error updating brand: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/brands/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteBrand(@PathVariable Long id) {
        try {
            if (brandRepository.existsById(id)) {
                brandRepository.deleteById(id);
                System.out.println("Brand deleted successfully: " + id);
                return ResponseEntity.ok().build();
            }
            System.out.println("Brand not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error deleting brand: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Type API endpoints
    @GetMapping("/types/api")
    @ResponseBody
    public List<TypeEntity> getAllTypes() {
        try {
            return typeRepository.findAll();
        } catch (Exception e) {
            System.out.println("Error fetching types: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    @PostMapping("/types/api")
    @ResponseBody
    public ResponseEntity<TypeEntity> createType(@RequestBody TypeEntity type) {
        try {
            System.out.println("Creating type: " + type.getName());

            // Validation
            if (type.getName() == null || type.getName().trim().isEmpty()) {
                System.out.println("Type name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            // Check for duplicate names
            List<TypeEntity> existingTypes = typeRepository.findAll();
            for (TypeEntity existingType : existingTypes) {
                if (existingType.getName().trim().equalsIgnoreCase(type.getName().trim())) {
                    System.out.println("Type name already exists: " + type.getName());
                    return ResponseEntity.badRequest().build();
                }
            }

            TypeEntity savedType = typeRepository.save(type);
            System.out.println("Type created successfully: " + savedType.getId());
            return ResponseEntity.ok(savedType);
        } catch (Exception e) {
            System.out.println("Error creating type: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/types/api/{id}")
    @ResponseBody
    public ResponseEntity<TypeEntity> updateType(@PathVariable Long id, @RequestBody TypeEntity type) {
        try {
            System.out.println("Updating type ID: " + id + " with name: " + type.getName());

            // Validation
            if (type.getName() == null || type.getName().trim().isEmpty()) {
                System.out.println("Type name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            Optional<TypeEntity> existingType = typeRepository.findById(id);
            if (existingType.isPresent()) {
                // Check for duplicate names (excluding current type)
                List<TypeEntity> allTypes = typeRepository.findAll();
                for (TypeEntity otherType : allTypes) {
                    if (!otherType.getId().equals(id) &&
                            otherType.getName().trim().equalsIgnoreCase(type.getName().trim())) {
                        System.out.println("Type name already exists: " + type.getName());
                        return ResponseEntity.badRequest().build();
                    }
                }

                TypeEntity typeToUpdate = existingType.get();
                typeToUpdate.setName(type.getName().trim());
                TypeEntity updatedType = typeRepository.save(typeToUpdate);
                System.out.println("Type updated successfully: " + updatedType.getId());
                return ResponseEntity.ok(updatedType);
            }
            System.out.println("Type not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error updating type: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/types/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteType(@PathVariable Long id) {
        try {
            if (typeRepository.existsById(id)) {
                typeRepository.deleteById(id);
                System.out.println("Type deleted successfully: " + id);
                return ResponseEntity.ok().build();
            }
            System.out.println("Type not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error deleting type: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Update product detail type API endpoint
    @PostMapping("/update-product-type")
    @ResponseBody
    public ResponseEntity<String> updateProductDetailType(@RequestBody java.util.Map<String, Object> request) {
        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long newTypeId = Long.valueOf(request.get("newTypeId").toString());

            System.out.println("Updating product detail type - ProductDetailId: " + productDetailId + ", NewTypeId: " + newTypeId);

            // Find the product detail
            Optional<ProductDetail> productDetailOpt = productDetailRepository.findById(productDetailId);
            if (!productDetailOpt.isPresent()) {
                System.out.println("Product detail not found with ID: " + productDetailId);
                return ResponseEntity.notFound().build();
            }

            // Find the new type
            Optional<TypeEntity> newTypeOpt = typeRepository.findById(newTypeId);
            if (!newTypeOpt.isPresent()) {
                System.out.println("Type not found with ID: " + newTypeId);
                return ResponseEntity.badRequest().build();
            }

            // Update the product's type (not the product detail's type)
            ProductDetail productDetail = productDetailOpt.get();
            Products product = productDetail.getProduct();
            product.setType(newTypeOpt.get());
            productsRepository.save(product);

            System.out.println("Product type updated successfully");
            return ResponseEntity.ok("Product type updated successfully");

        } catch (Exception e) {
            System.out.println("Error updating product type: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Promotion page (admin UI)
    @GetMapping("/promotions")
    public String promotions(Model model, Principal principal){
        if (principal != null){
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/promotions";
    }

    // Promotion API endpoints
    @GetMapping("/promotions/api")
    @ResponseBody
    public List<PromotionDTO> getAllPromotions() {
        try {
            // Auto-mark expired before returning
            try { promotionRepository.markExpired(java.time.LocalDateTime.now()); } catch (Exception ignored) {}
            List<Promotion> list = promotionRepository.findAll();
            return list.stream().map(p -> PromotionDTO.fromEntity(p, safeCountByPromotionId(p.getId()))).toList();
        } catch (Exception e) {
            System.out.println("Error fetching promotions: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    @PostMapping("/promotions/api")
    @ResponseBody
    public ResponseEntity<?> createPromotion(@RequestBody PromotionDTO dto) {
        try {
            System.out.println("=== Creating promotion ===");
            System.out.println("Promotion name: " + dto.getPromotionName());
            System.out.println("Promotion type: " + dto.getPromotionType());
            System.out.println("Discount value: " + dto.getDiscountValue());
            System.out.println("Start date: " + dto.getStartDate());
            System.out.println("End date: " + dto.getEndDate());
            System.out.println("Status: " + dto.getStatus());
            System.out.println("Description: " + dto.getDescription());

            // Validation
            if (dto.getPromotionName() == null || dto.getPromotionName().trim().isEmpty()) {
                String error = "Tên khuyến mãi không được để trống";
                System.out.println("❌ " + error);
                return ResponseEntity.badRequest().body(Map.of("error", error));
            }

            if (dto.getDiscountValue() == null || dto.getDiscountValue().doubleValue() <= 0) {
                String error = "Giá trị giảm phải lớn hơn 0";
                System.out.println("❌ " + error);
                return ResponseEntity.badRequest().body(Map.of("error", error));
            }

            if (dto.getStartDate() == null || dto.getEndDate() == null) {
                String error = "Ngày bắt đầu và ngày kết thúc không được để trống";
                System.out.println("❌ " + error);
                System.out.println("  Start date: " + dto.getStartDate());
                System.out.println("  End date: " + dto.getEndDate());
                return ResponseEntity.badRequest().body(Map.of("error", error));
            }

            if (dto.getStartDate().isAfter(dto.getEndDate())) {
                String error = "Ngày bắt đầu không được sau ngày kết thúc";
                System.out.println("❌ " + error);
                return ResponseEntity.badRequest().body(Map.of("error", error));
            }

            Promotion toSave = dto.toEntity();
            Promotion savedPromotion = promotionRepository.save(toSave);
            System.out.println("✅ Promotion created successfully: " + savedPromotion.getId());
            return ResponseEntity.ok(PromotionDTO.fromEntity(savedPromotion, 0));
        } catch (Exception e) {
            String error = "Lỗi khi tạo khuyến mãi: " + e.getMessage();
            System.out.println("❌ " + error);
            e.printStackTrace();
            return ResponseEntity.badRequest().body(Map.of("error", error));
        }
    }

    @PutMapping("/promotions/api/{id}")
    @ResponseBody
    public ResponseEntity<PromotionDTO> updatePromotion(@PathVariable Long id, @RequestBody PromotionDTO dto) {
        try {
            System.out.println("=== Updating promotion ID: " + id + " ===");
            System.out.println("Promotion name: " + dto.getPromotionName());
            System.out.println("Promotion type: " + dto.getPromotionType());
            System.out.println("Discount value: " + dto.getDiscountValue());
            System.out.println("Status: " + dto.getStatus());
            System.out.println("Start date: " + dto.getStartDate());
            System.out.println("End date: " + dto.getEndDate());
            System.out.println("Description: " + dto.getDescription());

            // Validation
            if (dto.getPromotionName() == null || dto.getPromotionName().trim().isEmpty()) {
                System.out.println("❌ Validation failed: Promotion name is null or empty");
                return ResponseEntity.badRequest().build();
            }

            if (dto.getDiscountValue() == null || dto.getDiscountValue().doubleValue() <= 0) {
                System.out.println("❌ Validation failed: Invalid discount value: " + dto.getDiscountValue());
                return ResponseEntity.badRequest().build();
            }

            if (dto.getStartDate() == null || dto.getEndDate() == null) {
                System.out.println("❌ Validation failed: Start date or end date is null");
                System.out.println("  Start date: " + dto.getStartDate());
                System.out.println("  End date: " + dto.getEndDate());
                return ResponseEntity.badRequest().build();
            }

            if (dto.getStartDate().isAfter(dto.getEndDate())) {
                System.out.println("❌ Validation failed: Start date is after end date");
                return ResponseEntity.badRequest().build();
            }

            Optional<Promotion> existingPromotion = promotionRepository.findById(id);
            if (existingPromotion.isPresent()) {
                Promotion promotionToUpdate = existingPromotion.get();
                promotionToUpdate.setName(dto.getPromotionName().trim());
                promotionToUpdate.setPromotionType(dto.getPromotionTypeEnum());
                promotionToUpdate.setDiscountValue(dto.getDiscountValue());
                promotionToUpdate.setStartDate(dto.getStartDate());
                promotionToUpdate.setEndDate(dto.getEndDate());
                promotionToUpdate.setStatus(dto.getStatusEnum());
                promotionToUpdate.setDescription(dto.getDescription());

                Promotion updatedPromotion = promotionRepository.save(promotionToUpdate);
                System.out.println("Promotion updated successfully: " + updatedPromotion.getId());
                return ResponseEntity.ok(PromotionDTO.fromEntity(updatedPromotion, safeCountByPromotionId(updatedPromotion.getId())));
            }
            System.out.println("Promotion not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error updating promotion: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    @PutMapping("/promotions/api/{id}/status")
    @ResponseBody
    public ResponseEntity<?> updatePromotionStatus(@PathVariable Long id, @RequestParam("status") String status) {
        try {
            Optional<Promotion> existing = promotionRepository.findById(id);
            if (existing.isEmpty()) return ResponseEntity.notFound().build();
            Promotion p = existing.get();
            try {
                Promotion.Status newStatus = Promotion.Status.valueOf(status);
                
                // Không cho phép chuyển từ expired về active/inactive
                if (p.getStatus() == Promotion.Status.expired && newStatus != Promotion.Status.expired) {
                    return ResponseEntity.badRequest().body(java.util.Map.of("error", "Khuyến mãi đã kết thúc, không thể thay đổi trạng thái!"));
                }
                
                // Không cho bật nếu đã hết hạn
                if (newStatus == Promotion.Status.active && p.getEndDate() != null && java.time.LocalDateTime.now().isAfter(p.getEndDate())) {
                    return ResponseEntity.badRequest().body(java.util.Map.of("error", "Khuyến mãi đã hết hạn, không thể bật!"));
                }
                
                p.setStatus(newStatus);
                promotionRepository.save(p);
                return ResponseEntity.ok().build();
            } catch (IllegalArgumentException iae) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Trạng thái không hợp lệ!"));
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    @DeleteMapping("/promotions/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deletePromotion(@PathVariable Long id) {
        try {
            if (promotionRepository.existsById(id)) {
                // Delete promotion details first
                promotionDetailRepository.deleteByPromotionId(id);
                // Then delete promotion
                promotionRepository.deleteById(id);
                System.out.println("Promotion deleted successfully: " + id);
                return ResponseEntity.ok().build();
            }
            System.out.println("Promotion not found with ID: " + id);
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error deleting promotion: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // Promotion Detail API endpoints
    @GetMapping("/promotions/{promotionId}/products")
    @ResponseBody
    public java.util.List<Long> getPromotionProducts(@PathVariable Long promotionId) {
        try {
            java.util.List<PromotionDetail> details = promotionDetailRepository.findByPromotionId(promotionId);
            java.util.List<Long> ids = new java.util.ArrayList<>();
            for (PromotionDetail d : details){ if (d.getProductDetail() != null) ids.add(d.getProductDetail().getId()); }
            return ids;
        } catch (Exception e) {
            System.out.println("Error fetching promotion products: " + e.getMessage());
            e.printStackTrace();
            return java.util.List.of();
        }
    }

    @PostMapping("/promotions/{promotionId}/products")
    @ResponseBody
    @Transactional
    public ResponseEntity<String> addProductsToPromotion(@PathVariable Long promotionId, @RequestBody java.util.List<Long> productDetailIds) {
        try {
            System.out.println("=== Adding products to promotion ===");
            System.out.println("Promotion ID: " + promotionId);
            System.out.println("Product Detail IDs: " + productDetailIds);

            Promotion promotion = promotionRepository.findById(promotionId).orElse(null);
            if (promotion == null) {
                System.out.println("ERROR: Promotion not found with ID: " + promotionId);
                return ResponseEntity.badRequest().body("Promotion not found");
            }

            // Check for duplicate promotions on product variants
            if (productDetailIds != null && !productDetailIds.isEmpty()) {
                java.util.List<String> conflicts = new java.util.ArrayList<>();
                java.time.LocalDateTime now = java.time.LocalDateTime.now();

                for (Long productDetailId : productDetailIds) {
                    if (productDetailId == null) continue;

                    // Check if this variant is already in another active promotion
                    String checkQuery = "SELECT p.promotion_name, p.promotion_id " +
                            "FROM Promotion_Detail pd " +
                            "JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? " +
                            "AND p.promotion_id != ? " +
                            "AND p.status = 'active' " +
                            "AND ? BETWEEN p.start_date AND p.end_date";

                    @SuppressWarnings("unchecked")
                    java.util.List<Object[]> existingPromotions = entityManager
                            .createNativeQuery(checkQuery)
                            .setParameter(1, productDetailId)
                            .setParameter(2, promotionId)
                            .setParameter(3, now)
                            .getResultList();

                    if (!existingPromotions.isEmpty()) {
                        String promoName = (String) existingPromotions.get(0)[0];
                        Long promoId = ((Number) existingPromotions.get(0)[1]).longValue();
                        conflicts.add(String.format("Biến thể đã có trong khuyến mãi: '%s' (ID: %d)", promoName, promoId));
                    }
                }

                if (!conflicts.isEmpty()) {
                    String errorMessage = "Không thể thêm biến thể vì đã có trong khuyến mãi khác:\n" + String.join("\n", conflicts);
                    System.out.println("CONFLICT: " + errorMessage);
                    return ResponseEntity.badRequest().body(errorMessage);
                }
            }

            // Reset existing relations
            promotionDetailRepository.deleteByPromotionId(promotionId);
            System.out.println("Deleted existing promotion details");

            // Attach selected variant (product detail) IDs
            if (productDetailIds != null && !productDetailIds.isEmpty()) {
                int savedCount = 0;
                java.util.List<String> validationErrors = new java.util.ArrayList<>();

                for (Long productDetailId : productDetailIds) {
                    if (productDetailId == null) {
                        System.out.println("Skipping null product detail ID");
                        continue;
                    }

                    System.out.println("Looking for product detail ID: " + productDetailId);
                    com.example.datn_meta.Entity.ProductDetail pd = productDetailRepository.findById(productDetailId).orElse(null);
                    if (pd == null) {
                        System.out.println("WARNING: Product detail not found with ID: " + productDetailId);
                        continue;
                    }

                    // Validation: Nếu là fixed_amount hoặc percentage, check giá sản phẩm
                    if (promotion.getPromotionType() == Promotion.PromotionType.fixed_amount ||
                            promotion.getPromotionType() == Promotion.PromotionType.percentage) {
                        java.math.BigDecimal productPrice = pd.getPrice();
                        java.math.BigDecimal discountValue = promotion.getDiscountValue();
                        java.math.BigDecimal minimumPrice = new java.math.BigDecimal("100000"); // 100k

                        if (productPrice != null && discountValue != null) {
                            java.math.BigDecimal priceAfterDiscount;

                            if (promotion.getPromotionType() == Promotion.PromotionType.fixed_amount) {
                                // Với fixed_amount: price - discountValue
                                priceAfterDiscount = productPrice.subtract(discountValue);
                            } else {
                                // Với percentage: price * (100 - discountValue) / 100
                                java.math.BigDecimal hundred = new java.math.BigDecimal("100");
                                java.math.BigDecimal factor = hundred.subtract(discountValue).max(java.math.BigDecimal.ZERO)
                                        .divide(hundred, 2, java.math.RoundingMode.HALF_UP);
                                priceAfterDiscount = productPrice.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
                            }

                            if (priceAfterDiscount.compareTo(minimumPrice) < 0) {
                                String discountText = promotion.getPromotionType() == Promotion.PromotionType.fixed_amount
                                        ? String.format("Giảm %s₫", discountValue.toPlainString())
                                        : String.format("Giảm %s%%", discountValue.toPlainString());

                                String errorMsg = String.format("Sản phẩm %s (%s): Giá (%s₫) - %s = %s₫ < %s₫",
                                        pd.getProduct().getName() != null ? pd.getProduct().getName() : "N/A",
                                        (pd.getColor() != null ? pd.getColor().getName() : "") + " " + (pd.getSize() != null ? pd.getSize().getName() : ""),
                                        productPrice.toPlainString(),
                                        discountText,
                                        priceAfterDiscount.toPlainString(),
                                        minimumPrice.toPlainString());
                                validationErrors.add(errorMsg);
                                System.out.println("❌ Validation failed: " + errorMsg);
                                continue; // Skip this product
                            }
                        }
                    }

                    PromotionDetail detail = new PromotionDetail();
                    detail.setPromotion(promotion);
                    detail.setProductDetail(pd);
                    promotionDetailRepository.save(detail);
                    savedCount++;
                    System.out.println("✅ Saved promotion detail for product detail ID: " + productDetailId);
                }

                if (!validationErrors.isEmpty()) {
                    String errorMessage = "Không thể áp dụng khuyến mãi cho một số sản phẩm:\n" + String.join("\n", validationErrors);
                    System.out.println("VALIDATION ERRORS: " + errorMessage);
                    return ResponseEntity.badRequest().body(errorMessage);
                }

                System.out.println("Total saved: " + savedCount);
            } else {
                System.out.println("No product detail IDs provided");
            }

            System.out.println("=== Successfully added products to promotion ===");
            return ResponseEntity.ok("Products added successfully");
        } catch (Exception e) {
            System.out.println("ERROR adding products to promotion: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body("Error: " + e.getMessage());
        }
    }

    private long safeCountByPromotionId(Long promotionId){
        try { return promotionDetailRepository.countByPromotionId(promotionId); } catch (Exception e){ return 0; }
    }

    @PostMapping("/promotions/api/check-variants-promotions")
    @ResponseBody
    public java.util.Map<Long, java.util.Map<String, Object>> checkVariantsPromotions(
            @RequestBody java.util.List<Long> productDetailIds,
            @RequestParam(required = false) Long excludePromotionId) {
        java.util.Map<Long, java.util.Map<String, Object>> result = new java.util.HashMap<>();

        if (productDetailIds == null || productDetailIds.isEmpty()) {
            return result;
        }

        java.time.LocalDateTime now = java.time.LocalDateTime.now();

        for (Long productDetailId : productDetailIds) {
            if (productDetailId == null) continue;

            try {
                String checkQuery = "SELECT p.promotion_id, p.promotion_name, p.promotion_type, p.discount_value, p.description " +
                        "FROM Promotion_Detail pd " +
                        "JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                        "WHERE pd.id_product_detail = ? " +
                        "AND p.status = 'active' " +
                        "AND ? BETWEEN p.start_date AND p.end_date";

                if (excludePromotionId != null) {
                    checkQuery += " AND p.promotion_id != ?";
                }

                checkQuery += " ORDER BY p.start_date DESC";

                @SuppressWarnings("unchecked")
                java.util.List<Object[]> existingPromotions;

                if (excludePromotionId != null) {
                    existingPromotions = (java.util.List<Object[]>) entityManager
                            .createNativeQuery(checkQuery)
                            .setParameter(1, productDetailId)
                            .setParameter(2, now)
                            .setParameter(3, excludePromotionId)
                            .getResultList();
                } else {
                    existingPromotions = (java.util.List<Object[]>) entityManager
                            .createNativeQuery(checkQuery)
                            .setParameter(1, productDetailId)
                            .setParameter(2, now)
                            .getResultList();
                }

                if (!existingPromotions.isEmpty()) {
                    Object[] promo = existingPromotions.get(0);
                    java.util.Map<String, Object> promoInfo = new java.util.HashMap<>();
                    promoInfo.put("promotionId", ((Number) promo[0]).longValue());
                    promoInfo.put("promotionName", promo[1]);
                    promoInfo.put("promotionType", promo[2]);
                    promoInfo.put("discountValue", promo[3]);
                    promoInfo.put("description", promo[4]);
                    result.put(productDetailId, promoInfo);
                }
            } catch (Exception e) {
                System.err.println("Error checking promotion for variant " + productDetailId + ": " + e.getMessage());
            }
        }

        return result;
    }

    // Helper to compute discounted price for percentage and fixed_amount
    private java.math.BigDecimal computeDiscountedPrice(java.math.BigDecimal basePrice, Object typeObj, java.math.BigDecimal value){
        try {
            if (basePrice == null || typeObj == null || value == null) return null;
            String type = typeObj.toString();
            if ("percentage".equalsIgnoreCase(type)){
                java.math.BigDecimal hundred = new java.math.BigDecimal("100");
                java.math.BigDecimal factor = hundred.subtract(value).max(java.math.BigDecimal.ZERO).divide(hundred);
                return basePrice.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(type)){
                // Với fixed_amount: phải đảm bảo giá sau giảm >= 100k
                java.math.BigDecimal minimumPrice = new java.math.BigDecimal("100000"); // 100k
                java.math.BigDecimal discountedPrice = basePrice.subtract(value);

                // Nếu giá sau giảm < 100k, không áp dụng khuyến mãi (return null)
                if (discountedPrice.compareTo(minimumPrice) < 0) {
                    System.out.println("⚠️ Không áp dụng khuyến mãi fixed_amount: Giá sản phẩm (" + basePrice +
                            ") - Giảm (" + value + ") = " + discountedPrice + " < " + minimumPrice);
                    return null; // Không áp dụng khuyến mãi
                }

                return discountedPrice.setScale(2, java.math.RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception __){
            return null;
        }
    }

    // DTO for snake_case compatibility with frontend
    public static class PromotionDTO {
        @JsonProperty("promotion_id")
        private Long promotionId;
        @JsonProperty("promotion_name")
        private String promotionName;
        @JsonProperty("promotion_type")
        private String promotionType;
        @JsonProperty("discount_value")
        private java.math.BigDecimal discountValue;
        @JsonProperty("start_date")
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm")
        private java.time.LocalDateTime startDate;
        @JsonProperty("end_date")
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm")
        private java.time.LocalDateTime endDate;
        @JsonProperty("status")
        private String status;
        @JsonProperty("description")
        private String description; // optional, not in schema
        @JsonProperty("product_count")
        private Long productCount;

        public Long getPromotionId() { return promotionId; }
        public String getPromotionName() { return promotionName; }
        public String getPromotionType() { return promotionType; }
        public java.math.BigDecimal getDiscountValue() { return discountValue; }
        public java.time.LocalDateTime getStartDate() { return startDate; }
        public java.time.LocalDateTime getEndDate() { return endDate; }
        public String getStatus() { return status; }
        public String getDescription() { return description; }
        public Long getProductCount() { return productCount; }

        public Promotion toEntity(){
            Promotion p = new Promotion();
            p.setName(this.promotionName);
            p.setPromotionType(getPromotionTypeEnum());
            p.setDiscountValue(this.discountValue);
            p.setStartDate(this.startDate);
            p.setEndDate(this.endDate);
            p.setStatus(getStatusEnum());
            p.setDescription(this.description);
            return p;
        }

        public Promotion.PromotionType getPromotionTypeEnum(){
            try { return Promotion.PromotionType.valueOf(this.promotionType); } catch (Exception e){ return Promotion.PromotionType.percentage; }
        }
        public Promotion.Status getStatusEnum(){
            try { return Promotion.Status.valueOf(this.status); } catch (Exception e){ return Promotion.Status.active; }
        }

        public static PromotionDTO fromEntity(Promotion p, long productCount){
            PromotionDTO dto = new PromotionDTO();
            dto.promotionId = p.getId();
            dto.promotionName = p.getName();
            dto.promotionType = p.getPromotionType() != null ? p.getPromotionType().name() : null;
            dto.discountValue = p.getDiscountValue();
            dto.startDate = p.getStartDate();
            dto.endDate = p.getEndDate();
            dto.status = p.getStatus() != null ? p.getStatus().name() : null;
            dto.description = p.getDescription();
            dto.productCount = productCount;
            return dto;
        }
    }

    // Slideshow page for product images
    @GetMapping("/products/{productId}/slideshow")
    public String productSlideshow(@PathVariable Long productId, Model model, Principal principal) {
        if (principal != null) {
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        model.addAttribute("productId", productId);
        return "admin/product-slideshow";
    }

    // API endpoint to get all images for a product
    @GetMapping("/api/admin/products/{productId}/images")
    @ResponseBody
    public ResponseEntity<List<java.util.Map<String, Object>>> getProductImages(@PathVariable Long productId) {
        try {
            System.out.println("Fetching all images for productId: " + productId);

            // Query to get all unique images for a product
            // Only get images from Images_Detail (not Products_Detail.id_images fallback)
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
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, productId)
                    .getResultList();

            List<java.util.Map<String, Object>> images = new java.util.ArrayList<>();
            for (Object[] row : rows) {
                java.util.Map<String, Object> image = new java.util.HashMap<>();
                image.put("id", row[0]);
                image.put("name", row[1]);

                // Ensure URL has correct format - normalize URL
                String urlName = row[2] != null ? row[2].toString().trim() : "";
                // Remove any spaces in the middle of URL
                urlName = urlName.replaceAll("\\s+", "");
                // If URL doesn't start with /images/, add it
                if (!urlName.isEmpty() && !urlName.startsWith("/images/")) {
                    if (urlName.startsWith("/")) {
                        urlName = "/images" + urlName;
                    } else {
                        urlName = "/images/" + urlName;
                    }
                }
                // Remove any double slashes
                urlName = urlName.replaceAll("//+", "/");
                // Final trim to ensure no leading/trailing spaces
                urlName = urlName.trim();

                System.out.println("Product image URL - Original: " + (row[2] != null ? row[2].toString() : "null") + ", Normalized: " + urlName);
                image.put("url", urlName);
                images.add(image);
            }

            System.out.println("Found " + images.size() + " images for product " + productId);
            return ResponseEntity.ok(images);

        } catch (Exception e) {
            System.out.println("Error fetching product images: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API endpoint to get product details with variants and promotions
    @GetMapping("/api/admin/products/{productId}/details")
    @ResponseBody
    public List<java.util.Map<String, Object>> getProductDetails(@PathVariable Long productId) {
        try {
            System.out.println("Fetching product details for productId: " + productId);

            // Query to get product details with images from Images_Detail table
            String query = "SELECT p.id_Product, p.products_code, p.products_name, p.describe AS describe, " +
                    "       b.brand_name, c.category_name, t.type_name, " +
                    "       pd.id_product_detail, pd.id_color, col.color_name, col.color_code, " +
                    "       pd.id_size, s.size_name, " +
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
                    "WHERE p.id_Product = ? " +
                    "ORDER BY pd.id_product_detail ASC";

            @SuppressWarnings("unchecked")
            List<Object[]> rows = (List<Object[]>) entityManager
                    .createNativeQuery(query)
                    .setParameter(1, productId)
                    .getResultList();

            System.out.println("Query returned " + rows.size() + " rows");

            List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();

            for (Object[] row : rows) {
                System.out.println("Processing row: " + java.util.Arrays.toString(row));

                // Skip rows where product detail is null (product exists but has no variants)
                if (row[7] == null) {
                    System.out.println("Skipping row - product_detail_id is null");
                    continue;
                }

                System.out.println("Image URL for product detail " + row[7] + ": row[16] = " + (row[16] != null ? row[16].toString() : "null"));
                System.out.println("Row length: " + row.length);
                System.out.println("Row indices: 0=id_Product, 1=code, 2=name, 3=describe, 4=brand, 5=category, 6=type, 7=id_detail, 8=id_color, 9=color_name, 10=color_code, 11=id_size, 12=size_name, 13=quantity, 14=price, 15=status, 16=images_url");

                java.util.Map<String, Object> variant = new java.util.HashMap<>();
                variant.put("product_id", row[0]);
                variant.put("products_code", row[1]);
                variant.put("products_name", row[2]);
                variant.put("describe", row[3]);
                variant.put("brand_name", row[4]);
                variant.put("category_name", row[5]);
                variant.put("type_name", row[6]);
                variant.put("product_detail_id", row[7]);
                variant.put("id_color", row[8]);
                variant.put("color_name", row[9] != null ? row[9].toString().trim() : "");
                variant.put("color_code", row[10]);
                variant.put("id_size", row[11]);
                variant.put("size_name", row[12] != null ? row[12].toString().trim() : "");
                variant.put("quantity", row[13]);
                variant.put("price", row[14]);
                variant.put("status", row[15]);

                // Normalize images_url - ensure correct format
                String imagesUrl = row.length > 16 && row[16] != null ? row[16].toString().trim() : "";
                // Remove any spaces in the middle of URL
                imagesUrl = imagesUrl.replaceAll("\\s+", "");
                // If URL doesn't start with /images/, add it
                if (!imagesUrl.isEmpty() && !imagesUrl.startsWith("/images/") && !imagesUrl.startsWith("http")) {
                    if (imagesUrl.startsWith("/")) {
                        imagesUrl = "/images" + imagesUrl;
                    } else {
                        imagesUrl = "/images/" + imagesUrl;
                    }
                }
                // Remove any double slashes
                imagesUrl = imagesUrl.replaceAll("//+", "/");
                // Final trim to ensure no leading/trailing spaces
                imagesUrl = imagesUrl.trim();

                System.out.println("Product detail images_url - Original: " + (row[16] != null ? row[16].toString() : "null") + ", Normalized: " + imagesUrl);
                variant.put("images_url", imagesUrl);
                // Attach active promotion info (if any) and compute discounted price
                Long productDetailId = ((Number) row[7]).longValue();
                System.out.println("=== DEBUG: Checking promotion for product_detail_id: " + productDetailId + " ===");

                String promoQuery =
                        "SELECT p.promotion_id, p.promotion_name, p.promotion_type, p.discount_value, p.start_date, p.end_date, p.status, p.description " +
                                "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                                "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                                "AND CAST(GETDATE() AS DATE) >= CAST(p.start_date AS DATE) " +
                                "AND CAST(GETDATE() AS DATE) <= CAST(p.end_date AS DATE) " +
                                "ORDER BY p.start_date DESC";

                System.out.println("DEBUG: Executing promotion query for product_detail_id: " + productDetailId);
                System.out.println("DEBUG: Promotion query: " + promoQuery);
                System.out.println("DEBUG: Current date (GETDATE()): " + new java.sql.Timestamp(System.currentTimeMillis()));
                @SuppressWarnings("unchecked")
                java.util.List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                        .setParameter(1, productDetailId)
                        .setMaxResults(1)
                        .getResultList();

                if (promoResults != null && !promoResults.isEmpty()) {
                    Object[] prow = promoResults.get(0);
                    System.out.println("DEBUG: Found promotion: " + prow[1] + " (type: " + prow[2] + ")");
                    System.out.println("DEBUG: Promotion dates - start: " + prow[4] + ", end: " + prow[5]);

                    variant.put("promotion_id", prow[0]);
                    variant.put("promotion_name", prow[1]);
                    variant.put("promotion_type", prow[2]);
                    variant.put("discount_value", prow[3]);
                    variant.put("promotion_start_date", prow[4]);
                    variant.put("promotion_end_date", prow[5]);
                    variant.put("promotion_status", prow[6]);
                    variant.put("promotion_description", prow.length > 7 ? prow[7] : null);

                    java.math.BigDecimal basePrice = (java.math.BigDecimal) row[14];
                    java.math.BigDecimal discounted = computeDiscountedPrice(basePrice, (String) prow[2], (java.math.BigDecimal) prow[3]);
                    variant.put("discounted_price", discounted);
                } else {
                    System.out.println("DEBUG: No active promotion found for product_detail_id: " + productDetailId);
                    // Debug: Check why no promotion was found
                    String debugQuery1 = "SELECT COUNT(*) FROM Promotion_Detail WHERE id_product_detail = ?";
                    Object count1 = entityManager.createNativeQuery(debugQuery1).setParameter(1, productDetailId).getSingleResult();
                    System.out.println("DEBUG: Promotion_Detail count for this variant: " + count1);

                    String debugQuery2 = "SELECT pd.id_product_detail, p.promotion_id, p.promotion_name, p.status, p.start_date, p.end_date " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ?";
                    @SuppressWarnings("unchecked")
                    java.util.List<Object[]> debugResults = entityManager.createNativeQuery(debugQuery2).setParameter(1, productDetailId).getResultList();
                    System.out.println("DEBUG: All promotions linked to this variant: " + debugResults.size());
                    for (Object[] dr : debugResults) {
                        System.out.println("DEBUG: - Promotion " + dr[1] + " (" + dr[2] + "): status=" + dr[3] + ", start=" + dr[4] + ", end=" + dr[5]);
                    }

                    variant.put("promotion_id", null);
                    variant.put("promotion_name", null);
                    variant.put("promotion_type", null);
                    variant.put("discount_value", null);
                    variant.put("promotion_start_date", null);
                    variant.put("promotion_end_date", null);
                    variant.put("promotion_status", null);
                    variant.put("promotion_description", null);
                    variant.put("discounted_price", null);
                }

                result.add(variant);
            }

            System.out.println("Returning " + result.size() + " variants");
            return result;
        } catch (Exception e) {
            System.out.println("Error fetching product details: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }


    // API endpoint to set main image for a specific product variant
    @PostMapping("/set-main-image")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public ResponseEntity<java.util.Map<String, Object>> setMainImage(@RequestBody java.util.Map<String, Object> request) {
        java.util.Map<String, Object> result = new java.util.HashMap<>();

        try {
            Long productDetailId = Long.valueOf(request.get("productDetailId").toString());
            Long imageId = Long.valueOf(request.get("imageId").toString());

            System.out.println("Setting main image for product detail: " + productDetailId + ", image: " + imageId);

            // First, set all images for this product detail as not main
            String resetQuery = "UPDATE Images_Detail SET anh_chinh = 0 WHERE id_product_detail = ?";
            entityManager.createNativeQuery(resetQuery)
                    .setParameter(1, productDetailId)
                    .executeUpdate();

            // Check if the image exists for this product detail
            String checkQuery = "SELECT COUNT(*) FROM Images_Detail WHERE id_images = ? AND id_product_detail = ?";
            Long count = ((Number) entityManager.createNativeQuery(checkQuery)
                    .setParameter(1, imageId)
                    .setParameter(2, productDetailId)
                    .getSingleResult()).longValue();

            if (count == 0) {
                // Image doesn't exist for this variant, add it to the variant
                String insertQuery = "INSERT INTO Images_Detail (id_images, id_product_detail, thu_tu_anh, anh_chinh) VALUES (?, ?, 1, 1)";
                entityManager.createNativeQuery(insertQuery)
                        .setParameter(1, imageId)
                        .setParameter(2, productDetailId)
                        .executeUpdate();
                System.out.println("Added image to variant and set as main");
            } else {
                // Update existing image as main
                String setMainQuery = "UPDATE Images_Detail SET anh_chinh = 1 WHERE id_images = ? AND id_product_detail = ?";
                int updatedRows = entityManager.createNativeQuery(setMainQuery)
                        .setParameter(1, imageId)
                        .setParameter(2, productDetailId)
                        .executeUpdate();

                if (updatedRows > 0) {
                    System.out.println("Set existing image as main successfully");
                } else {
                    result.put("success", false);
                    result.put("message", "Không thể đặt ảnh làm chính");
                    return ResponseEntity.badRequest().body(result);
                }
            }

            // Flush to ensure all updates are committed to database
            entityManager.flush();

            result.put("success", true);
            result.put("message", "Đã đặt ảnh chính thành công");

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            System.out.println("Error setting main image: " + e.getMessage());
            e.printStackTrace();
            result.put("success", false);
            result.put("message", "Đặt ảnh chính thất bại: " + e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    // 🧩 CHĂM SÓC KHÁCH HÀNG
    // -------------------------
    @GetMapping("/customer-care")
    public String listContacts(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Contact.ContactStatus status,
            @RequestParam(defaultValue = "0") int page,
            Model model,
            Principal principal
    ) {
        String loginId = principal != null ? principal.getName() : null;
        if (loginId != null) {
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }

        Pageable pageable = PageRequest.of(page, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Contact> contacts = contactService.search(q, status, pageable);
        System.out.println("AdminController - Total contacts found: " + contacts.getTotalElements());
        System.out.println("AdminController - Contacts in page: " + contacts.getNumberOfElements());
        model.addAttribute("contacts", contacts);
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        model.addAttribute("allStatuses", Contact.ContactStatus.values());
        return "admin/customer-care";
    }

    @GetMapping("/customer-care/{id}")
    public String viewContact(@PathVariable Long id, Model model, Principal principal) {
        String loginId = principal != null ? principal.getName() : null;
        if (loginId != null) {
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }

        try {
            Contact contact = contactService.get(id);
            model.addAttribute("contact", contact);

            // Lấy tin nhắn từ ContactMessage nếu có
            try {
                List<ContactMessage> messages = contactMessageService.getMessagesByContactId(id);
                model.addAttribute("messages", messages);
            } catch (Exception e) {
                // Nếu bảng ContactMessage chưa tồn tại, dùng dữ liệu cũ
                model.addAttribute("messages", new java.util.ArrayList<>());
            }
        } catch (Exception e) {
            model.addAttribute("error", "Bảng Contact chưa được tạo trong database hoặc không tìm thấy liên hệ.");
            return "redirect:/admin/customer-care";
        }
        return "admin/customer-care-detail";
    }

    @PostMapping("/customer-care/{id}/reply")
    public String replyContact(
            @PathVariable Long id,
            @RequestParam("replyContent") String replyContent,
            RedirectAttributes redirect
    ) {
        try {
            // Thử dùng ContactMessageService nếu có
            try {
                contactMessageService.sendAdminMessage(id, replyContent);
                redirect.addFlashAttribute("success", "Đã gửi phản hồi thành công!");
            } catch (Exception e) {
                // Fallback về cách cũ nếu bảng ContactMessage chưa tồn tại
                Contact contact = contactService.get(id);
                contact.setResponse(replyContent);
                contact.setStatus(Contact.ContactStatus.replied);
                contact.setUpdatedAt(java.time.LocalDateTime.now());
                contactService.save(contact);
                redirect.addFlashAttribute("success", "Đã phản hồi liên hệ thành công!");
            }
            return "redirect:/admin/customer-care/" + id;
        } catch (Exception e) {
            redirect.addFlashAttribute("error", "Lỗi: " + e.getMessage());
            return "redirect:/admin/customer-care";
        }
    }

    @PostMapping("/customer-care/{id}/ignore")
    public String ignoreContact(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            contactService.updateStatus(id, Contact.ContactStatus.ignored);
            redirect.addFlashAttribute("info", "Đã bỏ qua liên hệ.");
        } catch (Exception e) {
            redirect.addFlashAttribute("error", "Lỗi: " + e.getMessage());
        }
        return "redirect:/admin/customer-care";
    }

    @PostMapping("/customer-care/{id}/delete")
    public String deleteContact(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            contactService.delete(id);
            redirect.addFlashAttribute("success", "Xóa liên hệ thành công!");
        } catch (Exception e) {
            redirect.addFlashAttribute("error", "Lỗi: " + e.getMessage());
        }
        return "redirect:/admin/customer-care";
    }

    // Gửi tin nhắn mới từ admin (AJAX)
    @PostMapping("/customer-care/{id}/message")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendAdminMessage(
            @PathVariable("id") Long id,
            @RequestParam("content") String content
    ) {
        System.out.println("========== ADMIN MESSAGE REQUEST ==========");
        System.out.println("Contact ID: " + id);
        System.out.println("Content: " + content);

        Map<String, Object> response = new HashMap<>();
        try {
            ContactMessage message = contactMessageService.sendAdminMessage(id, content);
            System.out.println("✅ Message sent successfully, ID: " + message.getId());
            response.put("success", true);
            response.put("message", "Gửi tin nhắn thành công!");
            response.put("messageId", message.getId());
            response.put("createdAt", message.getCreatedAt().toString());
        } catch (Exception e) {
            System.err.println("❌ Error sending admin message: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Lỗi khi gửi tin nhắn: " + e.getMessage());
        }
        return ResponseEntity.ok(response);
    }

    // API endpoint để fetch messages cho auto-refresh
    @GetMapping("/customer-care/{id}/messages")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getMessages(
            @PathVariable("id") Long id
    ) {
        Map<String, Object> response = new HashMap<>();
        try {
            Contact contact = contactService.get(id);
            List<ContactMessage> messages = contactMessageService.getMessagesByContactId(id);

            List<Map<String, Object>> messagesData = new ArrayList<>();
            for (ContactMessage msg : messages) {
                Map<String, Object> msgData = new HashMap<>();
                msgData.put("id", msg.getId());
                msgData.put("content", msg.getContent());
                msgData.put("type", msg.getType().name());
                msgData.put("createdAt", msg.getCreatedAt().toString());
                messagesData.add(msgData);
            }

            response.put("success", true);
            response.put("messages", messagesData);
            response.put("contactId", id);
            response.put("customerName", contact.getCustomer() != null && contact.getCustomer().getName() != null
                    ? contact.getCustomer().getName() : "Khách hàng");
            response.put("oldMessage", contact.getMessage()); // Tin nhắn cũ từ Contact nếu không có ContactMessage
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", "Lỗi khi tải tin nhắn: " + e.getMessage());
        }
        return ResponseEntity.ok(response);
    }

}


