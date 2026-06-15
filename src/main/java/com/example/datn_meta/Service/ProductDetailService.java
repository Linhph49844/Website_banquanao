package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Repository.ProductDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
@Service
@RequiredArgsConstructor
public class ProductDetailService {

    private final ProductDetailRepository productDetailRepository;

    public List<ProductDetail> filterForEmployee(String keyword,
                                                 Long brandId,
                                                 Long categoryId,
                                                 Long typeId,
                                                 Integer status) {

        return productDetailRepository.filterEmployee(keyword, brandId, categoryId, typeId, status);
    }
}


