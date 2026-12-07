package com.example.policy.projector;
import org.springframework.context.annotation.Configuration; import org.springframework.web.servlet.config.annotation.ViewControllerRegistry; import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
@Configuration class SwaggerConfig implements WebMvcConfigurer {
 @Override public void addViewControllers(ViewControllerRegistry registry) {
  registry.addRedirectViewController("/swagger-ui", "/swagger-ui/index.html");
  registry.addRedirectViewController("/swagger-ui/", "/swagger-ui/index.html");
 }
}
