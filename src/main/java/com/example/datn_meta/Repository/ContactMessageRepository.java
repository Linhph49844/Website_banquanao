package com.example.datn_meta.Repository;

import com.example.datn_meta.Entity.ContactMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
    // Lấy tất cả tin nhắn của một contact, sắp xếp theo thời gian
    List<ContactMessage> findByContact_IdOrderByCreatedAtAsc(Long contactId);
    
    // Đếm số tin nhắn chưa đọc của admin (tin nhắn từ customer chưa có phản hồi)
    @Query("SELECT COUNT(DISTINCT cm.contact.id) FROM ContactMessage cm WHERE cm.type = 'customer' AND cm.contact.id NOT IN (SELECT cm2.contact.id FROM ContactMessage cm2 WHERE cm2.type = 'admin' AND cm2.createdAt > cm.createdAt)")
    Long countUnreadContacts();
}




