package com.example.datn_meta.Controller;

import com.example.datn_meta.Repository.UserDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class EmployeePosController {

    private final UserDao userDao;

    @GetMapping("/employee/point-of-sale")
    public String employeePos(Model model, Principal principal) {

        if (principal != null) {

            String login = principal.getName();  // email hoặc phone tùy hệ thống

            var userOpt = userDao.findByEmailOrPhone(login); // dùng hàm an toàn nhất
            if (userOpt.isPresent()) {
                var user = userOpt.get();
                model.addAttribute("fullName", user.getFullName());
            }
        }

        return "employee/pos";
    }
}
