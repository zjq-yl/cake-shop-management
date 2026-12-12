package com.meiduo.cakeshop.system;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

@Configuration
public class UploadResourceConfig implements WebMvcConfigurer {
    private final Path uploadDirectory;

    public UploadResourceConfig(Environment environment) {
        uploadDirectory = Path.of(environment.getProperty("app.upload-directory", "./uploads")).toAbsolutePath().normalize();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**").addResourceLocations(uploadDirectory.toUri().toString().replaceAll("/?$", "/"));
    }
}
