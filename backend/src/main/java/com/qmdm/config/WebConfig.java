package com.qmdm.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    @Value("${qmdm.files.upload-dir:uploads}")
    private String uploadDir;

    /** «Любое обращение устройства = активность» (обновление {@code devices.last_seen}). */
    private final DeviceActivityInterceptor deviceActivityInterceptor;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/files/**")
                .addResourceLocations("file:" + uploadDir + "/");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Только контур устройств: у запросов панели переменной пути `number` нет.
        registry.addInterceptor(deviceActivityInterceptor)
                .addPathPatterns("/rest/**");
    }
}
