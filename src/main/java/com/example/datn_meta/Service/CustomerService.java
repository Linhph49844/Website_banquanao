package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.CustomerRepository;
import com.example.datn_meta.Repository.UserDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomerService {
    private final UserDao usersRepo;
    private final CustomerRepository customerRepo;

    public Customers getOrCreateFor(Users user) {
        return customerRepo.findByUser_UserId(user.getUserId())
                .orElseGet(() -> {
                    Customers c = new Customers();
                    c.setUser(user);
                    c.setCode("CUST" + System.currentTimeMillis());
                    c.setName(user.getFullName());
                    c.setEmail(user.getEmail());
                    c.setPhone(user.getPhoneNumber());
                    return customerRepo.save(c);
                });
    }
}
