package com.example.datn_meta.view;

import org.springframework.stereotype.Component;
import com.example.datn_meta.Entity.Invoice;

@Component("enumView") // tên bean dùng trong Thymeleaf: @enumView
public class EnumViewHelper {

    public String css(Invoice.InvoiceStatus s) {
        if (s == null) return "bg-secondary";
        return switch (s) {
            case pending    -> "bg-warning text-dark";
            case user_confirm -> "bg-info text-white";
            case confirmed  -> "bg-primary text-white";
            case shipping   -> "bg-info text-dark";
            case delivered  -> "bg-success text-white";
            case cancelled  -> "bg-secondary text-white";
            case returned  -> "bg-danger text-white";
            case delivery_failed  -> "bg-danger text-white";
        };
    }

    public String vi(Invoice.InvoiceStatus s) {
        if (s == null) return "Không xác định";
        return switch (s) {
            case pending    -> "Đang chờ";
            case user_confirm -> "Xác nhận bởi người dùng";
            case confirmed  -> "Đã xác nhận";
            case shipping   -> "Đang vận chuyển";
            case delivered  -> "Đã giao";
            case cancelled  -> "Đã hủy";
            case returned  -> "Hoàn hàng";
            case delivery_failed  -> "Giao hàng thất bại";
        };
    }
}

