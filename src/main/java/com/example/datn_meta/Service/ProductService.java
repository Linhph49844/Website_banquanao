package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Color;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Entity.Products;
import com.example.datn_meta.Entity.Size;
import com.example.datn_meta.Repository.ColorRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Repository.ProductsRepository;
import com.example.datn_meta.Repository.SizeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@RequiredArgsConstructor
@Service
public class ProductService {
    private final ProductDetailRepository productDetailRepo;
    private final ProductsRepository productsRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    public ProductDetail getDetail(Long id) {
        return productDetailRepo.fetchById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy product_detail id=" + id));
    }
    public List<Products> getAllProducts() {
        return productsRepository.findAll();
    }

    public Products getById(Long id) {
        return productsRepository.findById(id).orElse(null);
    }

    public List<Products> findByFilters(String keyword, Long brandId, Long categoryId, String status) {
        return productsRepository.findAll().stream()
                .filter(p -> keyword == null || keyword.isEmpty()
                        || p.getName().toLowerCase().contains(keyword.toLowerCase()))
//                .filter(p -> brandId == null || (p.getBrand() != null && p.getBrand().getId().equals(brandId)))
//                .filter(p -> categoryId == null || (p.getCategory() != null && p.getCategory().getId().equals(categoryId)))
                .filter(p -> status == null || status.isEmpty() || p.getStatus().name().equalsIgnoreCase(status))
                .toList();

    }

    public List<Color> getAllColors() {
        return colorRepository.findAll();
    }


    public List<Size> getAllSizes() {
        return sizeRepository.findAll();
    }



}






