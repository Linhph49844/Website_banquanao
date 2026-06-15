package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Entity.Vouchers;
import com.example.datn_meta.Repository.InvoiceRepository;
import com.example.datn_meta.Repository.VoucherRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class VoucherService {

    @Autowired
    private VoucherRepository voucherRepository;
    
    @Autowired
    private InvoiceRepository invoiceRepository;

    // Lấy tất cả voucher
    public List<Vouchers> getAllVouchers() {
        return voucherRepository.findAll();
    }

    // Lấy voucher theo ID
    public Optional<Vouchers> getVoucherById(Long id) {
        return voucherRepository.findById(id);
    }

    // Lấy voucher theo code
    public Optional<Vouchers> getVoucherByCode(String code) {
        return voucherRepository.findByCode(code);
    }

    // Lấy voucher đang hoạt động
    public List<Vouchers> getActiveVouchers() {
        return voucherRepository.findActiveVouchers(LocalDate.now());
    }

    // Lấy voucher theo trạng thái
    public List<Vouchers> getVouchersByStatus(Vouchers.Status status) {
        return voucherRepository.findByStatus(status);
    }

    // Lấy voucher theo loại
    public List<Vouchers> getVouchersByType(Vouchers.VoucherType type) {
        return voucherRepository.findByType(type);
    }

    // Tìm kiếm voucher theo tên hoặc code
    public List<Vouchers> searchVouchers(String keyword) {
        return voucherRepository.findByNameOrCodeContaining(keyword);
    }

    // Tạo voucher mới
    public Vouchers createVoucher(Vouchers voucher) {
        // Validation
        validateVoucher(voucher);
        
        // Kiểm tra code trùng lặp
        if (voucherRepository.existsByCode(voucher.getCode())) {
            throw new IllegalArgumentException("Mã voucher đã tồn tại: " + voucher.getCode());
        }
        // Chuẩn hóa dữ liệu để phù hợp schema DB hiện tại (discount_value NOT NULL)
        if (voucher.getType() == Vouchers.VoucherType.freeship && voucher.getDiscountValue() == null) {
            voucher.setDiscountValue(BigDecimal.ZERO);
        }
        
        return voucherRepository.save(voucher);
    }

    // Cập nhật voucher
    public Vouchers updateVoucher(Long id, Vouchers voucher) {
        Vouchers existingVoucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));
        
        // Validation
        validateVoucher(voucher);
        
        // Kiểm tra code trùng lặp (trừ voucher hiện tại)
        Optional<Vouchers> existingByCode = voucherRepository.findByCode(voucher.getCode());
        if (existingByCode.isPresent() && !existingByCode.get().getId().equals(id)) {
            throw new IllegalArgumentException("Mã voucher đã tồn tại: " + voucher.getCode());
        }
        
        // Chuẩn hóa để phù hợp schema DB (discount_value NOT NULL)
        if (voucher.getType() == Vouchers.VoucherType.freeship && voucher.getDiscountValue() == null) {
            voucher.setDiscountValue(BigDecimal.ZERO);
        }
        
        // Cập nhật thông tin
        existingVoucher.setCode(voucher.getCode().trim());
        existingVoucher.setName(voucher.getName().trim());
        existingVoucher.setType(voucher.getType());
        existingVoucher.setDiscountValue(voucher.getDiscountValue());
        existingVoucher.setMinValue(voucher.getMinValue());
        existingVoucher.setMaxValue(voucher.getMaxValue());
        existingVoucher.setStartDate(voucher.getStartDate());
        existingVoucher.setEndDate(voucher.getEndDate());
        existingVoucher.setStatus(voucher.getStatus());
        existingVoucher.setDescription(voucher.getDescription());
        
        return voucherRepository.save(existingVoucher);
    }

    // Cập nhật trạng thái voucher (active | inactive | expired)
    public Vouchers updateStatus(Long id, Vouchers.Status status) {
        Vouchers existingVoucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));
        
        // Không cho phép chuyển từ expired về active/inactive
        if (existingVoucher.getStatus() == Vouchers.Status.expired && status != Vouchers.Status.expired) {
            throw new IllegalArgumentException("Voucher đã kết thúc, không thể thay đổi trạng thái!");
        }
        
        existingVoucher.setStatus(status);
        return voucherRepository.save(existingVoucher);
    }

    // Kết thúc sớm: chuyển về expired (không thể bật lại)
    public Vouchers endEarly(Long id) {
        Vouchers existingVoucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));
        
        // Chỉ cho phép kết thúc sớm nếu voucher đang active
        if (existingVoucher.getStatus() != Vouchers.Status.active) {
            throw new IllegalArgumentException("Chỉ có thể kết thúc sớm voucher đang hoạt động!");
        }
        
        existingVoucher.setStatus(Vouchers.Status.expired);
        return voucherRepository.save(existingVoucher);
    }

    // Xóa voucher
    public void deleteVoucher(Long id) {
        if (!voucherRepository.existsById(id)) {
            throw new IllegalArgumentException("Không tìm thấy voucher với ID: " + id);
        }
        voucherRepository.deleteById(id);
    }

    // Kiểm tra voucher code có tồn tại không
    public boolean isVoucherCodeAvailable(String code) {
        return !voucherRepository.existsByCode(code);
    }

    // Validation voucher
    private void validateVoucher(Vouchers voucher) {
        if (voucher.getCode() == null || voucher.getCode().trim().isEmpty()) {
            throw new IllegalArgumentException("Mã voucher không được để trống");
        }
        
        if (voucher.getName() == null || voucher.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Tên voucher không được để trống");
        }
        
        if (voucher.getType() == null) {
            throw new IllegalArgumentException("Loại voucher không được để trống");
        }
        
        // Validate discount depending on type
        if (voucher.getType() == Vouchers.VoucherType.freeship) {
            // For freeship, discountValue is not used; require maxValue as cap
            if (voucher.getMaxValue() == null || voucher.getMaxValue().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Mức freeship tối đa phải lớn hơn 0");
            }
        } else {
            if (voucher.getDiscountValue() == null || voucher.getDiscountValue().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Giá trị giảm phải lớn hơn 0");
            }
        }
        
        if (voucher.getStartDate() == null || voucher.getEndDate() == null) {
            throw new IllegalArgumentException("Ngày bắt đầu và kết thúc không được để trống");
        }
        
        if (voucher.getStartDate().isAfter(voucher.getEndDate())) {
            throw new IllegalArgumentException("Ngày bắt đầu không được sau ngày kết thúc");
        }
        
        // Validation cho loại voucher
        if (voucher.getType() == Vouchers.VoucherType.percentage) {
            if (voucher.getDiscountValue().compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Giảm giá theo phần trăm không được vượt quá 100%");
            }
        }
        
        // Validation cho giá trị tối thiểu và tối đa
        if (voucher.getMinValue() != null && voucher.getMinValue().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Giá trị đơn hàng tối thiểu không được âm");
        }
        
        if (voucher.getMaxValue() != null && voucher.getMaxValue().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Giá trị giảm tối đa không được âm");
        }

        // Validation: Với loại giảm tiền cố định, số tiền giảm không được lớn hơn giá trị đơn hàng tối thiểu
        if (voucher.getType() == Vouchers.VoucherType.fixed_amount) {
            if (voucher.getMinValue() != null && voucher.getDiscountValue() != null) {
                if (voucher.getDiscountValue().compareTo(voucher.getMinValue()) > 0) {
                    throw new IllegalArgumentException("Số tiền giảm không được lớn hơn giá trị đơn hàng tối thiểu");
                }
            }
        }

    }

    // Tính toán giá trị giảm thực tế
    public BigDecimal calculateDiscountAmount(Vouchers voucher, BigDecimal orderAmount) {
        if (voucher.getStatus() != Vouchers.Status.active) {
            return BigDecimal.ZERO;
        }
        
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(voucher.getStartDate()) || now.isAfter(voucher.getEndDate())) {
            return BigDecimal.ZERO;
        }
        
        // Kiểm tra giá trị đơn hàng tối thiểu
        if (voucher.getMinValue() != null && orderAmount.compareTo(voucher.getMinValue()) < 0) {
            return BigDecimal.ZERO;
        }
        
        BigDecimal discountAmount;
        if (voucher.getType() == Vouchers.VoucherType.freeship) {
            // Freeship: handled on shipping fee side; no discount on subtotal here
            return BigDecimal.ZERO;
        } else if (voucher.getType() == Vouchers.VoucherType.percentage) {
            discountAmount = orderAmount.multiply(voucher.getDiscountValue()).divide(new BigDecimal("100"));
        } else {
            discountAmount = voucher.getDiscountValue();
        }
        
        // Áp dụng giới hạn tối đa
        if (voucher.getMaxValue() != null && discountAmount.compareTo(voucher.getMaxValue()) > 0) {
            discountAmount = voucher.getMaxValue();
        }
        
        // Không được vượt quá giá trị đơn hàng
        if (discountAmount.compareTo(orderAmount) > 0) {
            discountAmount = orderAmount;
        }
        
        return discountAmount;
    }

    // Cập nhật trạng thái voucher dựa trên ngày hết hạn
    public void updateVoucherStatus() {
        List<Vouchers> allVouchers = voucherRepository.findAll();
        
        for (Vouchers voucher : allVouchers) {
            if (voucher.getStatus() == Vouchers.Status.active && LocalDateTime.now().isAfter(voucher.getEndDate())) {
                voucher.setStatus(Vouchers.Status.expired);
                voucherRepository.save(voucher);
            }
        }
    }

    /* ============ Methods từ DATN_META ============ */
    public Optional<Vouchers> get(Long id) {
        return voucherRepository.findById(id);
    }

    public List<Vouchers> listApplicable(BigDecimal subtotal, Users user) {
        List<Vouchers> all = voucherRepository.findAll();
        return all.stream()
                .filter(v -> isUsable(v, subtotal, user))
                .toList();
    }
    
    // Overload để tương thích với code cũ (không kiểm tra user đã dùng chưa)
    public List<Vouchers> listApplicable(BigDecimal subtotal) {
        return listApplicable(subtotal, null);
    }

    public boolean isUsable(Vouchers v, BigDecimal subtotal, Users user) {
        if (v == null) return false;
        if (v.getStatus() != Vouchers.Status.active) return false;
        
        LocalDateTime now = LocalDateTime.now();
        if (v.getStartDate() != null && now.isBefore(v.getStartDate())) return false;
        if (v.getEndDate() != null && now.isAfter(v.getEndDate())) return false;
        
        if (subtotal != null && v.getMinValue() != null && subtotal.compareTo(v.getMinValue()) < 0) {
            return false;
        }
        
        // Kiểm tra user đã sử dụng voucher này chưa (mỗi user chỉ dùng 1 lần)
        if (user != null && user.getUserId() != null) {
            if (invoiceRepository.existsByUserAndVoucher(user.getUserId(), v.getId())) {
                return false; // User đã sử dụng voucher này rồi
            }
        }
        
        return true;
    }
    
    // Overload để tương thích với code cũ (không kiểm tra user đã dùng chưa)
    public boolean isUsable(Vouchers v, BigDecimal subtotal) {
        return isUsable(v, subtotal, null);
    }

    public BigDecimal calcDiscount(Vouchers v, BigDecimal subtotal) {
        if (v == null || subtotal == null || subtotal.signum() <= 0) return BigDecimal.ZERO;
        
        BigDecimal discount = BigDecimal.ZERO;
        
        if (v.getType() == Vouchers.VoucherType.percentage) {
            if (v.getDiscountValue() != null) {
                discount = subtotal.multiply(v.getDiscountValue())
                        .divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
                
                if (v.getMaxValue() != null && discount.compareTo(v.getMaxValue()) > 0) {
                    discount = v.getMaxValue();
                }
            }
        } else if (v.getType() == Vouchers.VoucherType.fixed_amount) {
            discount = v.getDiscountValue() != null ? v.getDiscountValue() : BigDecimal.ZERO;
            if (v.getMaxValue() != null && discount.compareTo(v.getMaxValue()) > 0) {
                discount = v.getMaxValue();
            }
        }
        
        if (discount.signum() < 0) discount = BigDecimal.ZERO;
        if (discount.compareTo(subtotal) > 0) discount = subtotal;
        
        return discount;
    }
}