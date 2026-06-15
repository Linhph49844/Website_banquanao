-- Migration: Thêm các trường lưu thông tin khuyến mãi vào bảng Invoice_Detail
-- Mục đích: Giữ lịch sử khuyến mãi đã áp dụng cho hóa đơn, ngay cả khi khuyến mãi đã hết hạn

-- Kiểm tra và thêm cột promotion_id (FK to Promotion)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'promotion_id')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD promotion_id INT NULL;
END
GO

-- Kiểm tra và thêm cột promotion_type (loại khuyến mãi: percentage, fixed_amount, buy_x_get_y)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'promotion_type')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD promotion_type NVARCHAR(20) NULL;
END
GO

-- Kiểm tra và thêm cột promotion_discount_value (giá trị giảm giá)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'promotion_discount_value')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD promotion_discount_value DECIMAL(10,2) NULL;
END
GO

-- Kiểm tra và thêm cột promotion_description (mô tả khuyến mãi)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'promotion_description')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD promotion_description NVARCHAR(500) NULL;
END
GO

-- Kiểm tra và thêm cột original_price (giá gốc trước khi giảm)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'original_price')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD original_price DECIMAL(10,2) NULL;
END
GO

-- Kiểm tra và thêm cột discounted_price (giá sau khi giảm)
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'Invoice_Detail') AND name = 'discounted_price')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD discounted_price DECIMAL(10,2) NULL;
END
GO

-- Thêm foreign key constraint cho promotion_id (nếu chưa tồn tại)
IF NOT EXISTS (SELECT * FROM sys.foreign_keys WHERE name = 'FK_Invoice_Detail_Promotion')
BEGIN
    ALTER TABLE Invoice_Detail
    ADD CONSTRAINT FK_Invoice_Detail_Promotion
    FOREIGN KEY (promotion_id) REFERENCES Promotion(promotion_id);
END
GO

-- Thêm index cho promotion_id để tăng hiệu suất query (nếu chưa tồn tại)
IF NOT EXISTS (SELECT * FROM sys.indexes WHERE name = 'IX_Invoice_Detail_Promotion' AND object_id = OBJECT_ID(N'Invoice_Detail'))
BEGIN
    CREATE INDEX IX_Invoice_Detail_Promotion ON Invoice_Detail(promotion_id);
END
GO

