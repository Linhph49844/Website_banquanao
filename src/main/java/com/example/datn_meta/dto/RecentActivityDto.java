package com.example.datn_meta.dto;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecentActivityDto {
    private String activityType;      // "order_completed", "order_created", "login"
    private String title;              // Tiêu đề hoạt động
    private String description;        // Mô tả chi tiết
    private String badgeText;          // Text hiển thị trong badge
    private String badgeClass;         // CSS class cho badge (bg-success, bg-primary, etc.)
    private String markerClass;        // CSS class cho timeline marker
    private LocalDateTime timestamp;   // Thời gian hoạt động
    private String timeAgo;            // Thời gian tương đối (15 phút trước, 1 giờ trước...)
}
