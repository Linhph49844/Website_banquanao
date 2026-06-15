package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Contact;
import com.example.datn_meta.Entity.ContactMessage;
import com.example.datn_meta.Repository.ContactMessageRepository;
import com.example.datn_meta.Repository.ContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ContactMessageService {
    private final ContactMessageRepository messageRepo;
    private final ContactRepository contactRepo;

    // Lấy tất cả tin nhắn của một contact
    public List<ContactMessage> getMessagesByContactId(Long contactId) {
        try {
            return messageRepo.findByContact_IdOrderByCreatedAtAsc(contactId);
        } catch (InvalidDataAccessResourceUsageException e) {
            System.err.println("ContactMessage table does not exist: " + e.getMessage());
            return new ArrayList<>();
        } catch (Exception e) {
            System.err.println("Error getting messages: " + e.getMessage());
            e.printStackTrace();
            return new ArrayList<>();
        }
    }

    // Gửi tin nhắn từ khách hàng
    @Transactional
    public ContactMessage sendCustomerMessage(Long contactId, String content) {
        try {
            Contact contact = contactRepo.findById(contactId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy liên hệ!"));
            
            ContactMessage message = ContactMessage.builder()
                    .contact(contact)
                    .type(ContactMessage.MessageType.customer)
                    .content(content)
                    .createdAt(LocalDateTime.now())
                    .build();
            
            // Cập nhật trạng thái contact về pending nếu đã được replied
            if (contact.getStatus() == Contact.ContactStatus.replied) {
                contact.setStatus(Contact.ContactStatus.pending);
            }
            // Luôn cập nhật updated_at khi khách hàng gửi tin nhắn mới để đưa lên đầu danh sách
            contact.setUpdatedAt(LocalDateTime.now());
            contactRepo.save(contact);
            
            return messageRepo.save(message);
        } catch (InvalidDataAccessResourceUsageException e) {
            System.err.println("ContactMessage table does not exist: " + e.getMessage());
            throw new RuntimeException("Bảng ContactMessage chưa được tạo trong database.");
        } catch (Exception e) {
            System.err.println("Error sending customer message: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }

    // Gửi tin nhắn từ admin
    @Transactional
    public ContactMessage sendAdminMessage(Long contactId, String content) {
        try {
            Contact contact = contactRepo.findById(contactId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy liên hệ!"));
            
            ContactMessage message = ContactMessage.builder()
                    .contact(contact)
                    .type(ContactMessage.MessageType.admin)
                    .content(content)
                    .createdAt(LocalDateTime.now())
                    .build();
            
            // Cập nhật trạng thái contact
            contact.setStatus(Contact.ContactStatus.replied);
            contact.setUpdatedAt(LocalDateTime.now());
            // Giữ response cũ để tương thích với code cũ
            contact.setResponse(content);
            contactRepo.save(contact);
            
            return messageRepo.save(message);
        } catch (InvalidDataAccessResourceUsageException e) {
            System.err.println("ContactMessage table does not exist: " + e.getMessage());
            throw new RuntimeException("Bảng ContactMessage chưa được tạo trong database.");
        } catch (Exception e) {
            System.err.println("Error sending admin message: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }
}

