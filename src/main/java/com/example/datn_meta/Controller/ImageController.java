package com.example.datn_meta.Controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Controller
public class ImageController {
    
    @Autowired
    private Environment environment;
    
    /**
     * Xử lý request ảnh và trả về placeholder nếu file không tồn tại
     */
    @GetMapping("/images/**")
    public ResponseEntity<?> getImage(HttpServletRequest request) {
        try {
            // Lấy đường dẫn từ request (bỏ phần /images/)
            String requestPath = request.getRequestURI().substring(request.getRequestURI().indexOf("/images/") + "/images/".length());
            
            // Lấy upload directory từ config
            String configured = environment.getProperty("app.upload.dir");
            String resolvedPath = null;
            
            if (configured == null || configured.isBlank()) {
                resolvedPath = "D:/DATN/Datn_clean/src/main/resources/static/images";
            } else {
                if (configured.startsWith("./")) {
                    String baseDir = System.getProperty("user.dir");
                    resolvedPath = baseDir + java.io.File.separator + configured.substring(2);
                } else if (!java.nio.file.Paths.get(configured).isAbsolute()) {
                    String baseDir = System.getProperty("user.dir");
                    resolvedPath = baseDir + java.io.File.separator + configured;
                } else {
                    resolvedPath = configured;
                }
                resolvedPath = java.nio.file.Paths.get(resolvedPath).normalize().toString();
            }
            
            // Xây dựng đường dẫn file
            Path uploadDir = Paths.get(resolvedPath);
            Path imagePath = uploadDir.resolve(requestPath);
            
            // Kiểm tra file có tồn tại không
            if (Files.exists(imagePath) && Files.isRegularFile(imagePath)) {
                Resource resource = new UrlResource(imagePath.toUri());
                if (resource.exists() && resource.isReadable()) {
                    // Xác định content type
                    String contentType = Files.probeContentType(imagePath);
                    if (contentType == null) {
                        String fileName = imagePath.getFileName().toString().toLowerCase();
                        if (fileName.endsWith(".png")) {
                            contentType = "image/png";
                        } else if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) {
                            contentType = "image/jpeg";
                        } else if (fileName.endsWith(".gif")) {
                            contentType = "image/gif";
                        } else if (fileName.endsWith(".webp")) {
                            contentType = "image/webp";
                        } else {
                            contentType = "application/octet-stream";
                        }
                    }
                    
                    return ResponseEntity.ok()
                            .contentType(MediaType.parseMediaType(contentType))
                            .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + imagePath.getFileName() + "\"")
                            .body(resource);
                }
            }
            
            // File không tồn tại - trả về placeholder SVG
            String placeholderSvg = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<svg width=\"400\" height=\"300\" xmlns=\"http://www.w3.org/2000/svg\">" +
                    "<rect width=\"400\" height=\"300\" fill=\"#f3f4f6\"/>" +
                    "<text x=\"50%\" y=\"50%\" font-family=\"Arial, sans-serif\" font-size=\"16\" fill=\"#9ca3af\" text-anchor=\"middle\" dy=\".3em\">Image not found</text>" +
                    "</svg>";
            
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("image/svg+xml"))
                    .body(placeholderSvg.getBytes());
                    
        } catch (Exception e) {
            // Lỗi - trả về placeholder
            String placeholderSvg = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<svg width=\"400\" height=\"300\" xmlns=\"http://www.w3.org/2000/svg\">" +
                    "<rect width=\"400\" height=\"300\" fill=\"#f3f4f6\"/>" +
                    "<text x=\"50%\" y=\"50%\" font-family=\"Arial, sans-serif\" font-size=\"16\" fill=\"#9ca3af\" text-anchor=\"middle\" dy=\".3em\">Image error</text>" +
                    "</svg>";
            
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("image/svg+xml"))
                    .body(placeholderSvg.getBytes());
        }
    }
}

