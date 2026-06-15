package com.example.datn_meta.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

@Service
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    /**
     * Gửi email thông báo khi tạo nhân viên mới (HTML format)
     * @param toEmail Email người nhận
     * @param employeeName Tên nhân viên
     * @param email Email đăng nhập
     * @param password Mật khẩu đăng nhập
     */
    public void sendEmployeeCreationEmail(String toEmail, String employeeName, String email, String password) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(toEmail);
            helper.setSubject("🎉 Chào mừng bạn đến với Meta Shop - Tài khoản nhân viên mới");
            
            String htmlContent = buildEmployeeEmailTemplate(employeeName, email, password);
            helper.setText(htmlContent, true);
            
            mailSender.send(message);
            System.out.println("Email đã được gửi thành công đến: " + toEmail);
        } catch (MessagingException e) {
            System.err.println("Lỗi khi gửi email: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email nhân viên
     */
    private String buildEmployeeEmailTemplate(String employeeName, String email, String password) {
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 600px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .message { font-size: 16px; color: #555555; line-height: 1.6; margin-bottom: 30px; }" +
                "  .info-box { background-color: #f8f9fa; border-left: 4px solid #667eea; padding: 20px; margin: 25px 0; border-radius: 5px; }" +
                "  .info-row { margin: 15px 0; display: flex; align-items: center; }" +
                "  .info-label { font-weight: 600; color: #333333; min-width: 140px; font-size: 15px; }" +
                "  .info-value { color: #667eea; font-weight: 700; font-size: 16px; word-break: break-all; }" +
                "  .password-box { background-color: #fff3cd; border: 2px solid #ffc107; padding: 15px; border-radius: 8px; margin: 20px 0; text-align: center; }" +
                "  .password-text { font-size: 24px; font-weight: 700; color: #856404; letter-spacing: 2px; font-family: 'Courier New', monospace; }" +
                "  .warning { background-color: #fff3cd; border-left: 4px solid #ffc107; padding: 15px; margin: 25px 0; border-radius: 5px; }" +
                "  .warning-text { color: #856404; font-size: 14px; margin: 0; }" +
                "  .button-container { text-align: center; margin: 30px 0; }" +
                "  .button { display: inline-block; padding: 14px 35px; background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); color: #ffffff; text-decoration: none; border-radius: 25px; font-weight: 600; font-size: 16px; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <h1>🎉 Chào Mừng Đến Meta Shop</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào " + escapeHtml(employeeName) + ",</div>" +
                "    <div class='message'>" +
                "      Chúc mừng! Bạn đã được tạo tài khoản nhân viên tại <strong>Meta Shop</strong>. " +
                "Chúng tôi rất vui mừng được chào đón bạn vào đội ngũ của chúng tôi." +
                "    </div>" +
                "    <div class='info-box'>" +
                "      <div style='font-size: 18px; font-weight: 700; color: #667eea; margin-bottom: 20px; text-align: center;'>" +
                "        📋 Thông Tin Đăng Nhập" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <div class='info-label'>📧 Email đăng nhập:</div>" +
                "        <div class='info-value'>" + escapeHtml(email) + "</div>" +
                "      </div>" +
                "      <div class='password-box'>" +
                "        <div style='font-size: 14px; color: #856404; margin-bottom: 10px; font-weight: 600;'>Mật khẩu của bạn:</div>" +
                "        <div class='password-text'>" + escapeHtml(password) + "</div>" +
                "      </div>" +
                "    </div>" +
                "    <div class='warning'>" +
                "      <p class='warning-text'>" +
                "        <strong>⚠️ Lưu ý bảo mật:</strong> Vui lòng đăng nhập và đổi mật khẩu ngay sau khi nhận được email này để bảo mật tài khoản của bạn." +
                "      </p>" +
                "    </div>" +
                "    <div class='button-container'>" +
                "      <a href='http://localhost:8080/auth/login' class='button'>Đăng Nhập Ngay</a>" +
                "    </div>" +
                "    <div class='message' style='margin-top: 30px; font-size: 14px; color: #6c757d;'>" +
                "      Nếu bạn có bất kỳ câu hỏi nào, vui lòng liên hệ với bộ phận quản trị viên của chúng tôi." +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-brand'>Meta Shop</div>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-text'><strong>Đội ngũ Meta Shop</strong></div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      Email này được gửi tự động, vui lòng không trả lời email này." +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }

    /**
     * Gửi email thông báo khi tạo khách hàng mới (HTML format)
     * @param toEmail Email người nhận
     * @param customerName Tên khách hàng
     * @param email Email đăng nhập
     * @param password Mật khẩu đăng nhập
     */
    public void sendCustomerCreationEmail(String toEmail, String customerName, String email, String password) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(toEmail);
            helper.setSubject("🎉 Chào mừng bạn đến với Meta Shop - Tài khoản khách hàng mới");
            
            String htmlContent = buildCustomerEmailTemplate(customerName, email, password);
            helper.setText(htmlContent, true);
            
            mailSender.send(message);
            System.out.println("Email đã được gửi thành công đến: " + toEmail);
        } catch (MessagingException e) {
            System.err.println("Lỗi khi gửi email: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email khách hàng
     */
    private String buildCustomerEmailTemplate(String customerName, String email, String password) {
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 600px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .message { font-size: 16px; color: #555555; line-height: 1.6; margin-bottom: 30px; }" +
                "  .info-box { background-color: #f8f9fa; border-left: 4px solid #667eea; padding: 20px; margin: 25px 0; border-radius: 5px; }" +
                "  .info-row { margin: 15px 0; display: flex; align-items: center; }" +
                "  .info-label { font-weight: 600; color: #333333; min-width: 140px; font-size: 15px; }" +
                "  .info-value { color: #667eea; font-weight: 700; font-size: 16px; word-break: break-all; }" +
                "  .password-box { background-color: #fff3cd; border: 2px solid #ffc107; padding: 15px; border-radius: 8px; margin: 20px 0; text-align: center; }" +
                "  .password-text { font-size: 24px; font-weight: 700; color: #856404; letter-spacing: 2px; font-family: 'Courier New', monospace; }" +
                "  .warning { background-color: #fff3cd; border-left: 4px solid #ffc107; padding: 15px; margin: 25px 0; border-radius: 5px; }" +
                "  .warning-text { color: #856404; font-size: 14px; margin: 0; }" +
                "  .button-container { text-align: center; margin: 30px 0; }" +
                "  .button { display: inline-block; padding: 14px 35px; background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); color: #ffffff; text-decoration: none; border-radius: 25px; font-weight: 600; font-size: 16px; }" +
                "  .benefits { background-color: #e7f3ff; padding: 20px; border-radius: 8px; margin: 25px 0; }" +
                "  .benefits-title { font-size: 16px; font-weight: 700; color: #0066cc; margin-bottom: 15px; }" +
                "  .benefit-item { color: #333333; font-size: 14px; margin: 8px 0; padding-left: 25px; position: relative; }" +
                "  .benefit-item:before { content: '✓'; position: absolute; left: 0; color: #28a745; font-weight: 700; font-size: 16px; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <h1>🎉 Chào Mừng Đến Meta Shop</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào " + escapeHtml(customerName) + ",</div>" +
                "    <div class='message'>" +
                "      Chúc mừng! Bạn đã được tạo tài khoản khách hàng tại <strong>Meta Shop</strong>. " +
                "Chúng tôi rất vui mừng được chào đón bạn trở thành thành viên của cộng đồng Meta Shop." +
                "    </div>" +
                "    <div class='info-box'>" +
                "      <div style='font-size: 18px; font-weight: 700; color: #667eea; margin-bottom: 20px; text-align: center;'>" +
                "        📋 Thông Tin Đăng Nhập" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <div class='info-label'>📧 Email đăng nhập:</div>" +
                "        <div class='info-value'>" + escapeHtml(email) + "</div>" +
                "      </div>" +
                "      <div class='password-box'>" +
                "        <div style='font-size: 14px; color: #856404; margin-bottom: 10px; font-weight: 600;'>Mật khẩu của bạn:</div>" +
                "        <div class='password-text'>" + escapeHtml(password) + "</div>" +
                "      </div>" +
                "    </div>" +
                "    <div class='benefits'>" +
                "      <div class='benefits-title'>✨ Những điều bạn có thể làm:</div>" +
                "      <div class='benefit-item'>Mua sắm hàng ngàn sản phẩm chất lượng cao</div>" +
                "      <div class='benefit-item'>Nhận thông báo về các chương trình khuyến mãi đặc biệt</div>" +
                "      <div class='benefit-item'>Theo dõi đơn hàng và lịch sử mua sắm</div>" +
                "      <div class='benefit-item'>Tích lũy điểm thưởng và nhận voucher hấp dẫn</div>" +
                "    </div>" +
                "    <div class='warning'>" +
                "      <p class='warning-text'>" +
                "        <strong>⚠️ Lưu ý bảo mật:</strong> Vui lòng đăng nhập và đổi mật khẩu ngay sau khi nhận được email này để bảo mật tài khoản của bạn." +
                "      </p>" +
                "    </div>" +
                "    <div class='button-container'>" +
                "      <a href='http://localhost:8080/auth/login' class='button'>Đăng Nhập Ngay</a>" +
                "    </div>" +
                "    <div class='message' style='margin-top: 30px; font-size: 14px; color: #6c757d;'>" +
                "      Nếu bạn có bất kỳ câu hỏi nào, vui lòng liên hệ với bộ phận chăm sóc khách hàng của chúng tôi." +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-brand'>Meta Shop</div>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-text'><strong>Đội ngũ Meta Shop</strong></div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      Email này được gửi tự động, vui lòng không trả lời email này." +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }
    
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

    /**
     * Gửi mã OTP qua email (HTML format)
     * @param toEmail Email người nhận
     * @param otp Mã OTP
     * @param purpose Mục đích (đổi mật khẩu/quên mật khẩu)
     */
    public void sendOTPEmail(String toEmail, String otp, String purpose) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(toEmail);
            helper.setSubject("🔐 Mã xác thực OTP - Meta Shop");
            
            String htmlContent = buildOTPEmailTemplate(otp, purpose);
            helper.setText(htmlContent, true);
            
            mailSender.send(message);
            System.out.println("Email OTP đã được gửi thành công đến: " + toEmail);
        } catch (MessagingException e) {
            System.err.println("Lỗi khi gửi email OTP: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email OTP: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email OTP
     */
    private String buildOTPEmailTemplate(String otp, String purpose) {
        String purposeText = "đổi mật khẩu".equals(purpose) ? "đổi mật khẩu" : "khôi phục mật khẩu";
        
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 600px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .message { font-size: 16px; color: #555555; line-height: 1.6; margin-bottom: 30px; }" +
                "  .otp-box { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px; border-radius: 12px; margin: 30px 0; text-align: center; }" +
                "  .otp-label { color: #ffffff; font-size: 14px; margin-bottom: 15px; font-weight: 600; text-transform: uppercase; letter-spacing: 1px; }" +
                "  .otp-code { font-size: 42px; font-weight: 700; color: #ffffff; letter-spacing: 8px; font-family: 'Courier New', monospace; margin: 10px 0; }" +
                "  .warning { background-color: #fff3cd; border-left: 4px solid #ffc107; padding: 15px; margin: 25px 0; border-radius: 5px; }" +
                "  .warning-text { color: #856404; font-size: 14px; margin: 0; }" +
                "  .info-box { background-color: #e7f3ff; padding: 15px; border-radius: 8px; margin: 20px 0; }" +
                "  .info-text { color: #0066cc; font-size: 14px; margin: 0; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <h1>🔐 Mã Xác Thực OTP</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào,</div>" +
                "    <div class='message'>" +
                "      Bạn đã yêu cầu " + escapeHtml(purposeText) + " cho tài khoản Meta Shop của bạn. " +
                "Vui lòng sử dụng mã OTP bên dưới để xác thực yêu cầu của bạn." +
                "    </div>" +
                "    <div class='otp-box'>" +
                "      <div class='otp-label'>Mã OTP của bạn</div>" +
                "      <div class='otp-code'>" + escapeHtml(otp) + "</div>" +
                "    </div>" +
                "    <div class='warning'>" +
                "      <p class='warning-text'>" +
                "        <strong>⚠️ Lưu ý quan trọng:</strong><br>" +
                "        • Mã OTP có hiệu lực trong <strong>5 phút</strong><br>" +
                "        • Không chia sẻ mã OTP này với bất kỳ ai<br>" +
                "        • Nếu bạn không yêu cầu " + escapeHtml(purposeText) + ", vui lòng bỏ qua email này" +
                "      </p>" +
                "    </div>" +
                "    <div class='info-box'>" +
                "      <p class='info-text'>" +
                "        <strong>💡 Mẹo bảo mật:</strong> Meta Shop sẽ không bao giờ yêu cầu bạn cung cấp mật khẩu hoặc mã OTP qua email hoặc điện thoại." +
                "      </p>" +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-brand'>Meta Shop</div>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-text'><strong>Đội ngũ Meta Shop</strong></div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      Email này được gửi tự động, vui lòng không trả lời email này." +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }

    /**
     * Gửi email thông báo đăng ký mới cho admin
     * @param adminEmail Email admin
     * @param customerName Tên khách hàng
     * @param customerEmail Email khách hàng
     * @param registerTime Thời gian đăng ký
     */
    public void sendNewRegistrationNotification(String adminEmail, String customerName, String customerEmail, String registerTime) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(adminEmail);
            helper.setSubject("🔔 Thông báo: Khách hàng mới đăng ký - MetaShop");
            
            String htmlContent = buildNewRegistrationNotificationTemplate(customerName, customerEmail, registerTime);
            helper.setText(htmlContent, true);
            
            mailSender.send(message);
            System.out.println("Email thông báo đăng ký mới đã được gửi thành công đến: " + adminEmail);
        } catch (MessagingException e) {
            System.err.println("Lỗi khi gửi email thông báo đăng ký mới: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email thông báo đăng ký mới: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email thông báo đăng ký mới
     */
    private String buildNewRegistrationNotificationTemplate(String customerName, String customerEmail, String registerTime) {
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 600px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .message { font-size: 16px; color: #555555; line-height: 1.8; margin-bottom: 20px; }" +
                "  .info-section { margin: 25px 0; }" +
                "  .info-title { font-size: 16px; font-weight: 700; color: #333333; margin-bottom: 15px; }" +
                "  .info-item { font-size: 15px; color: #555555; line-height: 1.8; margin: 10px 0; }" +
                "  .info-label { font-weight: 600; color: #333333; }" +
                "  .info-value { color: #667eea; font-weight: 600; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; line-height: 1.6; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <h1>🔔 Thông Báo Đăng Ký Mới</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào Admin MetaShop,</div>" +
                "    <div class='message'>" +
                "      Một khách hàng mới vừa đăng ký tài khoản thành công trên hệ thống MetaShop." +
                "    </div>" +
                "    <div class='info-section'>" +
                "      <div class='info-title'>Dưới đây là thông tin chi tiết:</div>" +
                "      <div class='info-item'>" +
                "        <span class='info-label'>👤 Họ và tên:</span> " +
                "        <span class='info-value'>" + escapeHtml(customerName) + "</span>" +
                "      </div>" +
                "      <div class='info-item'>" +
                "        <span class='info-label'>📧 Email:</span> " +
                "        <span class='info-value'>" + escapeHtml(customerEmail) + "</span>" +
                "      </div>" +
                "      <div class='info-item'>" +
                "        <span class='info-label'>🕒 Thời gian đăng ký:</span> " +
                "        <span class='info-value'>" + escapeHtml(registerTime) + "</span>" +
                "      </div>" +
                "    </div>" +
                "    <div class='message' style='margin-top: 30px;'>" +
                "      Vui lòng kiểm tra và xác nhận thông tin nếu cần thiết trong trang quản trị." +
                "    </div>" +
                "    <div class='message'>" +
                "      Hệ thống sẽ tự động gửi email chào mừng đến khách hàng này." +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-brand'>MetaShop System</div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      meta.shop.official@gmail.com" +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }

    /**
     * Gửi email cảm ơn đến khách hàng khi đăng ký thành công
     * @param customerEmail Email khách hàng
     * @param customerName Tên khách hàng
     */
    public void sendThankYouEmail(String customerEmail, String customerName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(customerEmail);
            helper.setSubject("🎉 Cảm ơn bạn đã tin tưởng Meta Shop!");
            
            String htmlContent = buildThankYouEmailTemplate(customerName);
            helper.setText(htmlContent, true);
            
            mailSender.send(message);
            System.out.println("Email cảm ơn đã được gửi thành công đến: " + customerEmail);
        } catch (MessagingException e) {
            System.err.println("Lỗi khi gửi email cảm ơn: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email cảm ơn: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email cảm ơn
     */
    private String buildThankYouEmailTemplate(String customerName) {
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 600px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 20px; color: #333333; margin-bottom: 20px; font-weight: 700; text-align: center; }" +
                "  .message { font-size: 16px; color: #555555; line-height: 1.8; margin-bottom: 30px; text-align: center; }" +
                "  .thank-you-box { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px; border-radius: 12px; margin: 30px 0; text-align: center; }" +
                "  .thank-you-text { color: #ffffff; font-size: 24px; font-weight: 700; margin: 0; }" +
                "  .benefits { background-color: #e7f3ff; padding: 25px; border-radius: 8px; margin: 25px 0; }" +
                "  .benefits-title { font-size: 18px; font-weight: 700; color: #0066cc; margin-bottom: 20px; text-align: center; }" +
                "  .benefit-item { color: #333333; font-size: 15px; margin: 12px 0; padding-left: 30px; position: relative; line-height: 1.6; }" +
                "  .benefit-item:before { content: '✨'; position: absolute; left: 0; font-size: 18px; }" +
                "  .button-container { text-align: center; margin: 30px 0; }" +
                "  .button { display: inline-block; padding: 14px 35px; background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); color: #ffffff; text-decoration: none; border-radius: 25px; font-weight: 600; font-size: 16px; }" +
                "  .button:hover { opacity: 0.9; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <h1>🎉 Chào Mừng Đến Meta Shop</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào " + escapeHtml(customerName) + "!</div>" +
                "    <div class='message'>" +
                "      Cảm ơn bạn đã tin tưởng và đăng ký tài khoản tại <strong>Meta Shop</strong>!<br>" +
                "      Chúng tôi rất vui mừng được chào đón bạn trở thành thành viên của cộng đồng Meta Shop." +
                "    </div>" +
                "    <div class='thank-you-box'>" +
                "      <p class='thank-you-text'>🙏 Cảm Ơn Bạn Đã Tin Tưởng!</p>" +
                "    </div>" +
                "    <div class='benefits'>" +
                "      <div class='benefits-title'>🎁 Những Điều Đang Chờ Đón Bạn:</div>" +
                "      <div class='benefit-item'>Mua sắm hàng ngàn sản phẩm chất lượng cao với giá tốt nhất</div>" +
                "      <div class='benefit-item'>Nhận thông báo sớm nhất về các chương trình khuyến mãi đặc biệt</div>" +
                "      <div class='benefit-item'>Theo dõi đơn hàng và lịch sử mua sắm một cách dễ dàng</div>" +
                "      <div class='benefit-item'>Tích lũy điểm thưởng và nhận voucher hấp dẫn</div>" +
                "      <div class='benefit-item'>Được hỗ trợ tư vấn và chăm sóc khách hàng 24/7</div>" +
                "    </div>" +
                "    <div class='message' style='margin-top: 30px; font-size: 15px; color: #333333;'>" +
                "      Chúng tôi cam kết mang đến cho bạn những trải nghiệm mua sắm tuyệt vời nhất.<br>" +
                "      Hãy bắt đầu khám phá ngay hôm nay!" +
                "    </div>" +
                "    <div class='button-container'>" +
                "      <a href='http://localhost:8080' class='button'>Khám Phá Ngay</a>" +
                "    </div>" +
                "    <div class='message' style='margin-top: 30px; font-size: 14px; color: #6c757d;'>" +
                "      Nếu bạn có bất kỳ câu hỏi nào, đừng ngần ngại liên hệ với chúng tôi.<br>" +
                "      Đội ngũ chăm sóc khách hàng của chúng tôi luôn sẵn sàng hỗ trợ bạn!" +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-brand'>Meta Shop</div>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-text'><strong>Đội ngũ Meta Shop</strong></div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      Email này được gửi tự động, vui lòng không trả lời email này." +
                "    </div>" +
                "    <div class='footer-text' style='margin-top: 10px; font-size: 12px; color: #adb5bd;'>" +
                "      Hotline: 1900-xxxx | Email: meta.shop.official@gmail.com" +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }

    /**
     * Gửi email thông báo đơn hàng thành công cho shop
     * @param shopEmail Email shop
     * @param invoiceCode Mã hóa đơn
     * @param customerName Tên khách hàng
     * @param totalAmount Tổng tiền
     * @param paymentMethod Phương thức thanh toán
     * @param orderDate Ngày đặt hàng
     * @param items Danh sách sản phẩm (format: "Tên sản phẩm - Số lượng x Giá")
     */
    public void sendOrderSuccessNotification(String shopEmail, String invoiceCode, String customerName, 
                                             String totalAmount, String paymentMethod, String orderDate, 
                                             String items) {
        try {
            System.out.println("========================================");
            System.out.println("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG");
            System.out.println("========================================");
            System.out.println("📧 Đến: " + shopEmail);
            System.out.println("📧 Mã đơn: " + invoiceCode);
            System.out.println("📧 Khách hàng: " + customerName);
            System.out.println("📧 Tổng tiền: " + totalAmount);
            System.out.println("📧 Phương thức: " + paymentMethod);
            System.out.println("========================================");
            
            // Kiểm tra mailSender có null không
            if (mailSender == null) {
                System.err.println("❌ LỖI: mailSender là NULL! Không thể gửi email.");
                throw new IllegalStateException("JavaMailSender chưa được inject");
            }
            
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(shopEmail);
            String subject = "✅ Thông báo: Đơn hàng " + invoiceCode + " đã được thanh toán thành công";
            helper.setSubject(subject);
            
            String htmlContent = buildOrderSuccessNotificationTemplate(invoiceCode, customerName, totalAmount, 
                                                                       paymentMethod, orderDate, items);
            helper.setText(htmlContent, true);
            
            System.out.println("📧 Đang gửi email qua SMTP...");
            System.out.println("📧 SMTP Host: smtp.gmail.com");
            System.out.println("📧 SMTP Port: 587");
            System.out.println("📧 From: meta.shop.official@gmail.com");
            System.out.println("📧 To: " + shopEmail);
            System.out.println("📧 Subject: " + subject);
            
            // Gửi email
            mailSender.send(message);
            
            System.out.println("✅ ========================================");
            System.out.println("✅ EMAIL ĐÃ ĐƯỢC GỬI THÀNH CÔNG!");
            System.out.println("✅ Đến: " + shopEmail);
            System.out.println("✅ Mã đơn: " + invoiceCode);
            System.out.println("✅ Tiêu đề: " + subject);
            System.out.println("✅ ========================================");
        } catch (MessagingException e) {
            System.err.println("❌ ========================================");
            System.err.println("❌ LỖI KHI GỬI EMAIL THÔNG BÁO ĐƠN HÀNG:");
            System.err.println("❌ Email: " + shopEmail);
            System.err.println("❌ Mã đơn: " + invoiceCode);
            System.err.println("❌ Lỗi: " + e.getMessage());
            System.err.println("❌ Lỗi chi tiết: " + e.getClass().getName());
            if (e.getCause() != null) {
                System.err.println("❌ Nguyên nhân: " + e.getCause().getMessage());
            }
            e.printStackTrace();
            System.err.println("❌ ========================================");
            // Không throw exception để không làm gián đoạn quá trình thanh toán
        } catch (Exception e) {
            System.err.println("❌ ========================================");
            System.err.println("❌ LỖI KHÔNG XÁC ĐỊNH KHI GỬI EMAIL:");
            System.err.println("❌ Email: " + shopEmail);
            System.err.println("❌ Mã đơn: " + invoiceCode);
            System.err.println("❌ Lỗi: " + e.getMessage());
            System.err.println("❌ Lỗi chi tiết: " + e.getClass().getName());
            e.printStackTrace();
            System.err.println("❌ ========================================");
        }
    }
    
    /**
     * Gửi email thông báo đơn hàng mới cần xác nhận cho shop (pending payment)
     * @param shopEmail Email shop
     * @param invoiceCode Mã hóa đơn
     * @param customerName Tên khách hàng
     * @param totalAmount Tổng tiền
     * @param paymentMethod Phương thức thanh toán
     * @param orderDate Ngày đặt hàng
     * @param items Danh sách sản phẩm
     */
    public void sendOrderPendingNotification(String shopEmail, String invoiceCode, String customerName, 
                                             String totalAmount, String paymentMethod, String orderDate, 
                                             String items) {
        try {
            System.out.println("========================================");
            System.out.println("📧 BẮT ĐẦU GỬI EMAIL THÔNG BÁO ĐƠN HÀNG MỚI (CẦN XÁC NHẬN)");
            System.out.println("========================================");
            System.out.println("📧 Đến: " + shopEmail);
            System.out.println("📧 Mã đơn: " + invoiceCode);
            System.out.println("📧 Khách hàng: " + customerName);
            System.out.println("📧 Tổng tiền: " + totalAmount);
            System.out.println("📧 Phương thức: " + paymentMethod);
            System.out.println("========================================");
            
            if (mailSender == null) {
                System.err.println("❌ LỖI: mailSender là NULL! Không thể gửi email.");
                throw new IllegalStateException("JavaMailSender chưa được inject");
            }
            
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(shopEmail);
            String subject = "🔔 Thông báo: Đơn hàng " + invoiceCode + " đã được thanh toán thành công - Vui lòng xác nhận";
            helper.setSubject(subject);
            
            String htmlContent = buildOrderPendingNotificationTemplate(invoiceCode, customerName, totalAmount, 
                                                                       paymentMethod, orderDate, items);
            helper.setText(htmlContent, true);
            
            System.out.println("📧 Đang gửi email qua SMTP...");
            System.out.println("📧 To: " + shopEmail);
            System.out.println("📧 Subject: " + subject);
            
            mailSender.send(message);
            
            System.out.println("✅ ========================================");
            System.out.println("✅ EMAIL ĐÃ ĐƯỢC GỬI THÀNH CÔNG!");
            System.out.println("✅ Đến: " + shopEmail);
            System.out.println("✅ Mã đơn: " + invoiceCode);
            System.out.println("✅ ========================================");
        } catch (MessagingException e) {
            System.err.println("❌ ========================================");
            System.err.println("❌ LỖI KHI GỬI EMAIL THÔNG BÁO ĐƠN HÀNG MỚI:");
            System.err.println("❌ Email: " + shopEmail);
            System.err.println("❌ Mã đơn: " + invoiceCode);
            System.err.println("❌ Lỗi: " + e.getMessage());
            System.err.println("❌ Lỗi chi tiết: " + e.getClass().getName());
            if (e.getCause() != null) {
                System.err.println("❌ Cause: " + e.getCause().getMessage());
            }
            System.err.println("❌ ========================================");
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email: " + e.getMessage(), e);
        }
    }
    
    /**
     * Tạo HTML template cho email thông báo đơn hàng mới cần xác nhận
     */
    private String buildOrderPendingNotificationTemplate(String invoiceCode, String customerName, 
                                                         String totalAmount, String paymentMethod, 
                                                         String orderDate, String items) {
        String paymentMethodText = getPaymentMethodText(paymentMethod);
        
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 650px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #ffc107 0%, #ff9800 100%); padding: 35px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .header-icon { font-size: 48px; margin-bottom: 10px; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .pending-box { background: linear-gradient(135deg, #fff3cd 0%, #ffeaa7 100%); border-left: 5px solid #ffc107; padding: 20px; margin: 25px 0; border-radius: 8px; }" +
                "  .pending-text { color: #856404; font-size: 18px; font-weight: 700; margin: 0; text-align: center; }" +
                "  .info-section { margin: 30px 0; }" +
                "  .info-title { font-size: 18px; font-weight: 700; color: #333333; margin-bottom: 20px; padding-bottom: 10px; border-bottom: 2px solid #e9ecef; }" +
                "  .info-row { display: flex; justify-content: space-between; padding: 12px 0; border-bottom: 1px solid #f0f0f0; }" +
                "  .info-label { color: #6c757d; font-weight: 600; }" +
                "  .info-value { color: #333333; font-weight: 700; }" +
                "  .items-section { margin: 30px 0; }" +
                "  .item-row { padding: 15px; background-color: #f8f9fa; border-radius: 8px; margin-bottom: 10px; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .action-button { display: inline-block; padding: 12px 30px; background: linear-gradient(135deg, #ffc107 0%, #ff9800 100%); color: #ffffff; text-decoration: none; border-radius: 25px; font-weight: 600; margin-top: 20px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <div class='header-icon'>🔔</div>" +
                "    <h1>Đơn Hàng Mới Cần Xác Nhận</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào Admin Meta Shop,</div>" +
                "    <div class='pending-box'>" +
                "      <p class='pending-text'>⚠️ Có đơn hàng mới đã được thanh toán thành công - Vui lòng xác nhận đơn hàng!</p>" +
                "    </div>" +
                "    <div class='info-section'>" +
                "      <div class='info-title'>📋 Thông Tin Đơn Hàng</div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Mã đơn hàng:</span>" +
                "        <span class='info-value'>" + escapeHtml(invoiceCode) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Khách hàng:</span>" +
                "        <span class='info-value'>" + escapeHtml(customerName) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Tổng tiền:</span>" +
                "        <span class='info-value' style='color: #28a745; font-size: 18px;'>" + escapeHtml(totalAmount) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Phương thức thanh toán:</span>" +
                "        <span class='info-value'>" + escapeHtml(paymentMethodText) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Ngày đặt hàng:</span>" +
                "        <span class='info-value'>" + escapeHtml(orderDate) + "</span>" +
                "      </div>" +
                "    </div>" +
                "    <div class='items-section'>" +
                "      <div class='info-title'>🛍️ Chi Tiết Sản Phẩm</div>" +
                items +
                "    </div>" +
                "    <div style='text-align: center; margin-top: 30px;'>" +
                "      <p style='color: #856404; font-weight: 600;'>Vui lòng đăng nhập vào hệ thống để xác nhận đơn hàng này.</p>" +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div style='font-size: 16px; font-weight: 700; color: #333333; margin-bottom: 10px;'>Meta Shop</div>" +
                "    <div class='footer-text'>Cảm ơn bạn đã sử dụng dịch vụ của chúng tôi!</div>" +
                "    <div class='footer-text' style='margin-top: 10px; font-size: 12px; color: #adb5bd;'>" +
                "      Hotline: 1900-xxxx | Email: meta.shop.officia@gmail.com" +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }
    
    /**
     * Tạo HTML template cho email thông báo đơn hàng thành công
     */
    private String buildOrderSuccessNotificationTemplate(String invoiceCode, String customerName, 
                                                         String totalAmount, String paymentMethod, 
                                                         String orderDate, String items) {
        String paymentMethodText = getPaymentMethodText(paymentMethod);
        
        return "<!DOCTYPE html>" +
                "<html lang='vi'>" +
                "<head>" +
                "<meta charset='UTF-8'>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
                "<style>" +
                "  body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; margin: 0; padding: 0; background-color: #f4f4f4; }" +
                "  .email-container { max-width: 650px; margin: 0 auto; background-color: #ffffff; }" +
                "  .header { background: linear-gradient(135deg, #28a745 0%, #20c997 100%); padding: 35px 20px; text-align: center; }" +
                "  .header h1 { color: #ffffff; margin: 0; font-size: 28px; font-weight: 700; }" +
                "  .header-icon { font-size: 48px; margin-bottom: 10px; }" +
                "  .content { padding: 40px 30px; }" +
                "  .greeting { font-size: 18px; color: #333333; margin-bottom: 20px; font-weight: 600; }" +
                "  .success-box { background: linear-gradient(135deg, #d4edda 0%, #c3e6cb 100%); border-left: 5px solid #28a745; padding: 20px; margin: 25px 0; border-radius: 8px; }" +
                "  .success-text { color: #155724; font-size: 18px; font-weight: 700; margin: 0; text-align: center; }" +
                "  .info-section { margin: 30px 0; }" +
                "  .info-title { font-size: 18px; font-weight: 700; color: #333333; margin-bottom: 20px; padding-bottom: 10px; border-bottom: 2px solid #e9ecef; }" +
                "  .info-row { display: flex; justify-content: space-between; padding: 12px 0; border-bottom: 1px solid #f0f0f0; }" +
                "  .info-row:last-child { border-bottom: none; }" +
                "  .info-label { font-weight: 600; color: #555555; font-size: 15px; }" +
                "  .info-value { color: #28a745; font-weight: 700; font-size: 15px; text-align: right; }" +
                "  .items-box { background-color: #f8f9fa; padding: 20px; border-radius: 8px; margin: 25px 0; }" +
                "  .items-title { font-size: 16px; font-weight: 700; color: #333333; margin-bottom: 15px; }" +
                "  .item-row { padding: 10px 0; border-bottom: 1px solid #e9ecef; font-size: 14px; color: #555555; line-height: 1.6; }" +
                "  .item-row:last-child { border-bottom: none; }" +
                "  .total-box { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 25px; border-radius: 10px; margin: 30px 0; text-align: center; }" +
                "  .total-label { color: #ffffff; font-size: 16px; font-weight: 600; margin-bottom: 10px; }" +
                "  .total-amount { color: #ffffff; font-size: 32px; font-weight: 700; margin: 0; }" +
                "  .footer { background-color: #f8f9fa; padding: 25px 30px; text-align: center; border-top: 1px solid #e9ecef; }" +
                "  .footer-text { color: #6c757d; font-size: 14px; margin: 5px 0; }" +
                "  .footer-brand { color: #667eea; font-weight: 700; font-size: 18px; margin-bottom: 10px; }" +
                "</style>" +
                "</head>" +
                "<body>" +
                "<div class='email-container'>" +
                "  <div class='header'>" +
                "    <div class='header-icon'>✅</div>" +
                "    <h1>Đơn Hàng Đã Thanh Toán Thành Công</h1>" +
                "  </div>" +
                "  <div class='content'>" +
                "    <div class='greeting'>Xin chào Meta Shop,</div>" +
                "    <div class='success-box'>" +
                "      <p class='success-text'>🎉 Đơn hàng mới đã được thanh toán thành công!</p>" +
                "    </div>" +
                "    <div class='info-section'>" +
                "      <div class='info-title'>📋 Thông Tin Đơn Hàng</div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Mã đơn hàng:</span>" +
                "        <span class='info-value'>" + escapeHtml(invoiceCode) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Khách hàng:</span>" +
                "        <span class='info-value'>" + escapeHtml(customerName) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Phương thức thanh toán:</span>" +
                "        <span class='info-value'>" + escapeHtml(paymentMethodText) + "</span>" +
                "      </div>" +
                "      <div class='info-row'>" +
                "        <span class='info-label'>Thời gian:</span>" +
                "        <span class='info-value'>" + escapeHtml(orderDate) + "</span>" +
                "      </div>" +
                "    </div>" +
                "    <div class='items-box'>" +
                "      <div class='items-title'>🛍️ Chi Tiết Sản Phẩm</div>" +
                items +
                "    </div>" +
                "    <div class='total-box'>" +
                "      <div class='total-label'>Tổng Thanh Toán</div>" +
                "      <div class='total-amount'>" + escapeHtml(totalAmount) + "</div>" +
                "    </div>" +
                "    <div style='margin-top: 30px; padding: 20px; background-color: #e7f3ff; border-radius: 8px;'>" +
                "      <p style='margin: 0; color: #0066cc; font-size: 14px; line-height: 1.6;'>" +
                "        <strong>💡 Lưu ý:</strong> Vui lòng kiểm tra và xử lý đơn hàng trong hệ thống quản trị. " +
                "Đơn hàng đã được tự động cập nhật trạng thái và trừ kho hàng." +
                "      </p>" +
                "    </div>" +
                "  </div>" +
                "  <div class='footer'>" +
                "    <div class='footer-brand'>Meta Shop</div>" +
                "    <div class='footer-text'>Trân trọng,</div>" +
                "    <div class='footer-text'><strong>Hệ thống Meta Shop</strong></div>" +
                "    <div class='footer-text' style='margin-top: 15px; font-size: 12px; color: #adb5bd;'>" +
                "      Email này được gửi tự động từ hệ thống bán hàng tại quầy." +
                "    </div>" +
                "  </div>" +
                "</div>" +
                "</body>" +
                "</html>";
    }
    
    /**
     * Chuyển đổi payment method code sang text tiếng Việt
     */
    private String getPaymentMethodText(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.trim().isEmpty()) {
            return "❓ Chưa xác định";
        }
        String method = paymentMethod.toLowerCase().trim();
        return switch (method) {
            case "cash" -> "💰 Tiền mặt";
            case "bank_transfer" -> "🏦 Chuyển khoản ngân hàng";
            case "credit_card" -> "💳 Thẻ tín dụng";
            case "e_wallet" -> "📱 Ví điện tử (VNPay)";
            default -> {
                // Nếu không khớp, thử format lại
                String formatted = method.replace("_", " ");
                formatted = formatted.substring(0, 1).toUpperCase() + formatted.substring(1);
                yield "💳 " + formatted;
            }
        };
    }

    /**
     * Gửi email đơn giản
     * @param toEmail Email người nhận
     * @param subject Tiêu đề email
     * @param body Nội dung email
     */
    public void sendSimpleEmail(String toEmail, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            System.out.println("Email đã được gửi thành công đến: " + toEmail);
        } catch (Exception e) {
            System.err.println("Lỗi khi gửi email: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Không thể gửi email: " + e.getMessage(), e);
        }
    }
}

