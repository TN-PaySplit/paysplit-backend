package com.paysplit.common.security;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.web.ApiException;
import com.paysplit.kyc.domain.VerificationStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class OnboardingGuardInterceptor implements HandlerInterceptor {

    private final ObjectProvider<UserRepository> userRepositoryProvider;
    private final ObjectProvider<SalaryAccountRepository> salaryAccountRepositoryProvider;

    public OnboardingGuardInterceptor(
            ObjectProvider<UserRepository> userRepositoryProvider,
            ObjectProvider<SalaryAccountRepository> salaryAccountRepositoryProvider) {
        this.userRepositoryProvider = userRepositoryProvider;
        this.salaryAccountRepositoryProvider = salaryAccountRepositoryProvider;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }

        boolean requiresKyc = method.hasMethodAnnotation(RequiresKycApproved.class)
                || method.getBeanType().isAnnotationPresent(RequiresKycApproved.class);
        boolean requiresSalaryAccount = method.hasMethodAnnotation(RequiresActiveSalaryAccount.class)
                || method.getBeanType().isAnnotationPresent(RequiresActiveSalaryAccount.class);

        if (!requiresKyc && !requiresSalaryAccount) {
            return true;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth) || jwtAuth.getName() == null) {
            return true;
        }

        UUID userId = UUID.fromString(jwtAuth.getName());

        if (requiresKyc) {
            UserRepository userRepository = userRepositoryProvider.getIfAvailable();
            if (userRepository == null) {
                return true;
            }
            UserEntity user = userRepository.findById(userId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.FORBIDDEN,
                            "KYC_NOT_APPROVED",
                            "Complete identity verification to access this feature"));
            if (user.getKycStatus() != VerificationStatus.APPROVED) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "KYC_NOT_APPROVED",
                        "Complete identity verification to access this feature");
            }
        }

        if (requiresSalaryAccount) {
            SalaryAccountRepository salaryAccountRepository =
                    salaryAccountRepositoryProvider.getIfAvailable();
            if (salaryAccountRepository != null
                    && !salaryAccountRepository.existsByUserIdAndStatus(
                            userId, SalaryAccountStatus.ACTIVE)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SALARY_ACCOUNT_NOT_ACTIVE",
                        "An active salary collection account is required");
            }
        }

        return true;
    }
}
