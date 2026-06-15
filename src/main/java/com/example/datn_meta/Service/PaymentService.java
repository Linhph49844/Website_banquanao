package com.example.datn_meta.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datn_meta.Entity.Addresses;
import com.example.datn_meta.Entity.Cart;
import com.example.datn_meta.Entity.CartDetail;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Invoice.InvoiceStatus;
import com.example.datn_meta.Entity.InvoiceDetail;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Entity.Payments.PaymentMethod;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Entity.Vouchers;
import com.example.datn_meta.Repository.AddressRepository;
import com.example.datn_meta.Repository.CartDetailsRepository;
import com.example.datn_meta.Repository.CartRepository;
import com.example.datn_meta.Repository.InvoiceDetailRepository;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.PromotionRepository;
import com.example.datn_meta.Repository.VoucherRepository;
import com.example.datn_meta.Entity.Promotion;

import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    public static final String SHOP_EMAIL = "meta.shop.officia@gmail.com";
    private final CartRepository cartRepo;
    private final CartDetailsRepository cartDetailsRepo;
    private final AddressRepository addressRepo;
    private final VoucherRepository voucherRepo;
    private final VoucherService voucherService;
    private final ProductDetailRepository productDetailRepo;
    private final InvoiceRepository invoiceRepo;
    private final InvoiceDetailRepository invoiceDetailRepo;
    private final PaymentRepository paymentRepo;
    private final PromotionRepository promotionRepo;
    private final VNPayService vnpayService;
    private final CartService cartService;
    private final com.example.datn_meta.inventory.InventoryService inventoryService;
    private final EmailService emailService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Data @Builder
    public static class CheckoutResult {
        private Long invoiceId;
        private boolean requiresRedirect;
        private boolean issueVat;
        private String redirectUrl;
        private String payUrl;
    }

    @Transactional
    public CheckoutResult checkout(Users user,
                                   Customers customer,
                                   Long addressId,
                                   Long voucherId,
                                   String recipientPhone,
                                   String recipientName,
                                   boolean issueVat,
                                   PaymentMethod method,
                                   String clientIp,
                                   java.util.List<Long> selectedCartDetailIds) {
        return checkout(user, customer, addressId, voucherId, null, recipientPhone, recipientName, issueVat, method, clientIp, selectedCartDetailIds);
    }

    @Transactional
    public CheckoutResult checkout(Users user,
                                   Customers customer,
                                   Long addressId,
                                   Long voucherId,
                                   Long freeShipVoucherId,
                                   String recipientPhone,
                                   String recipientName,
                                   boolean issueVat,
                                   PaymentMethod method,
                                   String clientIp,
                                   java.util.List<Long> selectedCartDetailIds) {

        Cart cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                .orElseThrow(() -> new IllegalStateException("Giỏ hàng trống"));
        List<CartDetail> allItems = cartDetailsRepo.findAllByCartFetch(cart);
        if (allItems.isEmpty()) throw new IllegalStateException("Giỏ hàng trống");

        System.out.println("[CHECKOUT] allItems count=" + allItems.size() + ", selectedCartDetailIds=" + selectedCartDetailIds);
        for (CartDetail item : allItems) {
            System.out.println("[CHECKOUT] All CartItem: cartDetailId=" + item.getId() + ", productDetailId=" + item.getProductDetail().getId());
        }

        // Nếu có selectedCartDetailIds, chỉ lấy các items đã chọn
        List<CartDetail> items;
        if (selectedCartDetailIds != null && !selectedCartDetailIds.isEmpty()) {
            java.util.Set<Long> selectedIdSet = new java.util.HashSet<>(selectedCartDetailIds);
            items = allItems.stream()
                    .filter(item -> selectedIdSet.contains(item.getId()))
                    .collect(java.util.stream.Collectors.toList());
            if (items.isEmpty()) throw new IllegalStateException("Không có sản phẩm nào được chọn để thanh toán");
            System.out.println("[CHECKOUT] Filtered items count=" + items.size());
        } else {
            // Mặc định dùng tất cả items nếu không có selectedIds
            items = allItems;
            System.out.println("[CHECKOUT] No selectedIds, using all items count=" + items.size());
        }

        Addresses addr = addressRepo.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElseThrow(() -> new IllegalArgumentException("Địa chỉ không hợp lệ"));

        BigDecimal subtotal = items.stream()
                .map(i -> i.getPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Xử lý Discount Voucher (percentage hoặc fixed_amount)
        Vouchers voucher = null;
        BigDecimal discount = BigDecimal.ZERO;
        if (voucherId != null) {
            voucher = voucherRepo.findById(voucherId).orElse(null);
            if (voucher != null && voucherService.isUsable(voucher, subtotal, user)) {
                // Chỉ tính discount nếu không phải free ship voucher
                if (voucher.getType() == null || !voucher.getType().name().equalsIgnoreCase("freeship")) {
                    discount = voucherService.calcDiscount(voucher, subtotal);
                }
            }
        }

        // Xử lý Free Ship Voucher
        BigDecimal shipping = calcShipping(subtotal);
        if (freeShipVoucherId != null) {
            Vouchers freeShipVoucher = voucherRepo.findById(freeShipVoucherId).orElse(null);
            if (freeShipVoucher != null && voucherService.isUsable(freeShipVoucher, subtotal, user)) {
                // Áp dụng free ship voucher: giảm shipping tối đa maxValue
                BigDecimal maxValue = freeShipVoucher.getMaxValue();
                if (maxValue != null && maxValue.compareTo(BigDecimal.ZERO) > 0) {
                    // Giảm shipping tối đa maxValue: shipping = max(0, shipping - min(maxValue, shipping))
                    BigDecimal reduction = maxValue.compareTo(shipping) < 0 ? maxValue : shipping;
                    shipping = shipping.subtract(reduction);
                    if (shipping.compareTo(BigDecimal.ZERO) < 0) {
                        shipping = BigDecimal.ZERO;
                    }
                } else {
                    // Nếu không có maxValue, giảm toàn bộ shipping
                    shipping = BigDecimal.ZERO;
                }
            }
        }

        BigDecimal grand = subtotal.subtract(discount).add(shipping);
        if (grand.compareTo(BigDecimal.ZERO) < 0) grand = BigDecimal.ZERO;

        Invoice inv = new Invoice();
        inv.setUser(user);
        inv.setCustomer(customer);
        inv.setVoucher(voucher);
        inv.setRecipientName(recipientName);
        inv.setPhone(recipientPhone);
        inv.setStatus(InvoiceStatus.pending);
        inv.setCode(genInvoiceCode());
        inv.setOrderType(Invoice.OrderType.online);
        inv.setLineTotal(subtotal);
        inv.setShippingFee(shipping);
        inv.setTotalAmount(grand);
        inv.setAddress(addr.getStreet() + ", " + addr.getWard()
                + (addr.getDistrict() == null || addr.getDistrict().isBlank() ? "" : ", " + addr.getDistrict())
                + ", " + addr.getCity());
        inv.setRecipientName(
                (recipientName != null && !recipientName.isBlank())
                        ? recipientName
                        : customer.getName()
        );
        inv.setPhone(
                (recipientPhone != null && !recipientPhone.isBlank())
                        ? recipientPhone
                        : customer.getPhone()
        );
        inv.setDeliveryDate(java.time.LocalDate.now());
        invoiceRepo.save(inv);

        for (CartDetail cd : items) {
            var pd = cd.getProductDetail();
            pd = productDetailRepo.findById(pd.getId()).orElseThrow();

            // Lấy thông tin promotion và xử lý Mua X tặng Y
            int actualQuantity = cd.getQuantity(); // Số lượng thực tế sẽ giao
            int freeQuantity = 0; // Số lượng được tặng

            java.util.Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
            if (promotionInfo != null && "buy_x_get_y".equalsIgnoreCase((String) promotionInfo.get("type"))) {
                // Lấy giá trị X từ promotion (discount_value)
                Object valueObj = promotionInfo.get("value");
                Object descObj = promotionInfo.get("description");

                if (valueObj != null) {
                    int buyX = ((BigDecimal) valueObj).intValue();
                    // Extract Y từ description (ví dụ: "Tặng 1" -> Y = 1, "Tặng 2" -> Y = 2)
                    int getY = extractYFromDescription(descObj != null ? descObj.toString() : "Tặng 1");

                    // Tính số lượng được tặng: (quantity / buyX) * getY
                    // Ví dụ: Mua 2 tặng 1, mua 4 → (4/2) * 1 = 2
                    // Ví dụ: Mua 2 tặng 2, mua 4 → (4/2) * 2 = 4
                    int times = cd.getQuantity() / buyX; // Số lần được tặng
                    freeQuantity = times * getY; // Tổng số lượng được tặng
                    actualQuantity = cd.getQuantity() + freeQuantity;

                    System.out.println("[CHECKOUT] Promotion buy_x_get_y for product " + pd.getId() + ": buy=" + cd.getQuantity() + ", buyX=" + buyX + ", getY=" + getY + ", times=" + times + ", free=" + freeQuantity + ", actual=" + actualQuantity);
                }
            }

            if (pd.getQuantity() < actualQuantity) {
                throw new IllegalStateException("Không đủ hàng cho " + pd.getProduct().getName());
            }

            // ✅ Lưu thông tin khuyến mãi vào InvoiceDetail
            BigDecimal originalPrice = cd.getPrice();
            BigDecimal discountedPrice = cd.getPrice();
            Promotion appliedPromotion = null;
            String promotionType = null;
            BigDecimal promotionDiscountValue = null;
            String promotionDescription = null;

            if (promotionInfo != null) {
                try {
                    Long promotionId = ((Number) promotionInfo.get("id")).longValue();
                    appliedPromotion = promotionRepo.findById(promotionId).orElse(null);
                    
                    if (appliedPromotion != null) {
                        promotionType = appliedPromotion.getPromotionType() != null 
                            ? appliedPromotion.getPromotionType().name() 
                            : (String) promotionInfo.get("type");
                        promotionDiscountValue = appliedPromotion.getDiscountValue();
                        promotionDescription = appliedPromotion.getDescription();

                        // Tính giá sau giảm (nếu là percentage hoặc fixed_amount)
                        String type = promotionType != null ? promotionType.toLowerCase() : "";
                        if (type.contains("percent")) {
                            BigDecimal promoDiscount = originalPrice
                                .multiply(promotionDiscountValue)
                                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                            discountedPrice = originalPrice.subtract(promoDiscount);
                            if (discountedPrice.compareTo(BigDecimal.ZERO) < 0) {
                                discountedPrice = BigDecimal.ZERO;
                            }
                        } else if (type.contains("fixed")) {
                            discountedPrice = originalPrice.subtract(promotionDiscountValue);
                            if (discountedPrice.compareTo(BigDecimal.ZERO) < 0) {
                                discountedPrice = BigDecimal.ZERO;
                            }
                        }
                        // buy_x_get_y không thay đổi giá, chỉ tặng thêm sản phẩm
                    }
                } catch (Exception e) {
                    System.err.println("Error saving promotion info: " + e.getMessage());
                }
            }

            InvoiceDetail line = new InvoiceDetail();
            line.setInvoice(inv);
            line.setProductDetail(pd);
            line.setQuantity(actualQuantity); // Số lượng thực tế (mua + tặng)
            line.setUnitPrice(cd.getPrice());
            line.setLineTotal(cd.getPrice().multiply(BigDecimal.valueOf(cd.getQuantity()))); // Chỉ tính tiền cho số lượng mua
            line.setStatus(InvoiceDetail.Status.pending);
            line.setCreateDate(LocalDateTime.now());
            
            // ✅ Lưu thông tin khuyến mãi
            line.setPromotion(appliedPromotion);
            line.setPromotionType(promotionType);
            line.setPromotionDiscountValue(promotionDiscountValue);
            line.setPromotionDescription(promotionDescription);
            line.setOriginalPrice(originalPrice);
            line.setDiscountedPrice(discountedPrice);
            
            invoiceDetailRepo.save(line);

            // KHÔNG trừ kho ở đây - chỉ trừ khi thanh toán thành công (payment status = completed)
            // Kho đã được kiểm tra ở trên (dòng 193-195)
        }

        Payments pay = new Payments();
        pay.setInvoice(inv);
        pay.setAmount(grand);
        pay.setMethod(method);
        pay.setStatus(Payments.PaymentStatus.pending);
        pay.setCreatedAt(LocalDateTime.now());
        paymentRepo.save(pay);

        // Gửi email thông báo đơn hàng mới cần xác nhận cho shop (nếu là bank transfer hoặc COD)
        // e_wallet sẽ được gửi email khi thanh toán thành công (trong markPaid)
        if (method == PaymentMethod.bank_transfer || method == PaymentMethod.cash) {
            try {
                log.info("📧 ========================================");
                log.info("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG MỚI (CẦN XÁC NHẬN)");
                log.info("📧 InvoiceId: {}", inv.getId());
                log.info("📧 PaymentMethod: {}", method);
                log.info("📧 Shop Email: {}", SHOP_EMAIL);
                log.info("📧 ========================================");

                // Gửi email trong thread riêng
                final Long finalInvoiceId = inv.getId();
                final Payments.PaymentMethod finalMethod = method;

                new Thread(() -> {
                    try {
                        sendOrderPendingEmail(finalInvoiceId, finalMethod);
                        log.info("✅ Đã gửi email thông báo đơn hàng mới cần xác nhận cho invoiceId: {}", finalInvoiceId);
                    } catch (Exception e) {
                        log.error("❌ Lỗi khi gửi email thông báo đơn hàng mới: {}", e.getMessage(), e);
                    }
                }, "EmailSender-NewOrder-" + inv.getId()).start();
            } catch (Exception e) {
                log.error("❌ Lỗi khi khởi tạo thread gửi email: {}", e.getMessage(), e);
                // Không throw để không làm gián đoạn quá trình checkout
            }
        }

        if (method == PaymentMethod.e_wallet) {
            long amountVnd = grand.setScale(0, RoundingMode.HALF_UP).longValueExact();
            String payUrl = vnpayService.buildPayUrl(inv.getId(), amountVnd, clientIp);
            return CheckoutResult.builder()
                    .invoiceId(inv.getId())
                    .requiresRedirect(true)
                    .redirectUrl(payUrl)
                    .payUrl(payUrl)
                    .build();
        }

        // COD: Xóa các items đã thanh toán khỏi giỏ
        // Chỉ xóa các items đã được chọn để thanh toán
        System.out.println("[CHECKOUT COD] InvoiceId=" + inv.getId() + ", items to delete count=" + items.size());
        for (CartDetail item : items) {
            System.out.println("[CHECKOUT COD] Deleting cartDetailId=" + item.getId() + ", productDetailId=" + item.getProductDetail().getId());
            cartDetailsRepo.deleteById(item.getId());
        }

        return CheckoutResult.builder()
                .invoiceId(inv.getId())
                .requiresRedirect(false)
                .redirectUrl(null)
                .payUrl(null)
                .build();
    }

    @Transactional
    public void markPaid(Long invoiceId, String gatewayTxn) {
        Invoice inv = invoiceRepo.findById(invoiceId).orElseThrow();

        // ❌ KHÔNG set status = confirmed ở đây - giữ nguyên pending
        // Chỉ admin mới được set status = confirmed, khi đó trigger sẽ tự động trừ kho
        // if (inv.getStatus() != InvoiceStatus.confirmed) {
        //     inv.setStatus(InvoiceStatus.confirmed);
        //     invoiceRepo.save(inv);
        // }

        Payments pay = paymentRepo.findByInvoice_Id(invoiceId)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy payment"));
        pay.setStatus(Payments.PaymentStatus.completed);
        pay.setNote(gatewayTxn);
        paymentRepo.save(pay);

        // ========================== KHO ==========================
        // ❌ KHÔNG trừ kho ở đây - chỉ trừ khi admin xác nhận hóa đơn (status = confirmed)
        // Trigger SQL sẽ tự động trừ kho khi invoice status = confirmed
        // ======================== HẾT KHO ========================

        // Xóa các items đã thanh toán khỏi giỏ hàng
        // Tìm các CartDetail dựa trên InvoiceDetail của invoice
        Customers customer = inv.getCustomer();
        Cart cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(customer, Cart.Status.active)
                .orElse(null);

        if (cart != null) {
            List<InvoiceDetail> invoiceDetails = invoiceDetailRepo.findByInvoice_Id(invoiceId);
            List<CartDetail> allCartItems = cartDetailsRepo.findAllByCartFetch(cart);

            System.out.println("[MARKPAID] InvoiceId=" + invoiceId + ", InvoiceDetail count=" + invoiceDetails.size() + ", CartDetail count=" + allCartItems.size());

            // Tạo map để track số lượng cần xóa cho mỗi productDetail
            java.util.Map<Long, Integer> toDeleteMap = new java.util.HashMap<>();
            for (InvoiceDetail invDetail : invoiceDetails) {
                Long pdId = invDetail.getProductDetail().getId();
                toDeleteMap.put(pdId, toDeleteMap.getOrDefault(pdId, 0) + invDetail.getQuantity());
                System.out.println("[MARKPAID] InvoiceDetail: productDetailId=" + pdId + ", quantity=" + invDetail.getQuantity());
            }

            // Xóa các CartDetail tương ứng với InvoiceDetail
            for (CartDetail cartItem : allCartItems) {
                Long pdId = cartItem.getProductDetail().getId();
                Integer quantityToDelete = toDeleteMap.get(pdId);

                System.out.println("[MARKPAID] CartDetail: cartDetailId=" + cartItem.getId() + ", productDetailId=" + pdId + ", cartQty=" + cartItem.getQuantity() + ", quantityToDelete=" + quantityToDelete);

                if (quantityToDelete != null && quantityToDelete > 0) {
                    int cartQty = cartItem.getQuantity();
                    if (cartQty <= quantityToDelete) {
                        // Xóa toàn bộ item nếu số lượng giỏ <= số lượng cần xóa
                        System.out.println("[MARKPAID] Deleting cartDetailId=" + cartItem.getId() + " completely");
                        cartDetailsRepo.deleteById(cartItem.getId());
                        toDeleteMap.put(pdId, quantityToDelete - cartQty);
                    } else {
                        // Giảm số lượng nếu còn dư
                        System.out.println("[MARKPAID] Reducing quantity of cartDetailId=" + cartItem.getId() + " from " + cartQty + " to " + (cartQty - quantityToDelete));
                        cartItem.setQuantity(cartQty - quantityToDelete);
                        cartDetailsRepo.save(cartItem);
                        toDeleteMap.put(pdId, 0);
                    }
                }
            }
        }

        // Gửi email thông báo đơn hàng thành công cho shop - LUÔN GỬI khi payment completed
        log.info("📧 ========================================");
        log.info("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG (ONLINE)");
        log.info("📧 InvoiceId: {}", invoiceId);
        log.info("📧 PaymentMethod: {}", pay.getMethod());
        log.info("📧 Shop Email: {}", SHOP_EMAIL);
        log.info("📧 ========================================");

        // Gửi email trong thread riêng để không block quá trình thanh toán
        final Long finalInvoiceId = invoiceId;
        final Payments.PaymentMethod finalPaymentMethod = pay.getMethod();

        new Thread(() -> {
            int maxRetries = 3;
            int retryCount = 0;
            boolean success = false;

            while (retryCount < maxRetries && !success) {
                try {
                    if (retryCount > 0) {
                        log.info("📧 Thử gửi email lần {} cho invoiceId: {}", retryCount + 1, finalInvoiceId);
                        Thread.sleep(2000); // Đợi 2 giây trước khi retry
                    }

                    sendOrderSuccessEmail(finalInvoiceId, finalPaymentMethod);
                    success = true;
                    log.info("✅ Đã gửi email thông báo đơn hàng thành công cho invoiceId: {}", finalInvoiceId);
                } catch (Exception e) {
                    retryCount++;
                    log.error("❌ ========================================");
                    log.error("❌ LỖI KHÔNG XÁC ĐỊNH KHI GỬI EMAIL:");
                    log.error("❌ Email: {}", SHOP_EMAIL);
                    log.error("❌ InvoiceId: {}", finalInvoiceId);
                    log.error("❌ Lỗi: {}", e.getMessage());
                    log.error("❌ Lỗi chi tiết: {}", e.getClass().getName());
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

                    if (retryCount >= maxRetries) {
                        log.error("❌ Đã thử gửi email {} lần nhưng vẫn thất bại cho invoiceId: {}", maxRetries, finalInvoiceId);
                    }
                }
            }
        }, "EmailSender-OnlinePayment-" + invoiceId).start();
    }

    /**
     * Public method để test gửi email thông báo đơn hàng thành công cho shop
     * Dùng cho testing/debugging
     */
    public void testSendOrderSuccessEmail(Long invoiceId) {
        Payments pay = paymentRepo.findByInvoice_Id(invoiceId).orElse(null);
        if (pay == null) {
            throw new IllegalStateException("Không tìm thấy payment cho invoiceId: " + invoiceId);
        }
        sendOrderSuccessEmail(invoiceId, pay.getMethod());
    }

    /**
     * Gửi email thông báo đơn hàng thành công cho shop
     */
    private void sendOrderSuccessEmail(Long invoiceId, Payments.PaymentMethod paymentMethod) {
        try {
            // Sử dụng findByIdWithCustomer để load Customer cùng lúc (tránh LazyInitializationException)
            Invoice inv = invoiceRepo.findByIdWithCustomer(invoiceId).orElse(null);
            if (inv == null) return;

            String invoiceCode = inv.getCode();
            BigDecimal totalAmount = inv.getTotalAmount();
            if (totalAmount == null) totalAmount = BigDecimal.ZERO;

            // Lấy tên khách hàng - xử lý an toàn
            String customerName = DEFAULT_CUSTOMER_NAME;
            try {
                // Ưu tiên lấy từ recipientName (đã được lưu trực tiếp trong invoice)
                if (inv.getRecipientName() != null && !inv.getRecipientName().trim().isEmpty()) {
                    customerName = inv.getRecipientName();
                } else if (inv.getCustomer() != null && inv.getCustomer().getName() != null) {
                    // Customer đã được fetch cùng với invoice nên an toàn để gọi
                    customerName = inv.getCustomer().getName();
                }
            } catch (Exception e) {
                // Fallback: sử dụng recipientName hoặc default
                log.warn("⚠️ Không thể lấy tên Customer, sử dụng recipientName hoặc default: {}", e.getMessage());
                customerName = inv.getRecipientName() != null ? inv.getRecipientName() : DEFAULT_CUSTOMER_NAME;
            }

            // Format số tiền
            String totalAmountFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", totalAmount.longValue());

            // Format ngày giờ - lấy từ payment hoặc dùng thời gian hiện tại
            LocalDateTime createdAt = LocalDateTime.now();
            Payments pay = paymentRepo.findByInvoice_Id(invoiceId).orElse(null);
            if (pay != null && pay.getCreatedAt() != null) {
                createdAt = pay.getCreatedAt();
            }
            java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", java.util.Locale.forLanguageTag("vi-VN"));
            String orderDate = createdAt.format(formatter);

            // Format payment method - ưu tiên lấy từ payment record trong DB
            Payments.PaymentMethod finalPaymentMethod = paymentMethod;
            if (pay != null && pay.getMethod() != null) {
                finalPaymentMethod = pay.getMethod();
            }
            String paymentMethodStr = finalPaymentMethod != null ? finalPaymentMethod.name() : "unknown";

            // Lấy danh sách sản phẩm
            List<InvoiceDetail> details = invoiceDetailRepo.findByInvoice_Id(invoiceId);
            StringBuilder itemsHtml = new StringBuilder();
            for (InvoiceDetail detail : details) {
                String productName = detail.getProductDetail().getProduct().getName();
                Integer quantity = detail.getQuantity();
                BigDecimal unitPrice = detail.getUnitPrice();
                BigDecimal lineTotal = detail.getLineTotal();

                if (unitPrice == null) unitPrice = BigDecimal.ZERO;
                if (lineTotal == null) lineTotal = BigDecimal.ZERO;

                // Lấy màu và size nếu có
                String color = detail.getProductDetail().getColor() != null ? detail.getProductDetail().getColor().getName() : null;
                String size = detail.getProductDetail().getSize() != null ? detail.getProductDetail().getSize().getName() : null;

                StringBuilder productNameFull = new StringBuilder(productName);
                if (color != null && !color.trim().isEmpty()) {
                    productNameFull.append(" - ").append(color);
                }
                if (size != null && !size.trim().isEmpty()) {
                    productNameFull.append(" - Size ").append(size);
                }

                String unitPriceFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", unitPrice.longValue());
                String lineTotalFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", lineTotal.longValue());

                itemsHtml.append("<div class='item-row'>")
                        .append("<strong>").append(escapeHtml(productNameFull.toString())).append("</strong><br>")
                        .append("Số lượng: ").append(quantity)
                        .append(" × ").append(unitPriceFormatted)
                        .append(" = <strong style='color: #28a745;'>").append(lineTotalFormatted).append("</strong>")
                        .append("</div>");
            }

            // Gửi email
            log.info("📧 Đang gửi email đến: {}", SHOP_EMAIL);
            log.info("📧 Phương thức thanh toán: {}", paymentMethodStr);
            emailService.sendOrderSuccessNotification(
                    SHOP_EMAIL,
                    invoiceCode,
                    customerName,
                    totalAmountFormatted,
                    paymentMethodStr,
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
            throw e; // Re-throw để retry mechanism có thể xử lý
        }
    }

    /**
     * Gửi email thông báo đơn hàng mới cần xác nhận cho shop (pending payment)
     */
    private void sendOrderPendingEmail(Long invoiceId, Payments.PaymentMethod paymentMethod) {
        try {
            // Sử dụng native query để tránh LazyInitializationException
            String invoiceSql = "SELECT i.invoice_code, i.total_amount, i.recipient_name, " +
                    "c.customer_name, p.payment_method, p.created_at " +
                    "FROM Invoice i " +
                    "LEFT JOIN Customers c ON i.customer_id = c.customer_id " +
                    "LEFT JOIN Payments p ON p.invoice_id = i.id_invoice " +
                    "WHERE i.id_invoice = ?";

            @SuppressWarnings("unchecked")
            List<Object[]> invoiceResults = entityManager.createNativeQuery(invoiceSql)
                    .setParameter(1, invoiceId)
                    .getResultList();

            if (invoiceResults.isEmpty()) {
                log.warn("⚠️ Không tìm thấy invoice với id: {}", invoiceId);
                return;
            }

            Object[] invoiceRow = invoiceResults.get(0);
            String invoiceCode = (String) invoiceRow[0];
            BigDecimal totalAmount = invoiceRow[1] != null ? (BigDecimal) invoiceRow[1] : BigDecimal.ZERO;
            String recipientName = invoiceRow[2] != null ? (String) invoiceRow[2] : null;
            String customerNameFromDb = invoiceRow[3] != null ? (String) invoiceRow[3] : null;
            String paymentMethodFromDb = invoiceRow[4] != null ? (String) invoiceRow[4] : null;
            Object createdAtObj = invoiceRow[5];

            String customerName = DEFAULT_CUSTOMER_NAME;
            if (customerNameFromDb != null && !customerNameFromDb.trim().isEmpty()) {
                customerName = customerNameFromDb;
            } else if (recipientName != null && !recipientName.trim().isEmpty()) {
                customerName = recipientName;
            }

            // Format số tiền
            String totalAmountFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", totalAmount.longValue());

            // Format ngày giờ
            LocalDateTime createdAt = LocalDateTime.now();
            if (createdAtObj != null && createdAtObj instanceof java.sql.Timestamp) {
                createdAt = ((java.sql.Timestamp) createdAtObj).toLocalDateTime();
            }
            java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", java.util.Locale.forLanguageTag("vi-VN"));
            String orderDate = createdAt.format(formatter);

            // Format payment method - ưu tiên lấy từ payment record trong DB
            String paymentMethodStr = "unknown";
            if (paymentMethodFromDb != null && !paymentMethodFromDb.trim().isEmpty()) {
                paymentMethodStr = paymentMethodFromDb;
            } else if (paymentMethod != null) {
                paymentMethodStr = paymentMethod.name();
            }

            // Lấy danh sách sản phẩm bằng native query
            String itemsSql = "SELECT p.products_name, id.quantity, id.unit_price, id.line_total, " +
                    "c.color_name, s.size_name " +
                    "FROM Invoice_Detail id " +
                    "JOIN Products_Detail pd ON id.id_product_detail = pd.id_product_detail " +
                    "JOIN Products p ON pd.id_product = p.id_Product " +
                    "LEFT JOIN Color c ON pd.id_color = c.id_color " +
                    "LEFT JOIN Size s ON pd.id_size = s.id_size " +
                    "WHERE id.id_invoice = ? " +
                    "ORDER BY id.id_invoice_detail";

            @SuppressWarnings("unchecked")
            List<Object[]> itemsResults = entityManager.createNativeQuery(itemsSql)
                    .setParameter(1, invoiceId)
                    .getResultList();

            StringBuilder itemsHtml = new StringBuilder();
            for (Object[] row : itemsResults) {
                String productName = (String) row[0];
                Integer quantity = ((Number) row[1]).intValue();
                BigDecimal unitPrice = row[2] != null ? (BigDecimal) row[2] : BigDecimal.ZERO;
                BigDecimal lineTotal = row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO;
                String color = row[4] != null ? (String) row[4] : null;
                String size = row[5] != null ? (String) row[5] : null;

                StringBuilder productNameFull = new StringBuilder(productName);
                if (color != null && !color.trim().isEmpty()) {
                    productNameFull.append(" - ").append(color);
                }
                if (size != null && !size.trim().isEmpty()) {
                    productNameFull.append(" - Size ").append(size);
                }

                String unitPriceFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", unitPrice.longValue());
                String lineTotalFormatted = String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d đ", lineTotal.longValue());

                itemsHtml.append("<div class='item-row'>")
                        .append("<strong>").append(escapeHtml(productNameFull.toString())).append("</strong><br>")
                        .append("Số lượng: ").append(quantity)
                        .append(" × ").append(unitPriceFormatted)
                        .append(" = <strong style='color: #28a745;'>").append(lineTotalFormatted).append("</strong>")
                        .append("</div>");
            }

            // Gửi email
            log.info("📧 Đang gửi email thông báo đơn hàng mới đến: {}", SHOP_EMAIL);
            log.info("📧 Phương thức thanh toán: {}", paymentMethodStr);
            emailService.sendOrderPendingNotification(
                    SHOP_EMAIL,
                    invoiceCode,
                    customerName,
                    totalAmountFormatted,
                    paymentMethodStr,
                    orderDate,
                    itemsHtml.toString()
            );

            log.info("✅ Đã gửi email thông báo đơn hàng mới {} cần xác nhận đến shop {}", invoiceCode, SHOP_EMAIL);
        } catch (Exception e) {
            log.error("❌ ========================================");
            log.error("❌ LỖI KHI GỬI EMAIL THÔNG BÁO ĐƠN HÀNG MỚI:");
            log.error("❌ InvoiceId: {}", invoiceId);
            log.error("❌ Error: {}", e.getMessage());
            log.error("❌ Error Type: {}", e.getClass().getName());
            if (e.getCause() != null) {
                log.error("❌ Cause: {}", e.getCause().getMessage());
            }
            log.error("❌ ========================================");
            e.printStackTrace();
            throw e;
        }
    }

    private static final String DEFAULT_CUSTOMER_NAME = "Khách lẻ";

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

    public Optional<Payments> getPaymentByInvoice(Long invoiceId) {
        return paymentRepo.findByInvoice_Id(invoiceId);
    }

    // Helper method để extract Y từ description (ví dụ: "Tặng 1" -> 1, "Tặng 2" -> 2)
    private int extractYFromDescription(String description) {
        if (description == null || description.trim().isEmpty()) {
            return 1; // Default: tặng 1
        }
        try {
            // Tìm số trong description sau từ "Tặng"
            java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("(?i)Tặng\\s*(\\d+)");
            java.util.regex.Matcher matcher = pattern.matcher(description.trim());
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        } catch (Exception e) {
            System.err.println("Error extracting Y from description: " + description + " - " + e.getMessage());
        }
        return 1; // Default: tặng 1
    }

    // Helper method để lấy thông tin promotion (bao gồm type và description)
    private java.util.Map<String, Object> getPromotionInfo(Long productDetailId) {
        try {
            String promoQuery =
                    "SELECT p.promotion_id, p.promotion_type, p.discount_value, p.description " +
                            "FROM Promotion_Detail pd JOIN Promotion p ON p.promotion_id = pd.id_promotion " +
                            "WHERE pd.id_product_detail = ? AND p.status = 'active' " +
                            "AND GETDATE() BETWEEN p.start_date AND p.end_date " +
                            "ORDER BY p.start_date DESC";

            @SuppressWarnings("unchecked")
            List<Object[]> promoResults = entityManager.createNativeQuery(promoQuery)
                    .setParameter(1, productDetailId)
                    .setMaxResults(1)
                    .getResultList();

            if (promoResults != null && !promoResults.isEmpty()) {
                Object[] prow = promoResults.get(0);
                java.util.Map<String, Object> promoInfo = new java.util.HashMap<>();
                promoInfo.put("id", prow[0]);
                promoInfo.put("type", prow[1]);
                promoInfo.put("value", prow[2]);
                promoInfo.put("description", prow[3]);
                return promoInfo;
            }
        } catch (Exception e) {
            System.err.println("Error getting promotion info: " + e.getMessage());
        }
        return null;
    }

    private BigDecimal calcShipping(BigDecimal subtotal) {
        return subtotal.compareTo(new BigDecimal("2000000")) >= 0
                ? BigDecimal.ZERO : new BigDecimal("30000");
    }

    private String genInvoiceCode() {
        long ts = System.currentTimeMillis();
        return "INV" + ts;
    }
}

