package com.paysplit.common.config;

import com.paysplit.common.security.OnboardingGuardInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final ObjectProvider<OnboardingGuardInterceptor> guardInterceptorProvider;

    public WebMvcConfig(ObjectProvider<OnboardingGuardInterceptor> guardInterceptorProvider) {
        this.guardInterceptorProvider = guardInterceptorProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        OnboardingGuardInterceptor interceptor = guardInterceptorProvider.getIfAvailable();
        if (interceptor != null) {
            registry.addInterceptor(interceptor).addPathPatterns("/api/v1/**");
        }
    }
}
