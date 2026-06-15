package com.example.datn_meta.dto;

import java.math.BigDecimal;
import java.util.List;

public class PosCheckoutRequest {
    private Long cashierId;                 // nhân viên tạo hóa đơn
    private Long customerId;                // nếu chọn khách hàng có sẵn
    private String newCustomerName;         // tạo khách vãng lai
    private String newCustomerPhone;
    private String newCustomerEmail;
    private String newCustomerAddress;
    
    private NewCustomer newCustomer;        // Object chứa thông tin khách hàng mới từ frontend

    private String recipientName;           // tên người nhận in trên hóa đơn
    private String recipientPhone;
    private String recipientEmail;
    private String recipientAddress;

    private boolean delivery;               // tích chọn giao hàng
    private Long voucherId;                 // voucher áp dụng (nếu có)
    private BigDecimal shippingFee;         // phí ship (0 nếu không giao)
    private BigDecimal amountReceived;      // khách đưa (để tính tiền thừa)
    private String paymentMethod;           // cash | bank_transfer | e_wallet | combination
    private String note;                    // ghi chú thêm trên hóa đơn
    private String draftId;                 // ID của draft nếu tạo từ draft
    private CombinationPayment combinationPayment; // Thông tin thanh toán kết hợp

    private List<Item> items;               // danh sách sản phẩm trong giỏ

    public Long getCashierId() {
        return cashierId;
    }

    public void setCashierId(Long cashierId) {
        this.cashierId = cashierId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getNewCustomerName() {
        return newCustomerName;
    }

    public void setNewCustomerName(String newCustomerName) {
        this.newCustomerName = newCustomerName;
    }

    public String getNewCustomerPhone() {
        return newCustomerPhone;
    }

    public void setNewCustomerPhone(String newCustomerPhone) {
        this.newCustomerPhone = newCustomerPhone;
    }

    public String getNewCustomerEmail() {
        return newCustomerEmail;
    }

    public void setNewCustomerEmail(String newCustomerEmail) {
        this.newCustomerEmail = newCustomerEmail;
    }

    public String getNewCustomerAddress() {
        return newCustomerAddress;
    }

    public void setNewCustomerAddress(String newCustomerAddress) {
        this.newCustomerAddress = newCustomerAddress;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public void setRecipientPhone(String recipientPhone) {
        this.recipientPhone = recipientPhone;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public void setRecipientEmail(String recipientEmail) {
        this.recipientEmail = recipientEmail;
    }

    public String getRecipientAddress() {
        return recipientAddress;
    }

    public void setRecipientAddress(String recipientAddress) {
        this.recipientAddress = recipientAddress;
    }

    public boolean isDelivery() {
        return delivery;
    }

    public void setDelivery(boolean delivery) {
        this.delivery = delivery;
    }

    public Long getVoucherId() {
        return voucherId;
    }

    public void setVoucherId(Long voucherId) {
        this.voucherId = voucherId;
    }

    public BigDecimal getShippingFee() {
        return shippingFee;
    }

    public void setShippingFee(BigDecimal shippingFee) {
        this.shippingFee = shippingFee;
    }

    public BigDecimal getAmountReceived() {
        return amountReceived;
    }

    public void setAmountReceived(BigDecimal amountReceived) {
        this.amountReceived = amountReceived;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getDraftId() {
        return draftId;
    }

    public void setDraftId(String draftId) {
        this.draftId = draftId;
    }

    public List<Item> getItems() {
        return items;
    }

    public void setItems(List<Item> items) {
        this.items = items;
    }

    /**
     * Alias giữ tương thích với đoạn mã cũ từng gọi nhầm getter là {@code getVoucherd()}.
     * Trả về cùng giá trị với {@link #getVoucherId()}.
     */
    public Long getVoucherd() {
        return getVoucherId();
    }

    public void setVoucherd(Long voucherId) {
        setVoucherId(voucherId);
    }
    
    public NewCustomer getNewCustomer() {
        return newCustomer;
    }
    
    public void setNewCustomer(NewCustomer newCustomer) {
        this.newCustomer = newCustomer;
    }
    
    public CombinationPayment getCombinationPayment() {
        return combinationPayment;
    }
    
    public void setCombinationPayment(CombinationPayment combinationPayment) {
        this.combinationPayment = combinationPayment;
    }
    
    public static class CombinationPayment {
        private BigDecimal cashAmount;
        private BigDecimal bankAmount;
        private BigDecimal qrAmount;  // Số tiền thanh toán bằng QR code
        
        public BigDecimal getCashAmount() {
            return cashAmount;
        }
        
        public void setCashAmount(BigDecimal cashAmount) {
            this.cashAmount = cashAmount;
        }
        
        public BigDecimal getBankAmount() {
            return bankAmount;
        }
        
        public void setBankAmount(BigDecimal bankAmount) {
            this.bankAmount = bankAmount;
        }
        
        public BigDecimal getQrAmount() {
            return qrAmount;
        }
        
        public void setQrAmount(BigDecimal qrAmount) {
            this.qrAmount = qrAmount;
        }
    }
    
    public static class NewCustomer {
        private String name;
        private String phone;
        private String email;
        private String address;
        
        public String getName() {
            return name;
        }
        
        public void setName(String name) {
            this.name = name;
        }
        
        public String getPhone() {
            return phone;
        }
        
        public void setPhone(String phone) {
            this.phone = phone;
        }
        
        public String getEmail() {
            return email;
        }
        
        public void setEmail(String email) {
            this.email = email;
        }
        
        public String getAddress() {
            return address;
        }
        
        public void setAddress(String address) {
            this.address = address;
        }
    }

    public static class Item {
        private Long productDetailId;       // id_products_detail
        private int quantity;               // số lượng mua
        private BigDecimal unitPrice;       // đơn giá tại thời điểm bán

        public Long getProductDetailId() {
            return productDetailId;
        }

        public void setProductDetailId(Long productDetailId) {
            this.productDetailId = productDetailId;
        }

        public int getQuantity() {
            return quantity;
        }

        public void setQuantity(int quantity) {
            this.quantity = quantity;
        }

        public BigDecimal getUnitPrice() {
            return unitPrice;
        }

        public void setUnitPrice(BigDecimal unitPrice) {
            this.unitPrice = unitPrice;
        }
    }

}