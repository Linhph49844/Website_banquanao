package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Vouchers;
import com.example.datn_meta.Service.VoucherService;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.UserDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin")
public class VoucherController {

    @Autowired
    private VoucherService voucherService;
    
    @Autowired
    private UserDao userDao;

    // Trang quản lý voucher
    @GetMapping("/vouchers")
    public String vouchers(Model model, Principal principal) {
        if (principal != null) {
            String loginId = principal.getName();
            Users user = userDao.findByEmailOrPhone(loginId).orElse(null);
            if (user != null) {
                model.addAttribute("fullName", user.getFullName());
            }
        }
        return "admin/vouchers";
    }

    // API: Lấy tất cả voucher
    @GetMapping("/vouchers/api")
    @ResponseBody
    public List<Vouchers> getAllVouchers() {
        try {
            return voucherService.getAllVouchers();
        } catch (Exception e) {
            System.out.println("Error fetching vouchers: " + e.getMessage());
            e.printStackTrace();
            return List.of();
        }
    }

    // API: Tạo voucher mới
    @PostMapping("/vouchers/api")
    @ResponseBody
    public ResponseEntity<Vouchers> createVoucher(@RequestBody Vouchers voucher) {
        try {
            System.out.println("Creating voucher: " + voucher.getName());
            
            Vouchers savedVoucher = voucherService.createVoucher(voucher);
            System.out.println("Voucher created successfully: " + savedVoucher.getId());
            return ResponseEntity.ok(savedVoucher);
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error: " + e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            System.out.println("Error creating voucher: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API: Cập nhật voucher
    @PutMapping("/vouchers/api/{id}")
    @ResponseBody
    public ResponseEntity<Vouchers> updateVoucher(@PathVariable Long id, @RequestBody Vouchers voucher) {
        try {
            System.out.println("Updating voucher ID: " + id + " with name: " + voucher.getName());
            
            Vouchers updatedVoucher = voucherService.updateVoucher(id, voucher);
            System.out.println("Voucher updated successfully: " + updatedVoucher.getId());
            return ResponseEntity.ok(updatedVoucher);
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error: " + e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            System.out.println("Error updating voucher: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API: Cập nhật trạng thái voucher
    @PutMapping("/vouchers/api/{id}/status")
    @ResponseBody
    public ResponseEntity<Vouchers> updateVoucherStatus(@PathVariable Long id, @RequestParam String status) {
        try {
            Vouchers.Status st = Vouchers.Status.fromString(status);
            Vouchers updated = voucherService.updateStatus(id, st);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error: " + e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            System.out.println("Error updating voucher status: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API: Kết thúc sớm (set expired - không thể bật lại)
    @PutMapping("/vouchers/api/{id}/end-early")
    @ResponseBody
    public ResponseEntity<?> endVoucherEarly(@PathVariable Long id) {
        try {
            Vouchers updated = voucherService.endEarly(id);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error: " + e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            System.out.println("Error end voucher early: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body(Map.of("error", "Có lỗi xảy ra: " + e.getMessage()));
        }
    }

    // API: Xóa voucher
    @DeleteMapping("/vouchers/api/{id}")
    @ResponseBody
    public ResponseEntity<Void> deleteVoucher(@PathVariable Long id) {
        try {
            voucherService.deleteVoucher(id);
            System.out.println("Voucher deleted successfully: " + id);
            return ResponseEntity.ok().build();
        } catch (IllegalArgumentException e) {
            System.out.println("Voucher not found: " + e.getMessage());
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            System.out.println("Error deleting voucher: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API: Kiểm tra mã voucher có tồn tại không
    @GetMapping("/vouchers/api/check-code/{code}")
    @ResponseBody
    public ResponseEntity<Boolean> checkVoucherCode(@PathVariable String code) {
        try {
            boolean isAvailable = voucherService.isVoucherCodeAvailable(code);
            return ResponseEntity.ok(isAvailable);
        } catch (Exception e) {
            System.out.println("Error checking voucher code: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().build();
        }
    }

    // API: Lấy voucher theo trạng thái
    @GetMapping("/vouchers/api/status/{status}")
    @ResponseBody
    public List<Vouchers> getVouchersByStatus(@PathVariable String status) {
        try {
            Vouchers.Status voucherStatus = Vouchers.Status.valueOf(status);
            return voucherService.getVouchersByStatus(voucherStatus);
        } catch (Exception e) {
            System.out.println("Error fetching vouchers by status: " + e.getMessage());
            return List.of();
        }
    }

    // API: Lấy voucher theo loại
    @GetMapping("/vouchers/api/type/{type}")
    @ResponseBody
    public List<Vouchers> getVouchersByType(@PathVariable String type) {
        try {
            Vouchers.VoucherType voucherType = Vouchers.VoucherType.valueOf(type);
            return voucherService.getVouchersByType(voucherType);
        } catch (Exception e) {
            System.out.println("Error fetching vouchers by type: " + e.getMessage());
            return List.of();
        }
    }

    // API: Tìm kiếm voucher
    @GetMapping("/vouchers/api/search")
    @ResponseBody
    public List<Vouchers> searchVouchers(@RequestParam String keyword) {
        try {
            return voucherService.searchVouchers(keyword);
        } catch (Exception e) {
            System.out.println("Error searching vouchers: " + e.getMessage());
            return List.of();
        }
    }
}
