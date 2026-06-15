package com.example.datn_meta.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.example.datn_meta.dto.RecentActivityDto;
import com.example.datn_meta.dto.StaffStatisticsDto;
import com.example.datn_meta.Entity.Order;
import com.example.datn_meta.Repository.OrderRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class StaffStatisticsService {

    private final OrderRepository orderRepository;

    // Mục tiêu mặc định
    private static final int MONTHLY_ORDERS_TARGET = 600;
    private static final double MONTHLY_REVENUE_TARGET = 100.0; // 100 triệu

    public StaffStatisticsDto getStaffStatistics(Long userId) {
        StaffStatisticsDto stats = new StaffStatisticsDto();

        try {
            // Lấy thời điểm hiện tại
            LocalDateTime now = LocalDateTime.now();
            LocalDate today = now.toLocalDate();
            LocalDateTime startOfDay = today.atStartOfDay();
            LocalDateTime endOfDay = today.atTime(LocalTime.MAX);

            // Lấy đầu và cuối tháng
            YearMonth currentMonth = YearMonth.now();
            LocalDateTime startOfMonth = currentMonth.atDay(1).atStartOfDay();
            LocalDateTime endOfMonth = currentMonth.atEndOfMonth().atTime(LocalTime.MAX);

            // ===== THỐNG KÊ HÔM NAY =====
            List<Order> todayOrders = orderRepository.findByCreatedAtBetween(startOfDay, endOfDay);
            
            stats.setTotalOrders(todayOrders.size());
            
            BigDecimal todayRevenue = todayOrders.stream()
                    .filter(o -> o.getTotalAmount() != null)
                    .map(Order::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            stats.setTotalRevenue(formatCurrency(todayRevenue));
            
            // Giờ làm việc (giả sử tính từ đơn đầu đến cuối)
            stats.setWorkingHours(calculateWorkingHours(todayOrders, startOfDay, now));

            // ===== THỐNG KÊ THÁNG NÀY =====
            List<Order> monthlyOrders = orderRepository.findByCreatedAtBetween(startOfMonth, endOfMonth);
            
            stats.setMonthlyOrders(monthlyOrders.size());
            
            BigDecimal monthRevenue = monthlyOrders.stream()
                    .filter(o -> o.getTotalAmount() != null)
                    .map(Order::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            stats.setMonthlyRevenue(formatCurrency(monthRevenue));

            // Khách hàng mới (đếm unique customer từ phone/email)
            long uniqueCustomers = monthlyOrders.stream()
                    .filter(o -> o.getPhone() != null || o.getEmail() != null)
                    .map(o -> o.getPhone() != null ? o.getPhone() : o.getEmail())
                    .distinct()
                    .count();
            stats.setNewCustomers((int) uniqueCustomers);

            // ===== MỤC TIÊU VÀ PROGRESS =====
            int ordersProgress = (int) Math.min(100,
                    (monthlyOrders.size() * 100.0 / MONTHLY_ORDERS_TARGET));
            stats.setOrdersProgress(ordersProgress);

            double revenueInMillions = monthRevenue.divide(
                    BigDecimal.valueOf(1_000_000), 2, BigDecimal.ROUND_HALF_UP
            ).doubleValue();

            int revenueProgress = (int) Math.min(100,
                    (revenueInMillions * 100.0 / MONTHLY_REVENUE_TARGET));
            stats.setRevenueProgress(revenueProgress);

            int customersProgress = (int) Math.min(100, uniqueCustomers);
            stats.setCustomersProgress(customersProgress);
        } catch (Exception e) {
            // Nếu có lỗi database (missing column created_at), trả về dữ liệu mẫu
            stats.setTotalOrders(0);
            stats.setTotalRevenue("0đ");
            stats.setWorkingHours("0h 0m");
            stats.setMonthlyOrders(0);
            stats.setMonthlyRevenue("0đ");
            stats.setNewCustomers(0);
            stats.setOrdersProgress(0);
            stats.setRevenueProgress(0);
            stats.setCustomersProgress(0);
        }

        // Đánh giá mặc định (có thể lấy từ bảng Review nếu có)
        stats.setRating(4.8);
        
        // Progress rating (rating * 20 để ra %)
        int ratingProgress = (int) (stats.getRating() * 20);
        stats.setRatingProgress(ratingProgress);

        return stats;
    }

    private String formatCurrency(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        
        // Chuyển sang triệu
        BigDecimal millions = amount.divide(BigDecimal.valueOf(1_000_000), 2, RoundingMode.HALF_UP);
        
        if (millions.compareTo(BigDecimal.ONE) < 0) {
            // Nhỏ hơn 1 triệu, hiển thị nghìn
            BigDecimal thousands = amount.divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP);
            return thousands.intValue() + "k";
        } else if (millions.compareTo(BigDecimal.valueOf(1000)) < 0) {
            // Từ 1 triệu đến dưới 1 tỷ, hiển thị triệu
            DecimalFormat df = new DecimalFormat("#,##0.#");
            return df.format(millions.doubleValue()) + " triệu";
        } else {
            // Từ 1 tỷ trở lên, hiển thị tỷ
            BigDecimal billions = millions.divide(BigDecimal.valueOf(1_000), 2, RoundingMode.HALF_UP);
            DecimalFormat df = new DecimalFormat("#,##0.##");
            return df.format(billions.doubleValue()) + " tỷ";
        }
    }

    private String calculateWorkingHours(List<Order> orders, LocalDateTime start, LocalDateTime end) {
        if (orders.isEmpty()) {
            return "0h";
        }

        // Tìm đơn hàng đầu tiên và cuối cùng
        LocalDateTime firstOrder = orders.stream()
                .map(Order::getCreatedAt)
                .min(LocalDateTime::compareTo)
                .orElse(start);

        LocalDateTime lastOrder = orders.stream()
                .map(Order::getCreatedAt)
                .max(LocalDateTime::compareTo)
                .orElse(end);

        // Tính khoảng thời gian
        long hours = java.time.Duration.between(firstOrder, lastOrder).toHours();
        long minutes = java.time.Duration.between(firstOrder, lastOrder).toMinutes() % 60;

        if (hours == 0 && minutes < 30) {
            return minutes + "m";
        } else if (minutes > 0) {
            return hours + "h " + minutes + "m";
        } else {
            return hours + "h";
        }
    }

    /**
     * Lấy danh sách hoạt động gần đây của nhân viên
     * @param userId ID của nhân viên
     * @param limit Số lượng hoạt động tối đa
     * @return Danh sách hoạt động gần đây
     */
    public List<RecentActivityDto> getRecentActivities(Long userId, int limit) {
        List<RecentActivityDto> activities = new ArrayList<>();
        
        // Lấy các đơn hàng gần đây (30 ngày gần nhất) của nhân viên này
        LocalDateTime thirtyDaysAgo = LocalDateTime.now().minusDays(30);
        LocalDateTime now = LocalDateTime.now();
        
        // Lọc theo userId để chỉ lấy đơn hàng của nhân viên hiện tại
        List<Order> recentOrders = orderRepository.findByUserIdAndCreatedAtBetween(userId, thirtyDaysAgo, now)
                .stream()
                .sorted(Comparator.comparing(Order::getCreatedAt).reversed())
                .limit(limit)
                .collect(Collectors.toList());
        
        for (Order order : recentOrders) {
            RecentActivityDto activity = new RecentActivityDto();
            
            String status = order.getStatus();
            if ("completed".equalsIgnoreCase(status) || "paid".equalsIgnoreCase(status) || "confirmed".equalsIgnoreCase(status)) {
                activity.setActivityType("order_completed");
                activity.setTitle("Hoàn thành đơn hàng " + order.getCode());
                activity.setBadgeText("Hoàn thành");
                activity.setBadgeClass("bg-success");
                activity.setMarkerClass("bg-success");
            } else if ("pending".equalsIgnoreCase(status)) {
                activity.setActivityType("order_created");
                activity.setTitle("Tạo đơn hàng mới " + order.getCode());
                activity.setBadgeText("Chờ xác nhận");
                activity.setBadgeClass("bg-warning");
                activity.setMarkerClass("bg-warning");
            } else if ("cancelled".equalsIgnoreCase(status)) {
                activity.setActivityType("order_cancelled");
                activity.setTitle("Hủy đơn hàng " + order.getCode());
                activity.setBadgeText("Đã hủy");
                activity.setBadgeClass("bg-danger");
                activity.setMarkerClass("bg-danger");
            } else {
                activity.setActivityType("order_processing");
                activity.setTitle("Xử lý đơn hàng " + order.getCode());
                activity.setBadgeText("Đang xử lý");
                activity.setBadgeClass("bg-info");
                activity.setMarkerClass("bg-info");
            }
            
            // Mô tả chi tiết
            String description = "Tổng tiền: " + formatCurrencyVND(order.getTotalAmount());
            if (order.getCustomerName() != null && !order.getCustomerName().isEmpty()) {
                description += " - Khách hàng: " + order.getCustomerName();
            }
            activity.setDescription(description);
            
            activity.setTimestamp(order.getCreatedAt());
            activity.setTimeAgo(getTimeAgo(order.getCreatedAt()));
            
            activities.add(activity);
        }
        
        return activities;
    }
    
    /**
     * Format tiền tệ đầy đủ VNĐ
     */
    private String formatCurrencyVND(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            return "0 VNĐ";
        }
        DecimalFormat df = new DecimalFormat("#,###");
        return df.format(amount) + " VNĐ";
    }
    
    /**
     * Tính thời gian tương đối (15 phút trước, 2 giờ trước, 3 ngày trước...)
     */
    private String getTimeAgo(LocalDateTime timestamp) {
        if (timestamp == null) {
            return "Không rõ";
        }
        
        LocalDateTime now = LocalDateTime.now();
        Duration duration = Duration.between(timestamp, now);
        
        long seconds = duration.getSeconds();
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;
        
        if (days > 0) {
            return days + " ngày trước";
        } else if (hours > 0) {
            return hours + " giờ trước";
        } else if (minutes > 0) {
            return minutes + " phút trước";
        } else {
            return "Vừa xong";
        }
    }
}
