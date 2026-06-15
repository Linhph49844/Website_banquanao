package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.*;
import com.example.datn_meta.Repository.*;
import com.example.datn_meta.Service.CustomerService;
import com.example.datn_meta.Service.InvoiceService;
import com.example.datn_meta.Service.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.support.SessionStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.example.datn_meta.session.CheckoutSession;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Controller
@RequiredArgsConstructor
@SessionAttributes("checkout")
public class CheckoutController {

    private final CartRepository cartRepo;
    private final CartDetailsRepository cartDetailsRepo;
    private final CustomerService customerService;
    private final UserDao userDao;
    private final VoucherService voucherService;
    private final AddressRepository addressRepo;
    private final CustomerRepository customerRepo;
    private final InvoiceService invoiceService;
    private final ProductDetailRepository productDetailRepo;

    @PersistenceContext
    private EntityManager entityManager;

    @ModelAttribute("checkout")
    public CheckoutSession checkoutSession() {
        return new CheckoutSession();
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    @GetMapping("/payment")
    public String paymentPage(@AuthenticationPrincipal Object principal,
                              @ModelAttribute("checkout") CheckoutSession cs,
                              @RequestParam(required = false) String selectedIds,
                              Model model,
                              HttpServletResponse response) {

        // Set headers to prevent chunked encoding issues
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);

        Users user = resolveUser(principal);
        if (user == null) return "redirect:/auth/login";

        var customer = customerService.getOrCreateFor(user);
        model.addAttribute("customer", customer);
        model.addAttribute("user", user);

        // Kiểm tra xem có phải buyNow không
        List<CartDetail> items;
        if (cs.getIsBuyNow() != null && cs.getIsBuyNow() && cs.getBuyNowProductDetailId() != null) {
            // Mua ngay: tạo CartDetail tạm từ productDetailId và quantity
            System.out.println("[PAYMENT_PAGE] BuyNow mode: productDetailId=" + cs.getBuyNowProductDetailId() + ", quantity=" + cs.getBuyNowQuantity());

            ProductDetail pd = productDetailRepo.fetchById(cs.getBuyNowProductDetailId())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy sản phẩm"));

            // Lấy thông tin promotion (bao gồm type và description)
            java.util.Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
            if (promotionInfo != null) {
                pd.setPromotionType((String) promotionInfo.get("type"));
                pd.setPromotionDescription((String) promotionInfo.get("description"));
            }

            // Tính giá khuyến mãi nếu có (chỉ cho percentage và fixed_amount)
            BigDecimal finalPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
            if (finalPrice == null) {
                finalPrice = pd.getPrice();
            }
            pd.setDiscountedPrice(finalPrice);

            // Tạo CartDetail tạm (không lưu vào DB)
            CartDetail tempCartDetail = new CartDetail();
            tempCartDetail.setId(0L); // ID tạm
            tempCartDetail.setProductDetail(pd);
            tempCartDetail.setQuantity(cs.getBuyNowQuantity());
            tempCartDetail.setPrice(finalPrice);

            items = List.of(tempCartDetail);
            cs.setSelectedCartDetailIds(null); // Không có cartDetailId cho buyNow
        } else {
            // Thanh toán từ giỏ hàng như bình thường
            var cart = cartRepo.findFirstByCustomerAndStatusOrderByCreatedAtDesc(
                    customer, Cart.Status.active).orElse(null);

            List<CartDetail> allItems = (cart == null) ? List.of() : cartDetailsRepo.findAllByCartFetch(cart);

            // Lấy thông tin promotion và tính giá khuyến mãi cho các items
            for (CartDetail item : allItems) {
                if (item.getProductDetail() != null) {
                    var pd = item.getProductDetail();

                    // Lấy thông tin promotion (bao gồm type và description)
                    java.util.Map<String, Object> promotionInfo = getPromotionInfo(pd.getId());
                    if (promotionInfo != null) {
                        pd.setPromotionType((String) promotionInfo.get("type"));
                        pd.setPromotionDescription((String) promotionInfo.get("description"));
                    }

                    // Tính giá khuyến mãi nếu có (chỉ cho percentage và fixed_amount)
                    BigDecimal discountedPrice = getDiscountedPrice(pd.getId(), pd.getPrice());
                    if (discountedPrice != null) {
                        pd.setDiscountedPrice(discountedPrice);
                    }
                }
            }

            System.out.println("[PAYMENT_PAGE] Cart mode: selectedIds param=" + selectedIds + ", allItems count=" + allItems.size());
            for (CartDetail item : allItems) {
                System.out.println("[PAYMENT_PAGE] CartItem: cartDetailId=" + item.getId() + ", productDetailId=" + item.getProductDetail().getId());
            }

            // Nếu có selectedIds, chỉ lấy các items đã chọn
            if (selectedIds != null && !selectedIds.trim().isEmpty()) {
                try {
                    java.util.Set<Long> selectedIdSet = new java.util.HashSet<>();
                    String[] idArray = selectedIds.split(",");
                    for (String idStr : idArray) {
                        try {
                            Long id = Long.parseLong(idStr.trim());
                            selectedIdSet.add(id);
                        } catch (NumberFormatException e) {
                            // Bỏ qua ID không hợp lệ
                        }
                    }

                    System.out.println("[PAYMENT_PAGE] Parsed selectedIds=" + selectedIdSet);

                    items = allItems.stream()
                            .filter(item -> selectedIdSet.contains(item.getId()))
                            .collect(java.util.stream.Collectors.toList());

                    System.out.println("[PAYMENT_PAGE] Filtered items count=" + items.size());

                    // Lưu selectedIds vào session để dùng khi checkout
                    cs.setSelectedCartDetailIds(new java.util.ArrayList<>(selectedIdSet));
                } catch (Exception e) {
                    // Nếu có lỗi parse, dùng tất cả items
                    items = allItems;
                }
            } else {
                // Nếu không có selectedIds, dùng tất cả items
                items = allItems;
                // Lưu tất cả IDs vào session
                if (!allItems.isEmpty()) {
                    java.util.Set<Long> allIds = allItems.stream()
                            .map(CartDetail::getId)
                            .collect(java.util.stream.Collectors.toSet());
                    cs.setSelectedCartDetailIds(new java.util.ArrayList<>(allIds));
                    System.out.println("[PAYMENT_PAGE] No selectedIds, saved all cartDetailIds to session: " + allIds);
                }
            }
        }

        var defaultAddr = addressRepo
                .findFirstByCustomerAndIsDefaultTrueOrderByIdDesc(customer)
                .orElse(null);

        // Lấy danh sách tất cả địa chỉ của customer để hiển thị cho người dùng chọn
        List<Addresses> allAddresses = addressRepo.findByCustomer_IdOrderByIsDefaultDescIdDesc(customer.getId());
        model.addAttribute("addresses", allAddresses);

        // Fallback: nếu không có default address, lấy địa chỉ đầu tiên của customer
        if (defaultAddr == null && !allAddresses.isEmpty()) {
            defaultAddr = allAddresses.get(0);
        }

        BigDecimal subtotal = (items == null || items.isEmpty())
                ? BigDecimal.ZERO
                : items.stream()
                .map(cd -> {
                    // Dùng giá khuyến mãi nếu có, không có thì dùng giá gốc
                    BigDecimal unitPrice = cd.getPrice();
                    if (cd.getProductDetail() != null && cd.getProductDetail().getDiscountedPrice() != null) {
                        unitPrice = cd.getProductDetail().getDiscountedPrice();
                    }
                    return unitPrice.multiply(BigDecimal.valueOf(cd.getQuantity()));
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        cs.setSubtotal(subtotal);

        // Xử lý Discount Voucher (percentage hoặc fixed_amount)
        Vouchers discountVoucher = null;
        BigDecimal discount = BigDecimal.ZERO;

        if (cs.getDiscountVoucherId() != null) {
            discountVoucher = voucherService.get(cs.getDiscountVoucherId()).orElse(null);
            if (discountVoucher != null && voucherService.isUsable(discountVoucher, subtotal, user)) {
                discount = voucherService.calcDiscount(discountVoucher, subtotal);
            } else {
                cs.setDiscountVoucherId(null);
                discountVoucher = null;
            }
        }

        // Legacy support: xử lý voucherId cũ nếu không có discountVoucherId
        Vouchers v = null;
        if (cs.getVoucherId() != null && cs.getDiscountVoucherId() == null) {
            v = voucherService.get(cs.getVoucherId()).orElse(null);
            if (v != null && voucherService.isUsable(v, subtotal, user)) {
                // Chỉ dùng voucher cũ nếu không phải free ship
                if (v.getType() != null && !v.getType().name().equalsIgnoreCase("freeship")) {
                    discount = voucherService.calcDiscount(v, subtotal);
                    discountVoucher = v;
                } else {
                    cs.setVoucherId(null);
                }
            } else {
                cs.setVoucherId(null);
            }
        }

        cs.setDiscount(discount);

        // Xử lý Free Ship Voucher
        Vouchers freeShipVoucher = null;
        BigDecimal shipping = calcShipping(subtotal);

        if (cs.getFreeShipVoucherId() != null) {
            freeShipVoucher = voucherService.get(cs.getFreeShipVoucherId()).orElse(null);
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
            } else {
                cs.setFreeShipVoucherId(null);
                freeShipVoucher = null;
                // Nếu voucher không hợp lệ, tính shipping bình thường
                shipping = calcShipping(subtotal);
            }
        }

        // Legacy support: kiểm tra voucherId cũ có phải free ship không
        if (cs.getVoucherId() != null && cs.getFreeShipVoucherId() == null && v != null) {
            if (v.getType() != null && v.getType().name().equalsIgnoreCase("freeship")) {
                if (voucherService.isUsable(v, subtotal, user)) {
                    freeShipVoucher = v;
                    // Tính lại shipping với voucher cũ
                    shipping = calcShipping(subtotal);
                    BigDecimal maxValue = v.getMaxValue();
                    if (maxValue != null && maxValue.compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal reduction = maxValue.compareTo(shipping) < 0 ? maxValue : shipping;
                        shipping = shipping.subtract(reduction);
                        if (shipping.compareTo(BigDecimal.ZERO) < 0) {
                            shipping = BigDecimal.ZERO;
                        }
                    } else {
                        shipping = BigDecimal.ZERO;
                    }
                } else {
                    cs.setVoucherId(null);
                    shipping = calcShipping(subtotal);
                }
            }
        }

        cs.setShipping(shipping != null ? shipping : BigDecimal.ZERO);

        // Tính grand total = subtotal - discount + shipping
        BigDecimal grand = subtotal.subtract(cs.getDiscount()).add(cs.getShipping());
        cs.setGrandTotal(grand != null ? grand : BigDecimal.ZERO);

        var applicable = voucherService.listApplicable(subtotal, user);

        // Hiển thị voucher đã chọn
        String selectedVoucherText = null;
        String selectedFreeShipVoucherText = null;
        String selectedDiscountVoucherText = null;

        if (cs.getVoucherId() != null && v != null && cs.getFreeShipVoucherId() == null && cs.getDiscountVoucherId() == null) {
            // Legacy support: hiển thị voucher cũ
            selectedVoucherText = (v.getCode() != null ? v.getCode() : v.getName());
            if (v.getType() != null && !v.getType().name().equalsIgnoreCase("freeship")) {
                selectedVoucherText += " (-" + cs.getDiscount().toPlainString() + ")";
            }
        }

        // Hiển thị free ship voucher
        if (freeShipVoucher != null) {
            selectedFreeShipVoucherText = (freeShipVoucher.getCode() != null ? freeShipVoucher.getCode() : freeShipVoucher.getName());
            if (freeShipVoucher.getMaxValue() != null) {
                selectedFreeShipVoucherText += " (Tối đa: " + freeShipVoucher.getMaxValue().toPlainString() + "đ)";
            }
        }

        // Hiển thị discount voucher
        String selectedDiscountVoucherTypeText = null;
        BigDecimal selectedDiscountVoucherMaxValue = null;
        if (discountVoucher != null) {
            selectedDiscountVoucherText = (discountVoucher.getCode() != null ? discountVoucher.getCode() : discountVoucher.getName());
            selectedDiscountVoucherText += " (-" + cs.getDiscount().toPlainString() + "đ)";

            // Xác định loại voucher
            if (discountVoucher.getType() != null) {
                if (discountVoucher.getType().name().equalsIgnoreCase("percentage")) {
                    selectedDiscountVoucherTypeText = "Giảm % tiền";
                } else if (discountVoucher.getType().name().equalsIgnoreCase("fixed_amount")) {
                    selectedDiscountVoucherTypeText = "Giảm số tiền";
                }
            }

            // Lấy maxValue nếu có
            selectedDiscountVoucherMaxValue = discountVoucher.getMaxValue();
        }

        model.addAttribute("selectedVoucherId", cs.getVoucherId());
        model.addAttribute("selectedVoucherText", selectedVoucherText);
        model.addAttribute("selectedFreeShipVoucherId", cs.getFreeShipVoucherId());
        model.addAttribute("selectedFreeShipVoucherText", selectedFreeShipVoucherText);
        model.addAttribute("selectedFreeShipVoucherMaxValue", freeShipVoucher != null ? freeShipVoucher.getMaxValue() : null);
        model.addAttribute("selectedDiscountVoucherId", cs.getDiscountVoucherId());
        model.addAttribute("selectedDiscountVoucherText", selectedDiscountVoucherText);
        model.addAttribute("selectedDiscountVoucherTypeText", selectedDiscountVoucherTypeText);
        model.addAttribute("selectedDiscountVoucherMaxValue", selectedDiscountVoucherMaxValue);
        model.addAttribute("items", items);
        model.addAttribute("subtotal", subtotal);
        model.addAttribute("vouchers", applicable);
        model.addAttribute("discount", cs.getDiscount());
        model.addAttribute("grand", cs.getGrandTotal());
        model.addAttribute("shipping", shipping);

        Long   flashId   = (Long)   model.asMap().get("selectedAddressId");
        String flashText = (String) model.asMap().get("selectedAddressText");

        Addresses showAddr = null;
        if (flashId != null) {
            showAddr = addressRepo.findByIdAndCustomer_Id(flashId, customer.getId()).orElse(null);
            model.addAttribute("defaultAddressText", flashText);
        } else if (cs.getAddressId() != null) {
            showAddr = addressRepo.findByIdAndCustomer_Id(cs.getAddressId(), customer.getId()).orElse(null);
            if (showAddr != null) {
                model.addAttribute("defaultAddressText", buildAddrText(showAddr));
            }
        } else if (defaultAddr != null) {
            showAddr = defaultAddr;
            model.addAttribute("defaultAddressText", buildAddrText(defaultAddr));
        }

        if (showAddr != null) {
            cs.setAddressId(showAddr.getId());
            cs.setAddressText(buildAddrText(showAddr));
            cs.setRecipientName(customer.getName());
            cs.setRecipientPhone(
                    cs.getRecipientPhone() != null ? cs.getRecipientPhone() : customer.getPhone());
            model.addAttribute("addrCity",     showAddr.getCity());
            model.addAttribute("addrWard",     showAddr.getWard());
            model.addAttribute("addrDistrict", showAddr.getDistrict());
            model.addAttribute("addrStreet",   showAddr.getStreet());
            model.addAttribute("addrNote",     showAddr.getNote());
            model.addAttribute("addrIsDefault", Boolean.TRUE.equals(showAddr.getIsDefault()));
        } else {
            model.addAttribute("addrIsDefault", false);
        }

        model.addAttribute("recipientName",
                cs.getRecipientName() != null ? cs.getRecipientName() : customer.getName());
        model.addAttribute("recipientPhone",
                cs.getRecipientPhone() != null ? cs.getRecipientPhone() : customer.getPhone());

        Long effectiveAddressId =
                (flashId != null) ? flashId :
                        (cs.getAddressId() != null) ? cs.getAddressId() :
                                (defaultAddr != null) ? defaultAddr.getId() : null;
        model.addAttribute("effectiveAddressId", effectiveAddressId);

        if (cs.getAddressId() == null && effectiveAddressId != null) {
            cs.setAddressId(effectiveAddressId);
            cs.setAddressText(
                    (String) model.asMap().getOrDefault(
                            "defaultAddressText",
                            (showAddr != null ? buildAddrText(showAddr) : null)
                    )
            );
        }
        model.addAttribute("addressId", cs.getAddressId());
        model.addAttribute("voucherText", "Voucher Đã Được Chọn ! ");

        return "App/payment";
    }

    private static String buildAddrText(Addresses a) {
        if (a == null) return "";
        String street   = a.getStreet()   == null ? "" : a.getStreet();
        String ward     = a.getWard()     == null ? "" : a.getWard();
        String district = (a.getDistrict() == null || a.getDistrict().isBlank())
                ? "" : (", " + a.getDistrict());
        String city     = a.getCity()     == null ? "" : a.getCity();
        return street + ", " + ward + district + ", " + city;
    }

    @PostMapping("/payment/select-voucher")
    public String applyVoucher(@RequestParam(name = "freeShipVoucherId", required = false) String freeShipVoucherIdStr,
                               @RequestParam(name = "discountVoucherId", required = false) String discountVoucherIdStr,
                               @RequestParam(name = "voucherId", required = false) Long voucherId, // Legacy support
                               @RequestParam(name = "selectedIds", required = false) String selectedIds,
                               @ModelAttribute("checkout") CheckoutSession cs) {
        // Xử lý free ship voucher
        if (freeShipVoucherIdStr != null && !freeShipVoucherIdStr.trim().isEmpty()) {
            try {
                Long freeShipVoucherId = Long.parseLong(freeShipVoucherIdStr);
                cs.setFreeShipVoucherId(freeShipVoucherId);
            } catch (NumberFormatException e) {
                cs.setFreeShipVoucherId(null);
            }
        } else {
            cs.setFreeShipVoucherId(null);
        }

        // Xử lý discount voucher
        if (discountVoucherIdStr != null && !discountVoucherIdStr.trim().isEmpty()) {
            try {
                Long discountVoucherId = Long.parseLong(discountVoucherIdStr);
                cs.setDiscountVoucherId(discountVoucherId);
            } catch (NumberFormatException e) {
                cs.setDiscountVoucherId(null);
            }
        } else {
            cs.setDiscountVoucherId(null);
        }

        // Legacy support: nếu vẫn dùng voucherId cũ
        if (voucherId != null && cs.getFreeShipVoucherId() == null && cs.getDiscountVoucherId() == null) {
            cs.setVoucherId(voucherId);
        } else {
            cs.setVoucherId(null);
        }

        // Nếu có selectedIds từ request, cập nhật lại session
        if (selectedIds != null && !selectedIds.trim().isEmpty()) {
            try {
                java.util.Set<Long> selectedIdSet = new java.util.HashSet<>();
                String[] idArray = selectedIds.split(",");
                for (String idStr : idArray) {
                    try {
                        Long id = Long.parseLong(idStr.trim());
                        selectedIdSet.add(id);
                    } catch (NumberFormatException e) {
                        // Bỏ qua ID không hợp lệ
                    }
                }
                cs.setSelectedCartDetailIds(new java.util.ArrayList<>(selectedIdSet));
            } catch (Exception e) {
                // Nếu có lỗi parse, giữ nguyên session hiện tại
            }
        }

        // Giữ lại selectedIds khi redirect
        String redirectUrl = "/payment";
        if (cs != null && cs.getSelectedCartDetailIds() != null && !cs.getSelectedCartDetailIds().isEmpty()) {
            String selectedIdsStr = cs.getSelectedCartDetailIds().stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(","));
            redirectUrl += "?selectedIds=" + selectedIdsStr;
        }

        return "redirect:" + redirectUrl;
    }

    @PostMapping("/payment/clear-voucher")
    public String clearVoucher(@RequestParam(name = "voucherType", required = false) String voucherType,
                               @RequestParam(name = "selectedIds", required = false) String selectedIds,
                               @ModelAttribute("checkout") CheckoutSession cs) {
        if ("freeship".equals(voucherType)) {
            cs.setFreeShipVoucherId(null);
        } else if ("discount".equals(voucherType)) {
            cs.setDiscountVoucherId(null);
        } else {
            // Legacy: xóa tất cả voucher
            cs.setVoucherId(null);
            cs.setFreeShipVoucherId(null);
            cs.setDiscountVoucherId(null);
            cs.setDiscount(BigDecimal.ZERO);
        }

        // Nếu có selectedIds từ request, cập nhật lại session
        if (selectedIds != null && !selectedIds.trim().isEmpty()) {
            try {
                java.util.Set<Long> selectedIdSet = new java.util.HashSet<>();
                String[] idArray = selectedIds.split(",");
                for (String idStr : idArray) {
                    try {
                        Long id = Long.parseLong(idStr.trim());
                        selectedIdSet.add(id);
                    } catch (NumberFormatException e) {
                        // Bỏ qua ID không hợp lệ
                    }
                }
                cs.setSelectedCartDetailIds(new java.util.ArrayList<>(selectedIdSet));
            } catch (Exception e) {
                // Nếu có lỗi parse, giữ nguyên session hiện tại
            }
        }

        // Giữ lại selectedIds khi redirect
        String redirectUrl = "/payment";
        if (cs != null && cs.getSelectedCartDetailIds() != null && !cs.getSelectedCartDetailIds().isEmpty()) {
            String selectedIdsStr = cs.getSelectedCartDetailIds().stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(","));
            redirectUrl += "?selectedIds=" + selectedIdsStr;
        }

        return "redirect:" + redirectUrl;
    }

    @PostMapping("/payment/confirm")
    public String confirm(@AuthenticationPrincipal Object principal,
                          @ModelAttribute("checkout") CheckoutSession cs,
                          SessionStatus status) {
        status.setComplete();
        return "redirect:/order/success";
    }

    @PostMapping("/payment/select-address")
    public String selectAddress(@AuthenticationPrincipal Object principal,
                                @RequestParam("addressId") Long addressId,
                                @RequestParam(required = false) String selectedIds,
                                @ModelAttribute("checkout") CheckoutSession cs,
                                RedirectAttributes ra) {

        Users user = resolveUser(principal);
        var customer = customerService.getOrCreateFor(user);

        Long finalId = addressId != null ? addressId :
                addressRepo.findFirstByCustomer_IdAndIsDefaultTrue(customer.getId())
                        .map(Addresses::getId)
                        .orElse(null);

        if (finalId == null) {
            ra.addFlashAttribute("message", "Vui lòng chọn địa chỉ giao hàng.");
            return "redirect:/payment" + (selectedIds != null ? "?selectedIds=" + selectedIds : "");
        }

        var addr = addressRepo.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Địa chỉ không hợp lệ"));

        String text = addr.getStreet() + ", " + addr.getWard() + ", " + addr.getDistrict() + ", " + addr.getCity();

        cs.setAddressId(addr.getId());
        cs.setAddressText(text);

        ra.addFlashAttribute("selectedAddressId", addr.getId());
        ra.addFlashAttribute("selectedAddressText", text);

        return "redirect:/payment" + (selectedIds != null ? "?selectedIds=" + selectedIds : "");
    }

    @PostMapping("/payment/save-recipient-address")
    public String saveRecipientAndAddress(@AuthenticationPrincipal Object principal,
                                          @ModelAttribute("checkout") CheckoutSession cs,
                                          @RequestParam String recipientName,
                                          @RequestParam String phone,
                                          @RequestParam(required = false) Long addressId,
                                          @RequestParam String city,
                                          @RequestParam String ward,
                                          @RequestParam(required = false) String district,
                                          @RequestParam String street,
                                          @RequestParam(required = false) String note,
                                          @RequestParam(required = false, defaultValue = "false") boolean isDefault,
                                          RedirectAttributes ra) {

        Users user = resolveUser(principal);
        if (user == null) return "redirect:/auth/login";
        var customer = customerService.getOrCreateFor(user);

        customer.setName(recipientName);
        customer.setPhone(phone);
        customerRepo.save(customer);

        Addresses addr;
        if (addressId != null) {
            addr = addressRepo.findByIdAndCustomer_Id(addressId, customer.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Địa chỉ không hợp lệ"));
        } else {
            addr = new Addresses();
            addr.setCustomer(customer);
        }
        addr.setCustomer(customer);
        addr.setCity(city.trim());
        addr.setWard(ward.trim());
        addr.setDistrict(district == null ? "" : district.trim());
        addr.setStreet(street.trim());
        addr.setNote(note == null ? "" : note.trim());
        addr.setIsDefault(isDefault);

        if (addressRepo.countByCustomer_Id(customer.getId()) == 0) {
            isDefault = true;
        }
        addr.setIsDefault(isDefault);

        addr = addressRepo.save(addr);

        if (Boolean.TRUE.equals(isDefault)) {
            addressRepo.unsetDefaultForOthers(customer.getId(), addr.getId());
        }

        cs.setAddressId(addr.getId());
        cs.setAddressText(addr.getStreet() + ", " + addr.getWard() +
                (addr.getDistrict() == null || addr.getDistrict().isBlank() ? "" : ", " + addr.getDistrict()) +
                ", " + addr.getCity());
        cs.setRecipientName(recipientName.trim());
        cs.setRecipientPhone(phone.trim());

        ra.addFlashAttribute("message", "Đã lưu thông tin nhận hàng.");
        return "redirect:/payment";
    }

    private Users resolveUser(Object principal) {
        if (principal instanceof org.springframework.security.core.userdetails.UserDetails ud) {
            return userDao.findByEmail(ud.getUsername())
                    .orElseGet(() -> userDao.findByEmailOrPhone(ud.getUsername()).orElse(null));
        }
        if (principal instanceof org.springframework.security.oauth2.core.user.OAuth2User ou) {
            String email = ou.getAttribute("email");
            if (email != null) return userDao.findByEmail(email).orElse(null);
        }
        return null;
    }

    private BigDecimal calcShipping(BigDecimal subtotal) {
        return subtotal.compareTo(new BigDecimal("2000000")) >= 0
                ? BigDecimal.ZERO
                : new BigDecimal("30000");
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

    // Helper method để tính discounted price
    private BigDecimal getDiscountedPrice(Long productDetailId, BigDecimal basePrice) {
        try {
            String promoQuery =
                    "SELECT p.promotion_type, p.discount_value " +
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
                String type = (String) prow[0];
                BigDecimal value = (BigDecimal) prow[1];
                return computeDiscountedPrice(basePrice, type, value);
            }
        } catch (Exception e) {
            System.err.println("Error computing discounted price: " + e.getMessage());
        }
        return null;
    }

    // Helper to compute discounted price for percentage and fixed_amount
    private BigDecimal computeDiscountedPrice(BigDecimal basePrice, String type, BigDecimal value) {
        try {
            if (basePrice == null || type == null || value == null) return null;

            if ("percentage".equalsIgnoreCase(type)) {
                BigDecimal hundred = new BigDecimal("100");
                BigDecimal factor = hundred.subtract(value).max(BigDecimal.ZERO).divide(hundred, 2, RoundingMode.HALF_UP);
                return basePrice.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            }
            if ("fixed_amount".equalsIgnoreCase(type)) {
                // Với fixed_amount: phải đảm bảo giá sau giảm >= 100k
                BigDecimal minimumPrice = new BigDecimal("100000"); // 100k
                BigDecimal discountedPrice = basePrice.subtract(value);

                // Nếu giá sau giảm < 100k, không áp dụng khuyến mãi (return null)
                if (discountedPrice.compareTo(minimumPrice) < 0) {
                    System.out.println("⚠️ Không áp dụng khuyến mãi fixed_amount: Giá sản phẩm (" + basePrice +
                            ") - Giảm (" + value + ") = " + discountedPrice + " < " + minimumPrice);
                    return null; // Không áp dụng khuyến mãi
                }

                return discountedPrice.setScale(2, RoundingMode.HALF_UP);
            }
            return null; // buy_x_get_y or unknown
        } catch (Exception e) {
            return null;
        }
    }
}

