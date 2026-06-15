package com.example.datn_meta.Controller;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.UserDao;
import com.example.datn_meta.Service.PosService;
import com.example.datn_meta.Service.SepayService;
import com.example.datn_meta.Service.StaffStatisticsService;
import com.example.datn_meta.dto.PosCheckoutRequest;
import com.example.datn_meta.dto.PosCheckoutResponse;
import com.example.datn_meta.dto.PosCustomerDto;
import com.example.datn_meta.dto.PosProductDto;
import com.example.datn_meta.dto.PosVoucherDto;
import com.example.datn_meta.dto.StaffStatisticsDto;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
@RequestMapping("/pos")
public class PosController {

    private final PosService posService;
    private final SepayService sepayService;
    private final UserDao userDao;
    private final StaffStatisticsService staffStatisticsService;

    @GetMapping
    public String posPage(Model model, Principal principal) {
        model.addAttribute("shopName", PosService.SHOP_NAME);
        model.addAttribute("shopAddress", PosService.SHOP_ADDRESS);
        model.addAttribute("shopPhone", PosService.SHOP_PHONE);
        model.addAttribute("shipFee", PosService.DEFAULT_SHIP_FEE);

        // Add current user info
        if (principal != null) {
            Users user = userDao.findByEmailOrPhone(principal.getName()).orElse(null);
            if (user != null) {
                model.addAttribute("currentUser", user);
                model.addAttribute("fullName", user.getFullName());

                // Lấy thống kê thực từ database
                StaffStatisticsDto stats = staffStatisticsService.getStaffStatistics(user.getUserId());
                model.addAttribute("stats", stats);

                // Nếu user là ADMIN hoặc STAFF, hiển thị trong khung admin
                if (user.getRole() != null && (user.getRole().equals("ADMIN") || user.getRole().equals("STAFF"))) {
                    return "admin/pos";
                }
            }
        }

        // Nếu không phải admin/staff, hiển thị trang POS riêng
        return "pos/pos";
    }

    @GetMapping("/staff-profile")
    public String staffProfile(Model model, Principal principal) {
        model.addAttribute("shopName", PosService.SHOP_NAME);

        // Get current user from authentication
        if (principal != null) {
            Users user = userDao.findByEmailOrPhone(principal.getName()).orElse(null);
            if (user != null) {
                model.addAttribute("currentUser", user);

                // Lấy thống kê thực từ database
                StaffStatisticsDto stats = staffStatisticsService.getStaffStatistics(user.getUserId());
                model.addAttribute("stats", stats);
            }
        }

        return "pos/staff-profile-new";
    }

    @GetMapping("/api/staff-statistics")
    @ResponseBody
    public StaffStatisticsDto getStaffStatistics(Principal principal) {
        if (principal != null) {
            Users user = userDao.findByEmailOrPhone(principal.getName()).orElse(null);
            if (user != null) {
                return staffStatisticsService.getStaffStatistics(user.getUserId());
            }
        }
        // Return empty stats if not authenticated
        return new StaffStatisticsDto();
    }

    @GetMapping("/api/products")
    @ResponseBody
    public List<PosProductDto> searchProducts(@RequestParam(value = "q", required = false) String keyword) {
        return posService.searchProducts(keyword);
    }

    @GetMapping("/api/customers")
    @ResponseBody
    public List<PosCustomerDto> searchCustomers(@RequestParam("kw") String keyword) {
        return posService.searchCustomers(keyword);
    }

    @GetMapping("/api/vouchers")
    @ResponseBody
    public List<PosVoucherDto> listVouchers(@RequestParam(value = "totalAmount", required = false) BigDecimal totalAmount) {
        return posService.listActiveVouchers(totalAmount);
    }

    @GetMapping("/api/products/{productDetailId}/promotion")
    @ResponseBody
    public Map<String, Object> getProductPromotion(@PathVariable("productDetailId") Long productDetailId) {
        return posService.getPromotionInfo(productDetailId);
    }

    @PostMapping("/api/vouchers/validate")
    @ResponseBody
    public Map<String, Object> validateVoucher(@RequestParam("voucherId") Long voucherId,
                                               @RequestParam("totalAmount") BigDecimal totalAmount) {
        return posService.validateVoucher(voucherId, totalAmount);
    }

    @PostMapping("/api/checkout")
    @ResponseBody
    public ResponseEntity<?> checkout(@RequestBody PosCheckoutRequest request) {
        try {
            PosCheckoutResponse response = posService.checkout(request);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            // Validation errors - trả về 400 với message thân thiện
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "error", true,
                    "message", e.getMessage()
            ));
        } catch (Exception e) {
            // Lỗi khác - log và trả về 500 với message tổng quát
            System.err.println("Error in checkout: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(500).body(Map.of(
                    "success", false,
                    "error", true,
                    "message", "Có lỗi xảy ra khi xử lý thanh toán. Vui lòng thử lại hoặc liên hệ quản trị viên."
            ));
        }
    }

    @PostMapping("/api/payments/create")
    @ResponseBody
    public Map<String, Object> createPayment(@RequestParam("invoiceId") Long invoiceId,
                                             @RequestParam("paymentType") String paymentType,
                                             HttpServletRequest request) {
        return posService.createPaymentUrl(invoiceId, paymentType, request);
    }

    @GetMapping("/api/invoice/{id}/qr")
    @ResponseBody
    public String getBankQr(@PathVariable("id") Long invoiceId) {
        return posService.buildBankQrBase64(invoiceId);
    }

    @DeleteMapping("/api/invoices/{id}")
    @ResponseBody
    public Map<String, Object> deleteInvoice(@PathVariable("id") Long invoiceId) {
        try {
            posService.deleteInvoice(invoiceId);
            return Map.of(
                    "success", true,
                    "message", "Đã xóa hóa đơn thành công"
            );
        } catch (Exception e) {
            return Map.of(
                    "success", false,
                    "message", "Lỗi khi xóa hóa đơn: " + e.getMessage()
            );
        }
    }

    /**
     * API xóa hóa đơn qua POST (dùng cho sendBeacon khi rời trang)
     * sendBeacon chỉ hỗ trợ POST request
     */
    @PostMapping("/api/invoices/{id}/delete-on-leave")
    @ResponseBody
    public Map<String, Object> deleteInvoiceOnLeave(@PathVariable("id") Long invoiceId) {
        try {
            posService.deleteInvoice(invoiceId);
            return Map.of(
                    "success", true,
                    "message", "Đã xóa hóa đơn và hoàn trả sản phẩm"
            );
        } catch (Exception e) {
            return Map.of(
                    "success", false,
                    "message", "Lỗi khi xóa hóa đơn: " + e.getMessage()
            );
        }
    }

    @PostMapping("/api/invoices/{id}/confirm-payment")
    @ResponseBody
    public Map<String, Object> confirmPayment(@PathVariable("id") Long invoiceId) {
        try {
            posService.confirmPayment(invoiceId);
            return Map.of(
                    "success", true,
                    "message", "Đã xác nhận thanh toán thành công"
            );
        } catch (Exception e) {
            return Map.of(
                    "success", false,
                    "message", "Lỗi khi xác nhận thanh toán: " + e.getMessage()
            );
        }
    }

    /**
     * API hủy thanh toán cho hóa đơn đang chờ
     * Hoàn trả sản phẩm vào kho và đánh dấu hóa đơn là đã hủy
     */
    @PostMapping("/api/invoices/{id}/cancel-payment")
    @ResponseBody
    public Map<String, Object> cancelPayment(@PathVariable("id") Long invoiceId) {
        return posService.cancelPayment(invoiceId);
    }

    /**
     * API lấy thông tin hóa đơn để tiếp tục chỉnh sửa
     */
    @GetMapping("/api/invoices/{id}/edit")
    @ResponseBody
    public Map<String, Object> getInvoiceForEdit(@PathVariable("id") Long invoiceId) {
        return posService.getInvoiceForEdit(invoiceId);
    }

    /**
     * API cập nhật hóa đơn đang chờ thanh toán (thêm/xóa sản phẩm)
     */
    @PostMapping("/api/invoices/{id}/update")
    @ResponseBody
    public Map<String, Object> updatePendingInvoice(@PathVariable("id") Long invoiceId,
                                                    @RequestBody PosCheckoutRequest request) {
        return posService.updatePendingInvoice(invoiceId, request);
    }

    @GetMapping("/api/payments/{invoiceId}/combination-details")
    @ResponseBody
    public Map<String, Object> getCombinationPaymentDetails(@PathVariable("invoiceId") Long invoiceId) {
        return posService.parseCombinationPayment(invoiceId);
    }

    @GetMapping("/api/payments/combination-report")
    @ResponseBody
    public Map<String, Object> getCombinationPaymentReport(
            @RequestParam(value = "startDate", required = false) String startDate,
            @RequestParam(value = "endDate", required = false) String endDate) {
        // Default to current month if not provided
        if (startDate == null || startDate.isEmpty()) {
            startDate = java.time.LocalDate.now().withDayOfMonth(1).toString();
        }
        if (endDate == null || endDate.isEmpty()) {
            endDate = java.time.LocalDate.now().toString();
        }
        return posService.getCombinationPaymentReport(startDate, endDate);
    }

    /**
     * API endpoint để kiểm tra trạng thái thanh toán của invoice
     * Được gọi bởi SepayPaymentChecker để tự động cập nhật trạng thái thanh toán
     * Endpoint này sẽ chủ động gọi Sepay API để kiểm tra giao dịch
     */
    @GetMapping("/api/payments/{invoiceId}/status")
    @ResponseBody
    public Map<String, Object> getPaymentStatus(@PathVariable("invoiceId") Long invoiceId) {
        // Gọi SepayService để kiểm tra thanh toán từ API Sepay
        // Nếu tìm thấy giao dịch match, sẽ tự động cập nhật payment status
        return sepayService.checkPaymentFromSepay(invoiceId);
    }

    /**
     * API endpoint để test gửi email thông báo đơn hàng
     * Dùng để kiểm tra xem email có hoạt động không
     * Cách dùng: POST /pos/api/test-email/{invoiceId}
     * Hoặc: GET /pos/api/test-email/{invoiceId} (để test nhanh từ browser)
     */
    @GetMapping("/api/test-email/{invoiceId}")
    @ResponseBody
    public Map<String, Object> testEmailGet(@PathVariable("invoiceId") Long invoiceId) {
        return testEmail(invoiceId);
    }

    @PostMapping("/api/test-email/{invoiceId}")
    @ResponseBody
    public Map<String, Object> testEmail(@PathVariable("invoiceId") Long invoiceId) {
        try {
            System.out.println("========================================");
            System.out.println("🧪 BẮT ĐẦU TEST GỬI EMAIL");
            System.out.println("🧪 InvoiceId: " + invoiceId);
            System.out.println("========================================");

            // Lấy payment method từ database
            Map<String, Object> paymentInfo = posService.getPaymentInfo(invoiceId);
            String paymentMethod = paymentInfo.getOrDefault("paymentMethod", "cash").toString();

            System.out.println("🧪 Payment Method: " + paymentMethod);
            System.out.println("🧪 Shop Email: " + PosService.SHOP_EMAIL);

            // Gọi method gửi email
            posService.sendOrderSuccessEmail(invoiceId, paymentMethod);

            System.out.println("✅ TEST EMAIL THÀNH CÔNG!");
            System.out.println("========================================");

            return Map.of(
                    "success", true,
                    "message", "Đã gửi email test thành công. Vui lòng kiểm tra hộp thư: " + PosService.SHOP_EMAIL,
                    "invoiceId", invoiceId,
                    "paymentMethod", paymentMethod,
                    "shopEmail", PosService.SHOP_EMAIL
            );
        } catch (Exception e) {
            System.err.println("❌ TEST EMAIL THẤT BẠI!");
            System.err.println("❌ Error: " + e.getMessage());
            e.printStackTrace();

            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.contains("Authentication failed")) {
                errorMsg = "Lỗi xác thực Gmail. Vui lòng kiểm tra App Password trong application.properties và RESTART ứng dụng.";
            }

            return Map.of(
                    "success", false,
                    "message", "Lỗi khi gửi email test: " + errorMsg,
                    "error", e.getClass().getName(),
                    "invoiceId", invoiceId,
                    "shopEmail", PosService.SHOP_EMAIL,
                    "hint", "Kiểm tra App Password và restart ứng dụng nếu cần"
            );
        }
    }

    /**
     * API endpoint để lấy thông tin invoice và payment
     * Được gọi sau khi thanh toán để lấy thông tin chi tiết
     */
    @GetMapping("/api/payments/{invoiceId}")
    @ResponseBody
    public Map<String, Object> getPaymentInfo(@PathVariable("invoiceId") Long invoiceId) {
        return posService.getPaymentInfo(invoiceId);
    }
}