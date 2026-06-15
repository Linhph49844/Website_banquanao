package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Addresses;
import com.example.datn_meta.Entity.Contact;
import com.example.datn_meta.Entity.ContactMessage;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.AddressRepository;
import com.example.datn_meta.Repository.ContactRepository;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.AddressService;
import com.example.datn_meta.Service.ContactMessageService;
import com.example.datn_meta.Service.CustomerService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class AccountController {
    @Autowired
    UserDao userDao;
    
    @Autowired
    AddressRepository addressRepository;
    
    @Autowired
    AddressService addressService;
    
    @Autowired
    CustomerService customerService;
    
    @Autowired
    ContactRepository contactRepository;
    
    @Autowired
    ContactMessageService contactMessageService;

    @GetMapping("/account")
    public String account(Model model, Authentication authentication) {
        // LẤY username từ principal (có thể là email HOẶC phone)
        String loginId = null;
        if (authentication.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            loginId = ud.getUsername();
        } else if (authentication.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User oau) {
            loginId = (String) oau.getAttribute("email"); // OAuth2 thì là email
        }
        // ⚠️ ĐỔI Ở ĐÂY: tìm theo email **hoặc** phone (trước đây bạn chỉ findByEmail)
        Users user = (loginId == null) ? null
                : userDao.findByEmailOrPhone(loginId).orElse(null);

        if (user != null) {
            model.addAttribute("user", user);                // object đầy đủ
            model.addAttribute("fullName", user.getFullName()); // tên để header dùng
        } else {
            model.addAttribute("fullName", null); // tránh SpEL lỗi
        }
        return "App/account"; // templates/App/account.html
    }
    // Submit sửa thông tin (POST với _method=PUT)
    @PostMapping("/account")
    public String updateAccount(
            @RequestParam("fullName") String fullName,
            @RequestParam(value = "phoneNumber", required = false) String phoneNumber,
            @RequestParam(value = "gender", required = false) String gender,
            @RequestParam(value = "dateOfBirth", required = false) String dateOfBirthStr,
            Authentication authentication) {
        // LẤY username từ principal (có thể là email HOẶC phone)
        String loginId = null;
        if (authentication.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            loginId = ud.getUsername();
        } else if (authentication.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User oau) {
            loginId = (String) oau.getAttribute("email"); // OAuth2 thì là email
        }
        
        Users db = userDao.findByEmailOrPhone(loginId).orElse(null);
        if (db == null) {
            // Nếu không tìm thấy user, redirect về trang login hoặc account với lỗi
            return "redirect:/account?error=user_not_found";
        }

        // Cập nhật fullName
        if (fullName != null && !fullName.trim().isEmpty()) {
            db.setFullName(fullName.trim());
        }

        // Cập nhật phoneNumber - validate phải bắt đầu bằng 0 và đúng 10 số
        if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
            String cleanPhone = phoneNumber.trim().replaceAll("[^0-9]", "");
            if (cleanPhone.length() != 10 || !cleanPhone.startsWith("0")) {
                return "redirect:/account?error=invalid_phone";
            }
            db.setPhoneNumber(cleanPhone);
        } else {
            // Cho phép xóa số điện thoại (set null)
            db.setPhoneNumber(null);
        }

        // Cập nhật gender
        if (gender != null && !gender.trim().isEmpty()) {
            db.setGender(gender.trim());
        }

        // Cập nhật dateOfBirth - chỉ khi có giá trị hợp lệ
        if (dateOfBirthStr != null && !dateOfBirthStr.trim().isEmpty()) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
                Date dateOfBirth = sdf.parse(dateOfBirthStr.trim());
                db.setDateOfBirth(dateOfBirth);
            } catch (Exception e) {
                // Nếu parse lỗi, giữ nguyên giá trị cũ
                System.err.println("Error parsing dateOfBirth: " + e.getMessage());
            }
        } else {
            // Nếu không có giá trị hoặc rỗng, có thể set null (tùy yêu cầu)
            // db.setDateOfBirth(null); // Uncomment nếu muốn cho phép xóa ngày sinh
        }

        userDao.save(db);
        return "redirect:/account?updated=true";
    }

    // Helper method để resolve user từ principal
    private Users resolveUser(Object principal) {
        if (principal == null) return null;
        
        String loginId = null;
        if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            loginId = ud.getUsername();
        } else if (principal instanceof org.springframework.security.oauth2.core.user.OAuth2User oau) {
            loginId = (String) oau.getAttribute("email");
        }
        
        if (loginId == null) return null;
        return userDao.findByEmailOrPhone(loginId).orElse(null);
    }

    @GetMapping("/account/shipping")
    public String shipping(@AuthenticationPrincipal Object principal,
                          Model model,
                          HttpServletRequest request) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        List<Addresses> addresses = addressRepository.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());

        CsrfToken token = (CsrfToken) request.getAttribute("_csrf");
        if (token != null) {
            model.addAttribute("_csrf", token);
        }

        model.addAttribute("user", user);
        model.addAttribute("addresses", addresses);
        model.addAttribute("fullName", user.getFullName());
        model.addAttribute("phoneNumber", user.getPhoneNumber()); // Thêm số điện thoại từ Users
        return "App/account_shipping";
    }

    @PostMapping("/account/shipping/add")
    public String addAddress(@AuthenticationPrincipal Object principal,
                            @RequestParam("street") String street,
                            @RequestParam("ward") String ward,
                            @RequestParam("district") String district,
                            @RequestParam("city") String city,
                            @RequestParam(value = "note", required = false) String note,
                            @RequestParam(value = "isDefault", defaultValue = "false") Boolean isDefault,
                            RedirectAttributes ra) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        addressService.createForCustomer(customer, city, ward, district, street, note, isDefault);

        ra.addFlashAttribute("info", "Đã thêm địa chỉ mới thành công!");
        return "redirect:/account/shipping";
    }

    @PostMapping("/account/shipping/update")
    public String updateAddress(@AuthenticationPrincipal Object principal,
                               @RequestParam("addressId") Long addressId,
                               @RequestParam("street") String street,
                               @RequestParam("ward") String ward,
                               @RequestParam("district") String district,
                               @RequestParam("city") String city,
                               @RequestParam(value = "note", required = false) String note,
                               @RequestParam(value = "isDefault", defaultValue = "false") Boolean isDefault,
                               RedirectAttributes ra) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        Addresses addr = addressRepository.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElse(null);

        if (addr == null) {
            ra.addFlashAttribute("message", "Địa chỉ không tồn tại hoặc không thuộc về bạn.");
            return "redirect:/account/shipping";
        }

        addr.setStreet(street);
        addr.setWard(ward);
        addr.setDistrict(district);
        addr.setCity(city);
        addr.setNote(note);
        addr.setIsDefault(isDefault);

        if (isDefault) {
            addressRepository.unsetDefaultForOthers(customer.getId(), addr.getId());
        }

        addressRepository.save(addr);

        ra.addFlashAttribute("info", "Đã cập nhật địa chỉ thành công!");
        return "redirect:/account/shipping";
    }

    @PostMapping("/account/shipping/delete")
    public String deleteAddress(@AuthenticationPrincipal Object principal,
                                @RequestParam("addressId") Long addressId,
                                RedirectAttributes ra) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        Addresses addr = addressRepository.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElse(null);

        if (addr == null) {
            ra.addFlashAttribute("message", "Địa chỉ không tồn tại hoặc không thuộc về bạn.");
            return "redirect:/account/shipping";
        }

        addressRepository.delete(addr);

        ra.addFlashAttribute("info", "Đã xóa địa chỉ thành công!");
        return "redirect:/account/shipping";
    }

    @PostMapping("/account/shipping/set-default")
    public String setDefaultAddress(@AuthenticationPrincipal Object principal,
                                   @RequestParam("addressId") Long addressId,
                                   RedirectAttributes ra) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        Addresses addr = addressRepository.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElse(null);

        if (addr == null) {
            ra.addFlashAttribute("message", "Địa chỉ không tồn tại hoặc không thuộc về bạn.");
            return "redirect:/account/shipping";
        }

        addressRepository.unsetDefaultForOthers(customer.getId(), addr.getId());
        addr.setIsDefault(true);
        addressRepository.save(addr);

        ra.addFlashAttribute("info", "Đã đặt địa chỉ mặc định thành công!");
        return "redirect:/account/shipping";
    }

    @GetMapping("/account/shipping/api/{id}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getAddress(@AuthenticationPrincipal Object principal,
                                         @PathVariable("id") Long addressId) {
        Users user = resolveUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Customers customer = customerService.getOrCreateFor(user);
        Addresses addr = addressRepository.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElse(null);
        
        if (addr == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        
        // Trả về Map để tránh vấn đề với Jackson serialization
        Map<String, Object> result = new HashMap<>();
        result.put("id", addr.getId());
        result.put("city", addr.getCity());
        result.put("district", addr.getDistrict());
        result.put("ward", addr.getWard());
        result.put("street", addr.getStreet());
        result.put("note", addr.getNote());
        result.put("isDefault", addr.getIsDefault());
        
        return ResponseEntity.ok(result);
    }

    @GetMapping("/account/contacts")
    public String contacts(@AuthenticationPrincipal Object principal, 
                          @RequestParam(value = "contact", required = false) Long selectedContactId,
                          Model model) {
        Users user = resolveUser(principal);
        if (user == null) {
            return "redirect:/auth/login";
        }

        Customers customer = customerService.getOrCreateFor(user);
        List<Contact> contacts = contactRepository.findByCustomer_IdOrderByStatusAndUpdatedAt(customer.getId());
        
        // Lấy tin nhắn cho mỗi contact
        java.util.Map<Long, List<ContactMessage>> messagesMap = new java.util.HashMap<>();
        for (Contact contact : contacts) {
            try {
                List<ContactMessage> messages = contactMessageService.getMessagesByContactId(contact.getId());
                messagesMap.put(contact.getId(), messages);
            } catch (Exception e) {
                // Nếu bảng ContactMessage chưa tồn tại, dùng dữ liệu cũ từ Contact
                messagesMap.put(contact.getId(), new java.util.ArrayList<>());
            }
        }
        
        // Nếu không có selectedContactId, chọn contact đầu tiên
        if (selectedContactId == null && !contacts.isEmpty()) {
            selectedContactId = contacts.get(0).getId();
        }

        model.addAttribute("user", user);
        model.addAttribute("contacts", contacts);
        model.addAttribute("messagesMap", messagesMap);
        model.addAttribute("selectedContactId", selectedContactId);
        model.addAttribute("fullName", user.getFullName());
        return "App/account_contacts";
    }
    
    // Gửi tin nhắn mới trong cuộc trò chuyện
    @PostMapping("/account/contacts/{contactId}/message")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendMessage(
            @PathVariable Long contactId,
            @RequestParam("content") String content,
            @AuthenticationPrincipal Object principal
    ) {
        Map<String, Object> response = new HashMap<>();
        
        Users user = resolveUser(principal);
        if (user == null) {
            response.put("success", false);
            response.put("message", "Vui lòng đăng nhập!");
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).body(response);
        }
        
        Customers customer = customerService.getOrCreateFor(user);
        Contact contact = contactRepository.findById(contactId).orElse(null);
        
        if (contact == null) {
            response.put("success", false);
            response.put("message", "Không tìm thấy liên hệ!");
            return ResponseEntity.ok(response);
        }
        
        // Kiểm tra contact có thuộc về customer này không
        if (contact.getCustomer() == null || !contact.getCustomer().getId().equals(customer.getId())) {
            response.put("success", false);
            response.put("message", "Bạn không có quyền gửi tin nhắn vào liên hệ này!");
            return ResponseEntity.ok(response);
        }
        
        try {
            ContactMessage message = contactMessageService.sendCustomerMessage(contactId, content);
            response.put("success", true);
            response.put("message", "Gửi tin nhắn thành công!");
            response.put("messageId", message.getId());
            response.put("createdAt", message.getCreatedAt().toString());
        } catch (Exception e) {
            System.err.println("Error sending message: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Lỗi khi gửi tin nhắn: " + e.getMessage());
        }
        
        return ResponseEntity.ok(response);
    }
    
    // API để load contacts và messages cho chat widget
    @GetMapping("/api/contacts")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getContactsApi(@AuthenticationPrincipal Object principal) {
        Map<String, Object> response = new HashMap<>();
        
        Users user = resolveUser(principal);
        if (user == null) {
            response.put("success", false);
            response.put("message", "Vui lòng đăng nhập!");
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).body(response);
        }
        
        try {
            Customers customer = customerService.getOrCreateFor(user);
            List<Contact> contacts = contactRepository.findByCustomer_IdOrderByStatusAndUpdatedAt(customer.getId());
            
            List<Map<String, Object>> contactsData = new ArrayList<>();
            for (Contact contact : contacts) {
                Map<String, Object> contactData = new HashMap<>();
                contactData.put("id", contact.getId());
                contactData.put("subject", contact.getSubject());
                contactData.put("message", contact.getMessage());
                contactData.put("status", contact.getStatus().name());
                contactData.put("createdAt", contact.getCreatedAt().toString());
                contactData.put("updatedAt", contact.getUpdatedAt() != null ? contact.getUpdatedAt().toString() : null);
                
                // Lấy tin nhắn
                try {
                    List<ContactMessage> messages = contactMessageService.getMessagesByContactId(contact.getId());
                    List<Map<String, Object>> messagesData = new ArrayList<>();
                    for (ContactMessage msg : messages) {
                        Map<String, Object> msgData = new HashMap<>();
                        msgData.put("id", msg.getId());
                        msgData.put("content", msg.getContent());
                        msgData.put("type", msg.getType().name());
                        msgData.put("createdAt", msg.getCreatedAt().toString());
                        messagesData.add(msgData);
                    }
                    contactData.put("messages", messagesData);
                } catch (Exception e) {
                    contactData.put("messages", new ArrayList<>());
                }
                
                contactsData.add(contactData);
            }
            
            response.put("success", true);
            response.put("contacts", contactsData);
            response.put("fullName", user.getFullName());
        } catch (Exception e) {
            System.err.println("Error loading contacts: " + e.getMessage());
            e.printStackTrace();
            response.put("success", false);
            response.put("message", "Lỗi khi tải danh sách liên hệ");
        }
        
        return ResponseEntity.ok(response);
    }

}
