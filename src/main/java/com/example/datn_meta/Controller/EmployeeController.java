package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import com.example.datn_meta.Service.ContactMessageService;
import com.example.datn_meta.Service.ContactService;
import com.example.datn_meta.Service.CustomerService;
import com.example.datn_meta.Service.ProductService;
import jakarta.mail.Address;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
@Controller
@RequestMapping("/employee")
public class EmployeeController {
    @Autowired
    private ContactMessageService contactMessageService;
    @Autowired
    private UserDao userDao;

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductsRepository productsRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private CustomerRepository customersRepository;
    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CustomerService customerService;
    @Autowired
    private ContactRepository contactRepository;
    @Autowired
    private ContactService contactService;
// =======================
    // HÀM LẤY TRẠNG THÁI SP
    // =======================

    private String getStatus(Products p) {
        int total = 0;

        if (p.getProductDetails() != null) {
            for (ProductDetail d : p.getProductDetails()) {
                if (d.getQuantity() != null) {
                    total += d.getQuantity();
                }
            }
        }

        if (total == 0) return "HẾT HÀNG";
        return "ĐANG BÁN";
    }
    @GetMapping("/dashboard")
    public String dashboard() {
        return "redirect:/employee/point-of-sale";
    }

    @GetMapping("/products")
    public String viewProducts(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "brandId", required = false) Long brandId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "status", required = false) String status,
            Model model,
            Principal principal) {

        // Lấy tên nhân viên (DÙNG findByEmailOrPhone giống chỗ khác)
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        } else {
            model.addAttribute("fullName", "Nhân viên");
        }

        // Lọc sản phẩm
        List<Products> list = productService.findByFilters(keyword, brandId, categoryId, null);

        // Nếu có lọc trạng thái
        if (status != null && !status.isBlank()) {
            list = list.stream()
                    .filter(p -> getStatus(p).equalsIgnoreCase(status))
                    .toList();
        }

        model.addAttribute("products", list);

        // Tính tổng số lượng
        Map<Long, Integer> totalMap = new HashMap<>();
        Map<Long, String> statusMap = new HashMap<>();

        for (Products p : list) {
            int sum = 0;

            if (p.getProductDetails() != null) {
                for (ProductDetail d : p.getProductDetails()) {
                    if (d.getQuantity() != null) {
                        sum += d.getQuantity();
                    }
                }
            }

            totalMap.put(p.getId(), sum);
            statusMap.put(p.getId(), getStatus(p));
        }

        model.addAttribute("totalMap", totalMap);
        model.addAttribute("statusMap", statusMap);

        // Dữ liệu dropdown
        model.addAttribute("brands", brandRepository.findAll());
        model.addAttribute("categories", categoryRepository.findAll());

        return "employee/products";
    }
    @GetMapping("/product-detail")
    public String productDetail(
            @RequestParam("id") Long productId,
            @RequestParam(value = "colorId", required = false) Long colorId,
            @RequestParam(value = "sizeId", required = false) Long sizeId,
            @RequestParam(value = "status", required = false) String status,
            Model model,
            Principal principal
    ) {

        // Lấy tên employee
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        }

        // Lấy sản phẩm
        Products product = productsRepository.findById(productId).orElse(null);
        if (product == null) {
            return "redirect:/employee/products";
        }
        model.addAttribute("product", product);

        // Lấy biến thể SP
        List<ProductDetail> details = product.getProductDetails();

        // Lọc theo màu
        if (colorId != null) {
            details = details.stream()
                    .filter(d -> d.getColor().getId().equals(colorId))
                    .toList();
        }

        // Lọc theo size
        if (sizeId != null) {
            details = details.stream()
                    .filter(d -> d.getSize().getId().equals(sizeId))
                    .toList();
        }

        // Lọc theo trạng thái
        if (status != null && !status.isBlank()) {
            details = details.stream()
                    .filter(d -> d.getStatus().name().equalsIgnoreCase(status))
                    .toList();
        }

        model.addAttribute("details", details);

        // Đổ dropdown màu – size – status
        model.addAttribute("colors", productService.getAllColors());
        model.addAttribute("sizes", productService.getAllSizes());

        return "employee/product-detail";
    }



    @GetMapping("/customers")
    public String listCustomers(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "phone",   required = false) String phone,
            @RequestParam(value = "gender",  required = false) String gender,
            @RequestParam(value = "status",  required = false) String status,
            Model model,
            Principal principal
    ) {

        // Lấy tên nhân viên
        String loginId = principal.getName();
        Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (user != null) {
            model.addAttribute("fullName", user.getFullName());
        }

        // Lấy tất cả khách hàng
        List<Customers> list = customersRepository.findAll();

        // 1) Loại bỏ toàn bộ khách tên "Khách lẻ"
        list = list.stream()
                .filter(c -> c.getName() == null ||
                        !c.getName().equalsIgnoreCase("Khách lẻ"))
                .toList();

        // 2) Lọc từ khóa (theo tên/email/SDT)
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.toLowerCase();
            list = list.stream()
                    .filter(c ->
                            (c.getName()  != null && c.getName().toLowerCase().contains(kw)) ||
                                    (c.getEmail() != null && c.getEmail().toLowerCase().contains(kw)) ||
                                    (c.getPhone() != null && c.getPhone().toLowerCase().contains(kw))
                    )
                    .toList();
        }

        // 3) Lọc SĐT riêng (ưu tiên chính xác hơn, có thể contains hoặc equals)
        if (phone != null && !phone.isBlank()) {
            list = list.stream()
                    .filter(c -> c.getPhone() != null &&
                            c.getPhone().contains(phone))   // hoặc .equals(phone) nếu muốn trùng tuyệt đối
                    .toList();
        }

        // 4) Lọc giới tính
        if (gender != null && !gender.isBlank()) {
            list = list.stream()
                    .filter(c -> c.getGender() != null &&
                            c.getGender().name().equalsIgnoreCase(gender))
                    .toList();
        }

        // 5) Lọc trạng thái
        if (status != null && !status.isBlank()) {
            list = list.stream()
                    .filter(c -> c.getStatus().name().equalsIgnoreCase(status))
                    .toList();
        }

        model.addAttribute("customers", list);
        model.addAttribute("keyword", keyword);
        model.addAttribute("phone", phone);
        model.addAttribute("gender", gender);
        model.addAttribute("status", status);

        return "employee/customers";
    }


    @GetMapping("/customers/api/{id}")
    @ResponseBody
    public Map<String, Object> getCustomerDetail(@PathVariable Long id) {

        Customers customer = customersRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khách hàng"));

        Map<String, Object> json = new HashMap<>();

        json.put("id", customer.getId());
        json.put("name", customer.getName());
        json.put("email", customer.getEmail());
        json.put("phone", customer.getPhone());

        // lấy địa chỉ đầu tiên
        List<Addresses> addrList = customer.getAddresses();
        if (addrList != null && !addrList.isEmpty()) {
            Addresses a = addrList.get(0);
            Map<String, Object> addrJson = new HashMap<>();
            addrJson.put("city", a.getCity());
            addrJson.put("district", a.getDistrict());
            addrJson.put("ward", a.getWard());
            addrJson.put("street", a.getStreet());
            json.put("address", addrJson);
        } else {
            json.put("address", null);
        }

        return json;
    }

    // -------------------------------------------------------------
    // 3. API LẤY ĐỊA CHỈ ĐỂ SỬA (MODAL SỬA)
    // -------------------------------------------------------------
    @GetMapping("/address/api/{id}")
    @ResponseBody
    public Map<String, Object> getAddressApi(@PathVariable Long id) {

        Customers customer = customersRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khách hàng"));

        Map<String, Object> json = new HashMap<>();
        json.put("customerId", customer.getId());
        json.put("customerName", customer.getName());

        List<Addresses> list = customer.getAddresses();

        if (list != null && !list.isEmpty()) {
            Addresses a = list.get(0);
            json.put("city", a.getCity());
            json.put("district", a.getDistrict());
            json.put("ward", a.getWard());
            json.put("street", a.getStreet());
        } else {
            json.put("city", "");
            json.put("district", "");
            json.put("ward", "");
            json.put("street", "");
        }

        return json;
    }

    // -------------------------------------------------------------
    // 4. LƯU ĐỊA CHỈ SAU KHI SỬA
    // -------------------------------------------------------------
    @PostMapping("/address/update")
    public String updateAddress(@RequestParam Long customerId,
                                @RequestParam String city,
                                @RequestParam String district,
                                @RequestParam String ward,
                                @RequestParam String street,
                                @RequestParam String phone) {

        Customers customer = customersRepository.findById(customerId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khách hàng"));

        // Cập nhật địa chỉ như cũ
        List<Addresses> list = customer.getAddresses();
        Addresses address;

        if (list != null && !list.isEmpty()) {
            address = list.get(0);
        } else {
            address = new Addresses();
            address.setCustomer(customer);
        }

        address.setCity(city);
        address.setDistrict(district);
        address.setWard(ward);
        address.setStreet(street);
        addressRepository.save(address);

        // 👉 CẬP NHẬT SỐ ĐIỆN THOẠI
        customer.setPhone(phone);
        customersRepository.save(customer);
        // Đồng bộ Users
        // --- UPDATE USERS (ĐỒNG BỘ 2 CHIỀU) ---
        Users user = customer.getUser();
        if (user != null) {
            user.setFullName(user.getFullName());
            user.setPhoneNumber(phone);
            userDao.save(user);
        }

        return "redirect:/employee/customers";
    }


    // -------------------------------------------------------------
    // 5. SỬA THÔNG TIN KHÁCH HÀNG (CHỈ TÊN / PHONE)
    // -------------------------------------------------------------

    @PostMapping("/customers/update")
    public ResponseEntity<?> updateCustomer(
            @RequestParam Long id,
            @RequestParam String name,
            @RequestParam String phone
    ) {

        Customers c = customersRepository.findById(id)
                .orElse(null);

        if (c == null) {
            return ResponseEntity.notFound().build();
        }

        c.setName(name);
        c.setPhone(phone);

        customersRepository.save(c);

        // Đồng bộ Users
        Users user = c.getUser();
        if (user != null) {
            user.setFullName(name);
            user.setPhoneNumber(phone);
            userDao.save(user);
        }


        return ResponseEntity.ok("OK");
    }
// =========================
// 🧩 CHĂM SÓC KHÁCH HÀNG (EMPLOYEE)
// =========================

    @GetMapping("/customer-care")
    public String listContacts(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Contact.ContactStatus status,
            @RequestParam(defaultValue = "0") int page,
            Model model,
            Principal principal
    ) {
        // fullName an toàn (tránh NPE)
        String fullName = "Nhân viên";
        if (principal != null) {
            Users u = userDao.findByEmailOrPhone(principal.getName()).orElse(null);
            if (u != null && u.getFullName() != null) fullName = u.getFullName();
        }
        model.addAttribute("fullName", fullName);

        Pageable pageable = PageRequest.of(page, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Contact> contacts = contactService.search(q, status, pageable);

        model.addAttribute("contacts", contacts);
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        model.addAttribute("allStatuses", Contact.ContactStatus.values());
        return "employee/customer-care";
    }

    @GetMapping("/customer-care/{id}")
    public String viewContact(@PathVariable Long id, Model model, Principal principal) {
        // fullName an toàn
        String fullName = "Nhân viên";
        if (principal != null) {
            Users u = userDao.findByEmailOrPhone(principal.getName()).orElse(null);
            if (u != null && u.getFullName() != null) fullName = u.getFullName();
        }
        model.addAttribute("fullName", fullName);

        // Lấy contact
        Contact contact;
        try {
            contact = contactService.get(id);
            if (contact == null) return "redirect:/employee/customer-care";
        } catch (Exception e) {
            return "redirect:/employee/customer-care";
        }

        // ✅ CHỐNG TRẮNG TRANG: đảm bảo customer không null để HTML gọi contact.customer.xxx không nổ
        if (contact.getCustomer() == null) {
            Customers dummy = new Customers();
            dummy.setName("");
            dummy.setPhone("");
            dummy.setEmail("");
            contact.setCustomer(dummy);
        } else {
            // ép load các field hay dùng (tránh LazyInitialization nếu có)
            try { contact.getCustomer().getName(); } catch (Exception ignore) {}
            try { contact.getCustomer().getPhone(); } catch (Exception ignore) {}
            try { contact.getCustomer().getEmail(); } catch (Exception ignore) {}
        }

        model.addAttribute("contact", contact);

        // messages (nếu bạn chưa dùng trong HTML thì vẫn để không sao)
        try {
            List<ContactMessage> messages = contactMessageService.getMessagesByContactId(id);
            model.addAttribute("messages", messages);
        } catch (Exception e) {
            model.addAttribute("messages", new ArrayList<>());
        }

        return "employee/customer-care-detail";
    }

    /**
     * ✅ KHỚP ĐÚNG VỚI HTML BẠN ĐANG DÙNG:
     * <form th:action="@{'/employee/customer-care/reply/' + ${contact.id}}" method="post">
     */
    @PostMapping("/customer-care/reply/{id}")
    public String replyContactHtmlRoute(
            @PathVariable Long id,
            @RequestParam("reply") String reply,
            RedirectAttributes redirect
    ) {
        return doReply(id, reply, redirect);
    }

    /**
     * ✅ GIỮ THÊM ROUTE KIỂU ADMIN (phòng khi chỗ khác đang gọi):
     * /employee/customer-care/{id}/reply
     */
    @PostMapping("/customer-care/{id}/reply")
    public String replyContactAdminStyle(
            @PathVariable Long id,
            @RequestParam("replyContent") String replyContent,
            RedirectAttributes redirect
    ) {
        return doReply(id, replyContent, redirect);
    }

    private String doReply(Long id, String content, RedirectAttributes redirect) {
        try {
            if (content == null || content.trim().isEmpty()) {
                redirect.addFlashAttribute("error", "Nội dung phản hồi không được để trống!");
                return "redirect:/employee/customer-care/" + id;
            }

            // ✅ CHỈ DÙNG ContactMessage
            contactMessageService.sendAdminMessage(id, content.trim());

            // ✅ CHỈ CẬP NHẬT STATUS (KHÔNG ĐỤNG RESPONSE)
            Contact contact = contactService.get(id);
            contact.setStatus(Contact.ContactStatus.replied);
            contact.setUpdatedAt(java.time.LocalDateTime.now());
            contactService.save(contact);

            redirect.addFlashAttribute("success", "Đã gửi phản hồi thành công!");
            return "redirect:/employee/customer-care/" + id;

        } catch (Exception e) {
            redirect.addFlashAttribute("error", "Lỗi: " + e.getMessage());
            return "redirect:/employee/customer-care/" + id;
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
        return "redirect:/employee/customer-care";
    }

    @PostMapping("/customer-care/{id}/delete")
    public String deleteContact(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            contactService.delete(id);
            redirect.addFlashAttribute("success", "Xóa liên hệ thành công!");
        } catch (Exception e) {
            redirect.addFlashAttribute("error", "Lỗi: " + e.getMessage());
        }
        return "redirect:/employee/customer-care";
    }



}






