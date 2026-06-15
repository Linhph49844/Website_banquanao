package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Contact;
import com.example.datn_meta.Repository.ContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class ContactService {
    private final ContactRepository repo;

    public Page<Contact> search(String q, Contact.ContactStatus status, Pageable pageable) {
        try {
            System.out.println("Searching contacts with q='" + q + "', status=" + status);
            
            // Thử findAll trước để kiểm tra
            long totalCount = repo.count();
            System.out.println("Total contacts in database: " + totalCount);
            
            // Nếu không có filter, dùng search với q=null và status=null để có sắp xếp đúng
            if ((q == null || q.trim().isEmpty()) && status == null) {
                System.out.println("No filters, using search with default sorting");
                Page<Contact> result = repo.search(null, null, pageable);
                System.out.println("Found " + result.getTotalElements() + " contacts using search");
                return result;
            }
            
            // Có filter, dùng search query
            Page<Contact> result = repo.search(q, status, pageable);
            System.out.println("Found " + result.getTotalElements() + " contacts using search");
            return result;
        } catch (InvalidDataAccessResourceUsageException e) {
            // Bảng Contact chưa tồn tại
            System.err.println("Contact table does not exist: " + e.getMessage());
            e.printStackTrace();
            return new PageImpl<>(new ArrayList<>(), pageable, 0);
        } catch (Exception e) {
            // Log lỗi để debug
            System.err.println("Error searching contacts: " + e.getMessage());
            System.err.println("Exception type: " + e.getClass().getName());
            e.printStackTrace();
            
            // Thử dùng findAll như fallback
            try {
                System.out.println("Trying findAll as fallback...");
                return repo.findAll(pageable);
            } catch (Exception e2) {
                System.err.println("Fallback findAll also failed: " + e2.getMessage());
                return new PageImpl<>(new ArrayList<>(), pageable, 0);
            }
        }
    }
    
    @Transactional
    public Contact save(Contact contact) {
        try {
            System.out.println("Attempting to save contact: " + contact.getSubject());
            System.out.println("Contact customer_id before save: " + (contact.getCustomer() != null ? contact.getCustomer().getId() : "NULL"));
            Contact saved = repo.save(contact);
            System.out.println("Contact saved successfully with ID: " + saved.getId());
            System.out.println("Contact customer_id after save: " + (saved.getCustomer() != null ? saved.getCustomer().getId() : "NULL"));
            return saved;
        } catch (InvalidDataAccessResourceUsageException e) {
            System.err.println("Database error - Contact table does not exist: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Bảng Contact chưa được tạo trong database. Vui lòng tạo bảng trước khi sử dụng tính năng này.");
        } catch (Exception e) {
            System.err.println("Error saving contact: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }

    public Contact get(Long id) {
        try {
            return repo.findById(id).orElseThrow(() -> new RuntimeException("Không tìm thấy phản hồi!"));
        } catch (InvalidDataAccessResourceUsageException e) {
            throw new RuntimeException("Bảng Contact chưa được tạo trong database.");
        }
    }

    public void updateStatus(Long id, Contact.ContactStatus status) {
        try {
            Contact c = get(id);
            c.setStatus(status);
            c.setUpdatedAt(java.time.LocalDateTime.now());
            repo.save(c);
        } catch (InvalidDataAccessResourceUsageException e) {
            throw new RuntimeException("Bảng Contact chưa được tạo trong database.");
        }
    }

    public void updateResponse(Long id, String response) {
        try {
            Contact c = get(id);
            c.setResponse(response);
            c.setStatus(Contact.ContactStatus.replied);
            c.setUpdatedAt(java.time.LocalDateTime.now());
            repo.save(c);
        } catch (InvalidDataAccessResourceUsageException e) {
            throw new RuntimeException("Bảng Contact chưa được tạo trong database.");
        }
    }

    public void delete(Long id) {
        try {
            repo.deleteById(id);
        } catch (InvalidDataAccessResourceUsageException e) {
            throw new RuntimeException("Bảng Contact chưa được tạo trong database.");
        }
    }


}

