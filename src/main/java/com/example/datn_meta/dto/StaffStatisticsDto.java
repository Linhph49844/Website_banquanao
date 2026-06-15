package com.example.datn_meta.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class StaffStatisticsDto {
    // Thống kê hôm nay
    private Integer totalOrders;           // Tổng đơn hàng hôm nay
    private String totalRevenue;           // Doanh thu hôm nay (formatted)
    private String workingHours;           // Giờ làm việc hôm nay
    
    // Thống kê tháng này
    private Integer monthlyOrders;         // Tổng đơn hàng tháng
    private String monthlyRevenue;         // Doanh thu tháng (formatted)
    private Integer newCustomers;          // Khách hàng mới tháng này
    private Double rating;                 // Đánh giá trung bình
    
    // Progress (phần trăm hoàn thành mục tiêu)
    private Integer ordersProgress;        // % hoàn thành mục tiêu đơn hàng
    private Integer revenueProgress;       // % hoàn thành mục tiêu doanh thu
    private Integer customersProgress;     // % hoàn thành mục tiêu khách hàng
    private Integer ratingProgress;        // % đánh giá (rating * 20)
}
