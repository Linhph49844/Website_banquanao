package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Entity.Users;
import com.example.datn_meta.Repository.CustomerRepository;
import com.example.datn_meta.Repository.UserDao;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DaoUserDetailManager  implements UserDetailsService {
    private final UserDao userDao;
    private final CustomerRepository customerRepository;

    @Override
    @Transactional
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Users user = userDao.findByEmail(username)
                .or(() -> userDao.findByPhoneNumber(username))
                .orElseThrow(() -> new UsernameNotFoundException("user not found"));
        
        // Check if user is a customer (USER role) and verify status
        if (user.getRole() == Users.Role.USER) {
            // Check customer status
            var customerOpt = customerRepository.findByUser_UserId(user.getUserId());
            if (customerOpt.isPresent()) {
                Customers customer = customerOpt.get();
                if (customer.getStatus() == Customers.Status.inactive) {
                    throw new UsernameNotFoundException("Tài khoản đã bị vô hiệu hóa");
                }
            }
        }

        return org.springframework.security.core.userdetails.User
                .withUsername(username)
                .password(user.getPassword())
                .roles(user.getRole().name())  // chú ý role là Enum
                .build();
    }
}