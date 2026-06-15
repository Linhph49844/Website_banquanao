// Sepay payment checker
class SepayPaymentChecker {
    constructor() {
        this.intervalId = null;
        this.modalInstance = null;
        this.isChecking = false;
        console.log('✅ SepayPaymentChecker initialized');
    }
    
    /**
     * Lưu modal instance để có thể đóng sau khi thanh toán thành công
     */
    setModalInstance(modalInstance) {
        this.modalInstance = modalInstance;
    }
    
    /**
     * Bắt đầu kiểm tra trạng thái thanh toán
     * @param {number} invoiceId - ID của hóa đơn
     * @param {number} intervalSeconds - Khoảng thời gian giữa các lần check (giây)
     */
    startChecking(invoiceId, intervalSeconds = 3) {
        if (this.isChecking) {
            console.warn('⚠️ Payment checker is already running');
            return;
        }
        
        this.isChecking = true;
        console.log(`🔄 Starting payment check for invoice ${invoiceId} every ${intervalSeconds}s`);
        
        // Check ngay lập tức
        this.checkPaymentStatus(invoiceId);
        
        // Sau đó check định kỳ
        this.intervalId = setInterval(() => {
            this.checkPaymentStatus(invoiceId);
        }, intervalSeconds * 1000);
    }
    
    /**
     * Dừng việc kiểm tra trạng thái thanh toán
     */
    stopChecking() {
        if (this.intervalId) {
            clearInterval(this.intervalId);
            this.intervalId = null;
            this.isChecking = false;
            console.log('🛑 Payment checking stopped');
        }
    }
    
    /**
     * Kiểm tra trạng thái thanh toán từ server
     */
    async checkPaymentStatus(invoiceId) {
        try {
            const response = await fetch(`/pos/api/payments/${invoiceId}/status`);
            
            if (!response.ok) {
                console.warn('⚠️ Failed to check payment status:', response.status);
                return;
            }
            
            const result = await response.json();
            console.log('📡 Payment status:', result);
            
            // Kiểm tra nếu đã thanh toán thành công
            // result.paid = true khi SepayService tìm thấy giao dịch match trong Sepay API
            // result.status = 'completed' khi payment đã được xác nhận
            if (result.paid === true || result.status === 'completed' || result.status === 'paid' || result.paymentStatus === 'completed') {
                console.log('✅ Payment confirmed!');
                this.onPaymentSuccess(invoiceId);
            }
        } catch (error) {
            console.error('❌ Error checking payment status:', error);
        }
    }
    
    /**
     * Xử lý khi thanh toán thành công
     */
    onPaymentSuccess(invoiceId) {
        console.log('🎉 Payment success detected for invoice:', invoiceId);
        
        // Dừng checking
        this.stopChecking();
        
        // Dispatch event TRƯỚC KHI đóng modal để pos.js set flag
        const event = new CustomEvent('sepay-payment-success', {
            detail: { invoiceId }
        });
        window.dispatchEvent(event); // Dispatch vào window thay vì document
        
        // Đợi một chút để event được xử lý trước khi đóng modal
        setTimeout(() => {
            // Đóng modal QR
            if (this.modalInstance) {
                this.modalInstance.hide();
            }
            
            // Hiển thị thông báo thành công
            if (typeof Toast !== 'undefined') {
                Toast.success('Thanh toán thành công!', 'Xác nhận thanh toán');
            }
            
            // Gọi hàm hiển thị popup nếu có
            if (typeof window.showPaymentSuccessPopup === 'function') {
                // Lấy invoice code từ state hoặc API
                this.fetchInvoiceCodeAndShowPopup(invoiceId);
            }
        }, 100);
    }
    
    /**
     * Lấy invoice code và hiển thị popup
     */
    async fetchInvoiceCodeAndShowPopup(invoiceId) {
        try {
            const response = await fetch(`/pos/api/payments/${invoiceId}`);
            if (response.ok) {
                const data = await response.json();
                const invoiceCode = data.invoiceCode || `HD${invoiceId}`;
                
                // Gọi hàm hiển thị popup từ pos.js
                if (typeof window.showPaymentSuccessPopup === 'function') {
                    window.showPaymentSuccessPopup(invoiceCode, 'bank_transfer');
                }
            }
        } catch (error) {
            console.error('Error fetching invoice code:', error);
        }
    }
}

// Initialize on DOM ready
console.log('Sepay checker initialized');

