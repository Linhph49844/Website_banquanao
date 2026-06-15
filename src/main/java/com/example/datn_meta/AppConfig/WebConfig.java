package com.example.datn_meta.AppConfig;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    
    @Autowired
    private Environment environment;
    
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Get upload directory from environment (same as AdminController uses)
        String configured = environment.getProperty("app.upload.dir");
        
        // Resolve path using EXACT SAME logic as AdminController
        String resolvedPath = null;
        if (configured == null || configured.isBlank()) {
            // Use absolute path as fallback (SAME as AdminController)
            resolvedPath = "D:/DATN/Datn_clean/src/main/resources/static/images";
            System.out.println("WebConfig: Using fallback path: " + resolvedPath);
        } else {
            // Handle relative path
            String originalConfig = configured;
            if (configured.startsWith("./")) {
                String baseDir = System.getProperty("user.dir");
                resolvedPath = baseDir + java.io.File.separator + configured.substring(2);
                System.out.println("WebConfig: Resolved relative path (./): " + originalConfig + " -> " + resolvedPath);
            } else if (!java.nio.file.Paths.get(configured).isAbsolute()) {
                // If relative path without ./, prepend user.dir
                String baseDir = System.getProperty("user.dir");
                resolvedPath = baseDir + java.io.File.separator + configured;
                System.out.println("WebConfig: Resolved relative path: " + originalConfig + " -> " + resolvedPath);
            } else {
                resolvedPath = configured;
                System.out.println("WebConfig: Using absolute path: " + resolvedPath);
            }
            // Normalize path (handle .. and .)
            String beforeNormalize = resolvedPath;
            resolvedPath = java.nio.file.Paths.get(resolvedPath).normalize().toString();
            System.out.println("WebConfig: Normalized path: " + beforeNormalize + " -> " + resolvedPath);
        }
        
        boolean filesystemServed = false;
        System.out.println("=== WEB CONFIG DEBUG ===");
        System.out.println("User.dir: " + System.getProperty("user.dir"));
        System.out.println("Config app.upload.dir: " + configured);
        System.out.println("Resolved path: " + resolvedPath);
        
        // IMPORTANT: Use ONLY the resolved path from config (same as AdminController)
        if (resolvedPath != null) {
            try {
                java.nio.file.Path uploadPath = java.nio.file.Paths.get(resolvedPath);
                System.out.println("WebConfig: Checking resolved path: " + resolvedPath);
                System.out.println("WebConfig: Absolute path: " + uploadPath.toAbsolutePath());
                System.out.println("WebConfig: Exists: " + java.nio.file.Files.exists(uploadPath));
                
                if (java.nio.file.Files.exists(uploadPath)) {
                    System.out.println("WebConfig: Is directory: " + java.nio.file.Files.isDirectory(uploadPath));
                    if (java.nio.file.Files.isDirectory(uploadPath)) {
                        try {
                            long fileCount = java.nio.file.Files.list(uploadPath).count();
                            System.out.println("WebConfig: Files in directory: " + fileCount);
                        } catch (Exception e) {
                            System.out.println("WebConfig: Could not count files: " + e.getMessage());
                        }
                    }
                }
                
                // Create directory if it doesn't exist (same as AdminController does)
                if (!java.nio.file.Files.exists(uploadPath)) {
                    try {
                        java.nio.file.Files.createDirectories(uploadPath);
                        System.out.println("WebConfig: Created directory: " + uploadPath.toAbsolutePath());
                    } catch (Exception e) {
                        System.out.println("WebConfig: Failed to create directory: " + e.getMessage());
                    }
                }
                
                if (java.nio.file.Files.exists(uploadPath) && java.nio.file.Files.isDirectory(uploadPath)) {
                    // Test if we can access it
                    try {
                        // Test if we can list files in the directory
                        java.nio.file.Files.list(uploadPath).limit(1).forEach(p -> {});
                        
                        String fileUrl = uploadPath.toAbsolutePath().toString();
                        // Fix path separator for Windows - Spring requires forward slashes for file: protocol
                        fileUrl = fileUrl.replace("\\", "/");
                        
                        // CRITICAL: On Windows with file: protocol, Spring Boot accepts:
                        // - file:C:/path/ (no leading slash after file:)
                        // - file:/C:/path/ (with leading slash after file:)
                        // Both formats work, but we'll use the simpler format without leading slash
                        // The fileUrl should already be in format like "C:/path" or "D:/path"
                        
                        // Register resource handler - this MUST be the same path as AdminController uses
                        // Format: file:C:/path/to/dir/ or file:D:/path/to/dir/
                        registry.addResourceHandler("/images/**")
                            .addResourceLocations("file:" + fileUrl + "/");
                        System.out.println("✓✓✓✓✓ WEB CONFIG: SERVING IMAGES FROM: " + fileUrl);
                        System.out.println("✓✓✓✓✓ WEB CONFIG: Resource handler: /images/** -> file:" + fileUrl + "/");
                        filesystemServed = true;
                        
                        // Test file access - list sample files to verify
                        try {
                            java.util.List<String> sampleFiles = new java.util.ArrayList<>();
                            java.nio.file.Files.list(uploadPath)
                                .filter(p -> java.nio.file.Files.isRegularFile(p))
                                .limit(5)
                                .forEach(p -> sampleFiles.add(p.getFileName().toString()));
                            if (!sampleFiles.isEmpty()) {
                                System.out.println("✓✓✓✓✓ WEB CONFIG: Sample files found:");
                                for (String fileName : sampleFiles) {
                                    System.out.println("  - " + fileName + " -> accessible at: /images/" + fileName);
                                }
                            } else {
                                System.out.println("⚠⚠⚠ WEB CONFIG: Directory exists but is empty");
                            }
                        } catch (Exception e) {
                            System.out.println("⚠⚠⚠ WEB CONFIG: Could not list sample files: " + e.getMessage());
                        }
                    } catch (Exception e) {
                        System.out.println("✗✗✗ WEB CONFIG: Directory exists but cannot be accessed: " + e.getMessage());
                        e.printStackTrace();
                    }
                } else {
                    System.out.println("✗✗✗ WEB CONFIG: Path does not exist or is not a directory: " + uploadPath.toAbsolutePath());
                }
            } catch (Exception e) {
                System.out.println("✗✗✗ WEB CONFIG: Failed to process resolved path: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.out.println("⚠⚠⚠ WEB CONFIG: No resolved path - will use classpath fallback");
        }
        System.out.println("=== END WEB CONFIG DEBUG ===");
        
        // Only serve from classpath if filesystem wasn't served (for JAR deployment)
        if (!filesystemServed) {
            registry.addResourceHandler("/images/**")
                .addResourceLocations("classpath:/static/images/");
            System.out.println("✓ Serving images from classpath (JAR)");
        }
        
        System.out.println("Static resource handler configured for /images/**");
    }
    
    // Đảm bảo Thymeleaf Security dialect được đăng ký
    @Bean
    public SpringSecurityDialect springSecurityDialect() {
        return new SpringSecurityDialect();
    }
} 