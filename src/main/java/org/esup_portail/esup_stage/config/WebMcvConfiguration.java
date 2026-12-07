package org.esup_portail.esup_stage.config;

import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.esup_portail.esup_stage.controller.ApiController;
import org.esup_portail.esup_stage.controller.apipublic.ApiPublicController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMcvConfiguration implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // /theme.css est servi dynamiquement par ThemeCSSController (évite conflit
        // avec un resource handler pointant vers classpath:/static/theme.css).

        registry.addResourceHandler("/frontend/**")
                .addResourceLocations("classpath:/frontend/browser/");

        registry.addResourceHandler(
                        "/*.js",
                        "/*.js.map",
                        "/*.css",
                        "/*.css.map",
                        "/*.ico",
                        "/*.woff",
                        "/*.woff2",
                        "/*.ttf",
                        "/*.eot",
                        "/*.svg",
                        "/*.webmanifest",
                        "/assets/**",
                        "/media/**")
                .addResourceLocations("classpath:/frontend/browser/");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("redirect:/frontend/");
        registry.addViewController("/frontend").setViewName("forward:/frontend/index.html");
        registry.addViewController("/frontend/").setViewName("forward:/frontend/index.html");
        registry.addViewController("/maintenance").setViewName("forward:/frontend/index.html");
        registry.addViewController("/maintenance/").setViewName("forward:/frontend/index.html");
    }

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix("/api", HandlerTypePredicate.forAnnotation(ApiController.class));
        configurer.addPathPrefix(PublicSecurityConfiguration.PATH_FILTER + "/api", HandlerTypePredicate.forAnnotation(ApiPublicController.class));
    }

    @Bean
    public LayoutDialect layoutDialect() {
        return new LayoutDialect();
    }
}
