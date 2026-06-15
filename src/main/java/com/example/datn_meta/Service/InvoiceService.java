package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InvoiceService {

    private final CartRepository cartRepo;
    private final CartDetailsRepository cartDetailsRepo;
    private final ProductDetailRepository productDetailRepo;
    private final InvoiceRepository invoiceRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final CustomerService customerService;
    private final VoucherRepository voucherRepo;
    private final VoucherService voucherService;
    private final PaymentRepository paymentRepo;


    public Invoice getOrThrow(Long id) {
        return invoiceRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public List<InvoiceDetail> getLines(Long invoiceId) {
        return invoiceDetailRepo.findByInvoice_Id(invoiceId);
    }

    public Optional<Payments> getPayment(Long invoiceId) {
        return paymentRepo.findByInvoice_Id(invoiceId);
    }

    @Transactional
    public Invoice checkout(Users user,
                            Long voucherId,
                            String addressText,
                            String phone,
                            String recipientName,
                            String email,
                            BigDecimal grandTotalFromUI) {

        if (user == null) throw new IllegalArgumentException("User is null");

        // 1) Customer + cart active
        Customers customer = customerService.getOrCreateFor(user);
        Cart cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                .orElseThrow(() -> new IllegalStateException("Không có giỏ hàng active"));

        // 2) Items
        List<CartDetail> lines = cartDetailsRepo.findAllByCartFetch(cart);
        if (lines.isEmpty()) throw new IllegalStateException("Giỏ hàng trống");

        // 3) Check tồn kho
        for (CartDetail line : lines) {
            Long pdId = line.getProductDetail().getId();
            ProductDetail pd = productDetailRepo.fetchById(pdId)
                    .orElseThrow(() -> new IllegalStateException("Không thấy sản phẩm: " + pdId));
            int inCart = line.getQuantity();
            int stock = pd.getQuantity() == null ? 0 : pd.getQuantity();
            if (inCart <= 0) throw new IllegalStateException("Số lượng không hợp lệ");
            if (stock < inCart) {
                throw new IllegalStateException("Tồn kho không đủ: " + pd.getProduct().getName());
            }
        }

        // 4) subtotal
        BigDecimal subtotal = lines.stream()
                .map(cd -> cd.getPrice().multiply(BigDecimal.valueOf(cd.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 5) voucher (nếu có)
        Vouchers voucher = null;
        BigDecimal discount = BigDecimal.ZERO;
        if (voucherId != null) {
            voucher = voucherRepo.findById(voucherId).orElse(null);
            if (voucher != null && voucherService.isUsable(voucher, subtotal)) {
                discount = voucherService.calcDiscount(voucher, subtotal);
            } else {
                voucher = null;
            }
        }

        // 6) shipping
        BigDecimal shipping = BigDecimal.ZERO;

        // 7) grandTotal
        BigDecimal grand = (grandTotalFromUI != null && grandTotalFromUI.signum() >= 0)
                ? grandTotalFromUI
                : subtotal.subtract(discount).add(shipping);

        // 8) Lưu Invoice
        Invoice invoice = new Invoice();
        invoice.setUser(user);
        invoice.setCustomer(customer);
        invoice.setVoucher(voucher);
        invoice.setOrderType(Invoice.OrderType.online);
        invoice.setCode(generateCode());
        invoice.setLineTotal(subtotal);
        invoice.setTotalAmount(grand);
        invoice.setShippingFee(shipping);
        invoice.setRecipientName(recipientName != null ? recipientName : customer.getName());
        invoice.setPhone(phone != null ? phone : customer.getPhone());
        invoice.setEmail(email != null ? email : customer.getEmail());
        invoice.setAddress(addressText);
        invoice.setDeliveryDate(LocalDate.now().plusDays(3));
        invoice.setStatus(Invoice.InvoiceStatus.pending);
        invoiceRepo.save(invoice);

        // 9) Lưu chi tiết (KHÔNG trừ kho - chỉ trừ khi thanh toán thành công)
        for (CartDetail line : lines) {
            ProductDetail pd = productDetailRepo.fetchById(line.getProductDetail().getId())
                    .orElseThrow(() -> new IllegalStateException("Không thấy sản phẩm khi ghi hóa đơn"));

            // Chỉ kiểm tra tồn kho, không trừ kho
            int currentQty = pd.getQuantity() == null ? 0 : pd.getQuantity();
            if (currentQty < line.getQuantity()) {
                throw new IllegalStateException("Tồn kho không đủ: " + pd.getProduct().getName());
            }

            InvoiceDetail d = new InvoiceDetail();
            d.setInvoice(invoice);
            d.setProductDetail(pd);
            d.setUnitPrice(line.getPrice());
            d.setQuantity(line.getQuantity());
            d.setLineTotal(line.getPrice().multiply(BigDecimal.valueOf(line.getQuantity())));
            d.setStatus(InvoiceDetail.Status.pending);
            d.setCreateDate(LocalDateTime.now());
            invoiceDetailRepo.save(d);
        }

        // 10) Đóng giỏ
        cart.setStatus(Cart.Status.completed);
        cartRepo.save(cart);

        return invoice;
    }

    private String generateCode() {
        long count = invoiceRepo.count() + 1;
        return "INV-" + LocalDate.now().toString().replace("-", "") + String.format("-%04d", count);
    }

    @Transactional
    public Invoice createQuickInvoice(ProductDetail pd, int qty, long amountVnd){
        Invoice inv = new Invoice();
        inv.setStatus(Invoice.InvoiceStatus.pending);
        inv.setOrderType(Invoice.OrderType.online);
        inv.setLineTotal(pd.getPrice().multiply(BigDecimal.valueOf(qty)));
        inv.setShippingFee(BigDecimal.ZERO);
        inv.setTotalAmount(BigDecimal.valueOf(amountVnd));
        inv.setCode("INV" + System.currentTimeMillis());
        invoiceRepo.save(inv);

        InvoiceDetail line = new InvoiceDetail();
        line.setInvoice(inv);
        line.setProductDetail(pd);
        line.setQuantity(qty);
        line.setUnitPrice(pd.getPrice());
        line.setLineTotal(pd.getPrice().multiply(BigDecimal.valueOf(qty)));
        line.setStatus(InvoiceDetail.Status.pending);
        line.setCreateDate(LocalDateTime.now());
        invoiceDetailRepo.save(line);
        return inv;
    }
    
    // ✅ Tính doanh thu theo ngày (dùng logic giống dashboard - dựa trên createDate của InvoiceDetail)
    public BigDecimal getRevenueByDate(LocalDate date) {
        java.time.LocalDateTime startOfDay = date.atStartOfDay();
        java.time.LocalDateTime endOfDay = date.atTime(23, 59, 59);
        
        List<InvoiceDetail> details = invoiceDetailRepo.findAllDeliveredWithInvoiceAndProduct();
        
        // Group theo invoice để lấy totalAmount (tránh đếm trùng)
        Map<Long, BigDecimal> invoiceTotals = new java.util.HashMap<>();
        Map<Long, java.time.LocalDateTime> invoiceDates = new java.util.HashMap<>();
        
        for (InvoiceDetail detail : details) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();
            Invoice.InvoiceStatus status = invoice.getStatus();
            
            // Chỉ tính các đơn hàng đã xác nhận trở lên (giống dashboard)
            if (status == Invoice.InvoiceStatus.confirmed ||
                status == Invoice.InvoiceStatus.shipping ||
                status == Invoice.InvoiceStatus.delivered) {
                
                // Lưu totalAmount của invoice (chỉ lấy 1 lần)
                if (!invoiceTotals.containsKey(invoiceId)) {
                    invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
                }
                
                // Lưu createDate đầu tiên
                if (!invoiceDates.containsKey(invoiceId)) {
                    invoiceDates.put(invoiceId, detail.getCreateDate());
                }
            }
        }
        
        // Tính doanh thu trong ngày
        return invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && 
                           invoiceDate.isAfter(startOfDay.minusSeconds(1)) && 
                           invoiceDate.isBefore(endOfDay.plusSeconds(1));
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ✅ Tính doanh thu theo tháng (dùng logic giống dashboard)
    public BigDecimal getRevenueByMonth(int year, int month) {
        List<InvoiceDetail> details = invoiceDetailRepo.findAllDeliveredWithInvoiceAndProduct();
        
        // Group theo invoice để lấy totalAmount
        Map<Long, BigDecimal> invoiceTotals = new java.util.HashMap<>();
        Map<Long, java.time.LocalDateTime> invoiceDates = new java.util.HashMap<>();
        
        for (InvoiceDetail detail : details) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();
            Invoice.InvoiceStatus status = invoice.getStatus();
            
            if (status == Invoice.InvoiceStatus.confirmed ||
                status == Invoice.InvoiceStatus.shipping ||
                status == Invoice.InvoiceStatus.delivered) {
                
                if (!invoiceTotals.containsKey(invoiceId)) {
                    invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
                }
                
                if (!invoiceDates.containsKey(invoiceId)) {
                    invoiceDates.put(invoiceId, detail.getCreateDate());
                }
            }
        }
        
        // Tính doanh thu trong tháng
        return invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    if (invoiceDate == null) return false;
                    java.time.LocalDate invoiceLocalDate = invoiceDate.toLocalDate();
                    return invoiceLocalDate.getYear() == year && invoiceLocalDate.getMonthValue() == month;
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ✅ Tổng doanh thu toàn hệ thống (dùng logic giống dashboard)
    public BigDecimal getTotalRevenue() {
        List<InvoiceDetail> details = invoiceDetailRepo.findAllDeliveredWithInvoiceAndProduct();
        
        // Group theo invoice để lấy totalAmount
        Map<Long, BigDecimal> invoiceTotals = new java.util.HashMap<>();
        
        for (InvoiceDetail detail : details) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();
            Invoice.InvoiceStatus status = invoice.getStatus();
            
            if (status == Invoice.InvoiceStatus.confirmed ||
                status == Invoice.InvoiceStatus.shipping ||
                status == Invoice.InvoiceStatus.delivered) {
                
                if (!invoiceTotals.containsKey(invoiceId)) {
                    invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
                }
            }
        }
        
        return invoiceTotals.values().stream()
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ✅ Doanh thu 7 ngày gần nhất
    public Map<String, BigDecimal> getRevenueLast7Days() {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();

        for (int i = 6; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            BigDecimal revenue = getRevenueByDate(date);
            map.put(date.toString(), revenue != null ? revenue : BigDecimal.ZERO);
        }

        return map;
    }

    // ✅ Doanh thu 12 tháng gần nhất
    public Map<String, BigDecimal> getRevenueLast12Months() {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        
        // Lấy tất cả invoice details
        List<InvoiceDetail> details = invoiceDetailRepo.findAllDeliveredWithInvoiceAndProduct();
        
        // Group theo invoice để lấy totalAmount
        Map<Long, BigDecimal> invoiceTotals = new java.util.HashMap<>();
        Map<Long, java.time.LocalDateTime> invoiceDates = new java.util.HashMap<>();
        
        for (InvoiceDetail detail : details) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();
            Invoice.InvoiceStatus status = invoice.getStatus();
            
            if (status == Invoice.InvoiceStatus.confirmed ||
                status == Invoice.InvoiceStatus.shipping ||
                status == Invoice.InvoiceStatus.delivered) {
                
                if (!invoiceTotals.containsKey(invoiceId)) {
                    invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
                }
                
                if (!invoiceDates.containsKey(invoiceId)) {
                    invoiceDates.put(invoiceId, detail.getCreateDate());
                }
            }
        }
        
        // Tính doanh thu cho 12 tháng gần nhất
        for (int i = 11; i >= 0; i--) {
            LocalDate monthDate = today.minusMonths(i);
            int year = monthDate.getYear();
            int month = monthDate.getMonthValue();
            
            BigDecimal monthRevenue = invoiceTotals.entrySet().stream()
                    .filter(entry -> {
                        java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                        if (invoiceDate == null) return false;
                        java.time.LocalDate invoiceLocalDate = invoiceDate.toLocalDate();
                        return invoiceLocalDate.getYear() == year && invoiceLocalDate.getMonthValue() == month;
                    })
                    .map(Map.Entry::getValue)
                    .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            
            String monthKey = String.format("%d-%02d", year, month);
            map.put(monthKey, monthRevenue);
        }
        
        return map;
    }
    
    // ✅ Doanh thu theo khoảng thời gian
    public BigDecimal getRevenueByDateRange(LocalDate startDate, LocalDate endDate) {
        java.time.LocalDateTime startOfPeriod = startDate.atStartOfDay();
        java.time.LocalDateTime endOfPeriod = endDate.atTime(23, 59, 59);
        
        List<InvoiceDetail> details = invoiceDetailRepo.findAllDeliveredWithInvoiceAndProduct();
        
        // Group theo invoice để lấy totalAmount (tránh đếm trùng)
        Map<Long, BigDecimal> invoiceTotals = new java.util.HashMap<>();
        Map<Long, java.time.LocalDateTime> invoiceDates = new java.util.HashMap<>();
        
        for (InvoiceDetail detail : details) {
            Invoice invoice = detail.getInvoice();
            Long invoiceId = invoice.getId();
            Invoice.InvoiceStatus status = invoice.getStatus();
            
            // Chỉ tính các đơn hàng đã xác nhận trở lên
            if (status == Invoice.InvoiceStatus.confirmed ||
                status == Invoice.InvoiceStatus.shipping ||
                status == Invoice.InvoiceStatus.delivered) {
                
                // Lưu totalAmount của invoice (chỉ lấy 1 lần)
                if (!invoiceTotals.containsKey(invoiceId)) {
                    invoiceTotals.put(invoiceId, invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO);
                }
                
                // Lưu createDate đầu tiên
                if (!invoiceDates.containsKey(invoiceId)) {
                    invoiceDates.put(invoiceId, detail.getCreateDate());
                }
            }
        }
        
        // Tính doanh thu trong khoảng thời gian
        return invoiceTotals.entrySet().stream()
                .filter(entry -> {
                    java.time.LocalDateTime invoiceDate = invoiceDates.get(entry.getKey());
                    return invoiceDate != null && 
                           !invoiceDate.isBefore(startOfPeriod) && 
                           !invoiceDate.isAfter(endOfPeriod);
                })
                .map(Map.Entry::getValue)
                .filter(amount -> amount.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    
    // ✅ Doanh thu theo ngày trong khoảng thời gian (cho biểu đồ)
    public Map<String, BigDecimal> getRevenueByDateRangeDaily(LocalDate startDate, LocalDate endDate) {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        LocalDate currentDate = startDate;
        
        while (!currentDate.isAfter(endDate)) {
            BigDecimal revenue = getRevenueByDate(currentDate);
            map.put(currentDate.toString(), revenue != null ? revenue : BigDecimal.ZERO);
            currentDate = currentDate.plusDays(1);
        }
        
        return map;
    }
}

