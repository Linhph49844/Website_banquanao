package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CheckoutService {

    private final CartRepository cartRepo;
    private final CartDetailsRepository cartDetailsRepo;
    private final InvoiceRepository invoiceRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final VoucherService voucherService;
    private final VoucherRepository voucherRepo;
    private final ProductDetailRepository productDetailRepo;
    private final CustomerRepository customerRepo;

    /**
     * Tạo hóa đơn từ giỏ hàng (khi nhấn "Thanh toán")
     */
    @Transactional
    public Invoice checkout(Users user, Long voucherId, String address, String phone, String name, String email) {
        Customers customer = customerRepo.findByUser(user)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy khách hàng cho tài khoản này"));

        Cart cart = cartRepo
                .findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                .orElseThrow(() -> new IllegalStateException("Không có giỏ hàng đang hoạt động"));

        List<CartDetail> cartDetails = cartDetailsRepo.findAllByCartFetch(cart);
        if (cartDetails.isEmpty()) throw new IllegalStateException("Giỏ hàng trống");

        // Tính tổng phụ
        BigDecimal subtotal = cartDetails.stream()
                .map(cd -> cd.getPrice().multiply(BigDecimal.valueOf(cd.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Áp dụng voucher (nếu có)
        BigDecimal discount = BigDecimal.ZERO;
        Vouchers voucher = null;
        if (voucherId != null) {
            voucher = voucherRepo.findById(voucherId).orElse(null);
            if (voucher != null && voucherService.isUsable(voucher, subtotal)) {
                discount = voucherService.calcDiscount(voucher, subtotal);
            } else {
                voucher = null;
            }
        }

        BigDecimal total = subtotal.subtract(discount);

        // Tạo hóa đơn
        Invoice invoice = new Invoice();
        invoice.setUser(user);
        invoice.setVoucher(voucher);
        invoice.setCode(generateCode());
        invoice.setCustomer(customer);
        invoice.setOrderType(Invoice.OrderType.online);
        invoice.setLineTotal(subtotal);
        invoice.setTotalAmount(total);
        invoice.setShippingFee(BigDecimal.ZERO);
        invoice.setRecipientName(name);
        invoice.setPhone(phone);
        invoice.setEmail(email);
        invoice.setAddress(address);
        invoice.setStatus(Invoice.InvoiceStatus.pending);
        invoice.setDeliveryDate(LocalDate.now().plusDays(3));

        invoiceRepo.save(invoice);

        // Tạo chi tiết hóa đơn (KHÔNG trừ kho - chỉ trừ khi thanh toán thành công)
        for (CartDetail cd : cartDetails) {
            InvoiceDetail detail = new InvoiceDetail();
            detail.setInvoice(invoice);
            detail.setProductDetail(cd.getProductDetail());
            detail.setQuantity(cd.getQuantity());
            detail.setUnitPrice(cd.getPrice());
            detail.setLineTotal(cd.getPrice().multiply(BigDecimal.valueOf(cd.getQuantity())));
            detail.setStatus(InvoiceDetail.Status.pending);
            detail.setCreateDate(LocalDateTime.now());
            invoiceDetailRepo.save(detail);

            // Chỉ kiểm tra tồn kho, không trừ kho
            var pd = cd.getProductDetail();
            int currentStock = pd.getQuantity();
            if (currentStock < cd.getQuantity()) {
                throw new IllegalStateException("Không đủ hàng cho sản phẩm: " + pd.getProduct().getName());
            }
        }

        // Đóng giỏ hàng
        cart.setStatus(Cart.Status.completed);
        cartRepo.save(cart);

        return invoice;
    }

    private String generateCode() {
        long count = invoiceRepo.count() + 1;
        return "INV-" + LocalDate.now().toString().replace("-", "") + String.format("-%04d", count);
    }
}

