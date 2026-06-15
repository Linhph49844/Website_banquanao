package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Contact;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Images;
import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.InvoiceDetail;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.InvoiceDetailRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.ContactService;
import com.example.datn_meta.Service.ContactMessageService;
import com.example.datn_meta.Service.CustomerService;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller

public class MyController {
    // Dung cho trường hợp login bằng email hay gg fb thì đều có thể mapping tới các đường dẫn khác k bị lỗi mapping
    @Autowired
    private UserDao userDao;

    @Autowired
    private ProductDetailRepository productDetailRepository;

    @Autowired
    private InvoiceDetailRepository invoiceDetailRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ContactService contactService;

    @Autowired
    private ContactMessageService contactMessageService;

    @Autowired
    private CustomerService customerService;

    // Trang chủ sau khi login thành công
    @GetMapping({"/", "/homePage"})
    public String homePage(Model model, Principal principal) {
//        model.addAttribute("username", principal.getName());
        String loginId = principal != null ? principal.getName() : null;
        if (loginId != null) {
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }

        // ========== LẤY TOP 4 BIẾN THỂ BÁN CHẠY NHẤT TRONG THÁNG TRƯỚC ==========
        // Tính tháng trước: Nếu hiện tại là tháng 12 thì lấy tháng 11
        LocalDate now = LocalDate.now();
        int currentYear = now.getYear();
        int currentMonth = now.getMonthValue();

        // Tính tháng trước
        int previousMonth = currentMonth - 1;
        int previousYear = currentYear;
        if (previousMonth == 0) {
            previousMonth = 12;
            previousYear = currentYear - 1;
        }

        // Tạo khoảng thời gian cho tháng trước (dùng LocalDate cho deliveryDate)
        LocalDate startOfPreviousMonth = LocalDate.of(previousYear, previousMonth, 1);
        LocalDate endOfPreviousMonth = startOfPreviousMonth.plusMonths(1).minusDays(1);

        System.out.println("=== Sản phẩm bán chạy nhất tháng qua ===");
        System.out.println("Tháng hiện tại: " + currentMonth + "/" + currentYear);
        System.out.println("Tháng trước: " + previousMonth + "/" + previousYear);
        System.out.println("Từ: " + startOfPreviousMonth);
        System.out.println("Đến: " + endOfPreviousMonth);

        // Lấy tất cả InvoiceDetail từ các hóa đơn (Invoice) đã xác nhận trở lên
        // Dựa vào hóa đơn để tính số lượng bán được của từng biến thể
        List<InvoiceDetail> allDetails = invoiceDetailRepository.findAllDeliveredWithInvoiceAndProduct();

        // Tính tổng số lượng bán được cho từng ProductDetail (biến thể) trong tháng trước
        // Dựa vào InvoiceDetail từ các hóa đơn
        Map<Long, Integer> variantSales = new HashMap<>();
        Map<Long, ProductDetail> variantMap = new HashMap<>();

        for (InvoiceDetail detail : allDetails) {
            Invoice invoice = detail.getInvoice();
            Invoice.InvoiceStatus status = invoice.getStatus();

            // Chỉ tính các hóa đơn đã xác nhận, đang vận chuyển, hoặc đã giao
            if (status == Invoice.InvoiceStatus.confirmed ||
                    status == Invoice.InvoiceStatus.shipping ||
                    status == Invoice.InvoiceStatus.delivered) {

                // Kiểm tra ngày giao hàng của hóa đơn có trong tháng trước không
                // Ưu tiên dùng deliveryDate, nếu không có thì dùng transactionDate từ Payments
                LocalDate deliveryDate = invoice.getDeliveryDate();
                LocalDateTime transactionDate = invoice.getTransactionDate();

                boolean isInPreviousMonth = false;
                if (deliveryDate != null) {
                    // Kiểm tra deliveryDate của hóa đơn có trong tháng trước không
                    isInPreviousMonth = !deliveryDate.isBefore(startOfPreviousMonth) &&
                            !deliveryDate.isAfter(endOfPreviousMonth);
                } else if (transactionDate != null) {
                    // Nếu không có deliveryDate, dùng transactionDate từ Payments
                    LocalDate transactionDateOnly = transactionDate.toLocalDate();
                    isInPreviousMonth = !transactionDateOnly.isBefore(startOfPreviousMonth) &&
                            !transactionDateOnly.isAfter(endOfPreviousMonth);
                }

                // Chỉ tính các biến thể được mua trong tháng trước (dựa vào hóa đơn)
                if (isInPreviousMonth) {
                    ProductDetail pd = detail.getProductDetail();
                    Long variantId = pd.getId();
                    int quantity = detail.getQuantity();

                    // Tính tổng số lượng bán được cho biến thể này trong tháng trước
                    // (từ các hóa đơn trong tháng trước)
                    variantSales.put(variantId, variantSales.getOrDefault(variantId, 0) + quantity);
                    variantMap.put(variantId, pd);
                }
            }
        }

        System.out.println("Số lượng biến thể được mua trong tháng trước (từ hóa đơn): " + variantSales.size());

        // Sắp xếp theo số lượng bán được giảm dần và lấy top 4
        // Hiển thị những biến thể được mua nhiều nhất trong tháng trước
        List<ProductDetail> featuredProducts = variantSales.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                .limit(4)
                .map(entry -> variantMap.get(entry.getKey()))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        System.out.println("Top 4 biến thể bán chạy nhất tháng qua: " + featuredProducts.size());

        // ========== LẤY TOP 4 BIẾN THỂ MỚI NHẤT ==========
        // Lấy tất cả ProductDetail active và sắp xếp theo createDate DESC
        List<ProductDetail> allNewProducts = productDetailRepository.findAllActiveWithEagerFetch();

        // Sắp xếp theo createDate DESC và lấy top 4
        List<ProductDetail> newProducts = allNewProducts.stream()
                .sorted((pd1, pd2) -> {
                    if (pd1.getCreateDate() != null && pd2.getCreateDate() != null) {
                        return pd2.getCreateDate().compareTo(pd1.getCreateDate());
                    }
                    if (pd1.getCreateDate() != null) return -1;
                    if (pd2.getCreateDate() != null) return 1;
                    // Nếu cả 2 đều null, sắp xếp theo id DESC
                    return Long.compare(pd2.getId(), pd1.getId());
                })
                .limit(4)
                .collect(Collectors.toList());

        // ========== LẤY ẢNH CHÍNH CHO CẢ 2 DANH SÁCH ==========
        List<ProductDetail> allProductsForImages = new ArrayList<>();
        allProductsForImages.addAll(featuredProducts);
        allProductsForImages.addAll(newProducts);

        for (ProductDetail pd : allProductsForImages) {
            try {
                // Query để lấy ảnh chính (anh_chinh = 1) hoặc ảnh đầu tiên của variant
                String imageQuery = "SELECT TOP 1 img.id_images, img.images_name, img.url_name " +
                        "FROM Images_Detail id " +
                        "JOIN Images img ON img.id_images = id.id_images " +
                        "WHERE id.id_product_detail = ? " +
                        "ORDER BY id.anh_chinh DESC, id.thu_tu_anh ASC";

                @SuppressWarnings("unchecked")
                List<Object[]> imageRows = entityManager.createNativeQuery(imageQuery)
                        .setParameter(1, pd.getId())
                        .getResultList();

                if (!imageRows.isEmpty()) {
                    Object[] imgRow = imageRows.get(0);
                    Long imgId = ((Number) imgRow[0]).longValue();
                    String imgName = (String) imgRow[1];
                    String imgUrl = (String) imgRow[2];

                    // Tạo đối tượng Images và set vào ProductDetail
                    Images mainImg = Images.builder()
                            .id(imgId)
                            .name(imgName)
                            .url(imgUrl)
                            .build();
                    pd.setMainImage(mainImg);
                }
            } catch (Exception e) {
                System.err.println("Error fetching main image for product detail " + pd.getId() + ": " + e.getMessage());
            }
        }

        model.addAttribute("products", featuredProducts); // Sản phẩm nổi bật (bán chạy nhất)
        model.addAttribute("newProducts", newProducts); // Sản phẩm mới

        return "App/homePage";
    }

    // Xử lý form liên hệ từ trang chủ
    @PostMapping("/contact")
    @org.springframework.web.bind.annotation.ResponseBody
    public ResponseEntity<Map<String, Object>> submitContact(
            @RequestParam("subject") String subject,
            @RequestParam("message") String message,
            @org.springframework.security.core.annotation.AuthenticationPrincipal Object principal
    ) {

        System.out.println("========== CONTACT FORM SUBMITTED ==========");
        System.out.println("Subject: " + subject);
        System.out.println("Message: " + message);

        Map<String, Object> response = new HashMap<>();

        // Kiểm tra đăng nhập - YÊU CẦU ĐĂNG NHẬP
        if (principal == null) {
            response.put("success", false);
            response.put("message", "Vui lòng đăng nhập để gửi liên hệ!");
            response.put("redirect", "/auth/login");
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).body(response);
        }

        // Lấy authentication từ SecurityContext
        org.springframework.security.core.Authentication authentication =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();

        System.out.println("Authentication: " + (authentication != null ? authentication.getName() : "null"));
        System.out.println("Is authenticated: " + (authentication != null && authentication.isAuthenticated() && !"anonymousUser".equals(authentication.getName())));

        try {
            // Validate input
            if (subject == null || subject.trim().isEmpty()) {
                System.out.println("Validation failed: Subject is empty");
                response.put("success", false);
                response.put("message", "Vui lòng nhập chủ đề!");
                return ResponseEntity.ok(response);
            }

            if (message == null || message.trim().isEmpty()) {
                System.out.println("Validation failed: Message is empty");
                response.put("success", false);
                response.put("message", "Vui lòng nhập nội dung!");
                return ResponseEntity.ok(response);
            }

            System.out.println("Creating Contact entity...");
            // Tạo Contact entity
            LocalDateTime now = LocalDateTime.now();
            Contact contact = Contact.builder()
                    .subject(subject.trim())
                    .message(message.trim())
                    .status(Contact.ContactStatus.pending)
                    .createdAt(now)
                    .updatedAt(now) // Set updated_at khi tạo mới để sắp xếp đúng
                    .build();

            System.out.println("Contact entity created: " + contact.getSubject());

            // Nếu user đã đăng nhập, lấy customer
            if (authentication != null && authentication.isAuthenticated() && !"anonymousUser".equals(authentication.getName())) {
                try {
                    System.out.println("User is logged in, getting customer...");

                    Users user = null;
                    Object authPrincipal = authentication.getPrincipal();

                    // Xử lý các loại principal khác nhau
                    if (authPrincipal instanceof Users) {
                        user = (Users) authPrincipal;
                        System.out.println("Principal is Users instance");
                    } else if (authPrincipal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
                        String loginId = ud.getUsername();
                        System.out.println("Principal is UserDetails, loginId: " + loginId);
                        user = userDao.findByEmailOrPhone(loginId).orElse(null);
                    } else if (authPrincipal instanceof org.springframework.security.oauth2.core.user.OAuth2User oau) {
                        String email = oau.getAttribute("email");
                        System.out.println("Principal is OAuth2User, email: " + email);
                        if (email != null) {
                            user = userDao.findByEmail(email).orElse(null);
                        }
                    }

                    if (user != null) {
                        System.out.println("User found: " + user.getFullName() + " (ID: " + user.getUserId() + ")");
                        Customers customer = customerService.getOrCreateFor(user);
                        System.out.println("Customer retrieved/created: " + customer.getName() + " (ID: " + customer.getId() + ")");
                        contact.setCustomer(customer);
                        System.out.println("✅ Customer set on contact: customer_id=" + customer.getId());
                    } else {
                        System.out.println("⚠️ User not found in database");
                    }
                } catch (Exception e) {
                    System.err.println("❌ Error getting customer: " + e.getMessage());
                    e.printStackTrace();
                    // Tiếp tục lưu contact không có customer (khách ẩn danh)
                    System.out.println("⚠️ Continuing to save contact without customer (anonymous)");
                }
            } else {
                System.out.println("ℹ️ User is not logged in, saving as anonymous contact");
            }

            System.out.println("Contact before save - customer_id: " + (contact.getCustomer() != null ? contact.getCustomer().getId() : "NULL"));

            // Lưu contact
            System.out.println("Attempting to save contact to database...");
            try {
                Contact saved = contactService.save(contact);
                System.out.println("✅ Contact saved successfully with ID: " + saved.getId());

                // Tạo ContactMessage đầu tiên từ tin nhắn ban đầu
                try {
                    contactMessageService.sendCustomerMessage(saved.getId(), message.trim());
                    System.out.println("✅ ContactMessage created for initial message");
                } catch (Exception e) {
                    // Bỏ qua nếu bảng ContactMessage chưa tồn tại, dùng dữ liệu cũ từ Contact
                    System.out.println("⚠️ ContactMessage table not available, using legacy Contact.message field");
                }

                response.put("success", true);
                response.put("message", "Gửi liên hệ thành công! Chúng tôi sẽ phản hồi sớm nhất có thể.");
                response.put("contactId", saved.getId());
            } catch (RuntimeException e) {
                // Lỗi do bảng chưa tồn tại hoặc lỗi khác
                System.err.println("❌ Error saving contact: " + e.getMessage());
                e.printStackTrace();
                response.put("success", false);
                String errorMsg = e.getMessage();
                if (errorMsg != null && errorMsg.contains("Contact")) {
                    response.put("message", "Bảng Contact chưa được tạo trong database. Vui lòng liên hệ quản trị viên.");
                } else {
                    response.put("message", "Lỗi khi lưu liên hệ: " + errorMsg);
                }
            } catch (Exception e) {
                System.err.println("❌ Unexpected error saving contact: " + e.getMessage());
                e.printStackTrace();
                response.put("success", false);
                response.put("message", "Lỗi khi lưu liên hệ: " + e.getMessage());
            }
        } catch (Exception e) {
            System.err.println("❌ Unexpected error in submitContact: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Có lỗi xảy ra: " + e.getMessage());
        }

        System.out.println("Response: " + response);
        System.out.println("========== END CONTACT FORM ==========");
        return ResponseEntity.ok(response);
    }

    // Test endpoint để kiểm tra bảng Contact
    @GetMapping("/test-contact")
    @org.springframework.web.bind.annotation.ResponseBody
    public ResponseEntity<Map<String, Object>> testContact() {
        Map<String, Object> response = new HashMap<>();
        try {
            // Thử tạo và lưu một contact test
            Contact testContact = Contact.builder()
                    .subject("Test Contact")
                    .message("This is a test message")
                    .status(Contact.ContactStatus.pending)
                    .createdAt(LocalDateTime.now())
                    .build();

            Contact saved = contactService.save(testContact);
            response.put("success", true);
            response.put("message", "Test contact saved successfully with ID: " + saved.getId());
            response.put("contactId", saved.getId());
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", "Error: " + e.getMessage());
            response.put("errorType", e.getClass().getName());
            e.printStackTrace();
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/employee/staff")
    public String dashStaff(Model model, Principal principal) {
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        }
        return "employee/staff";
    }

}
