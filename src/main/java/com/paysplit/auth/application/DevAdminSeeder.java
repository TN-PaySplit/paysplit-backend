package com.paysplit.auth.application;

import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paysplit.seed-admin.enabled", havingValue = "true")
public class DevAdminSeeder implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DevAdminSeeder.class);

    private final SeedAdminProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DevAdminSeeder(
            SeedAdminProperties properties,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.email() == null
                || properties.email().isBlank()
                || properties.password() == null
                || properties.password().isBlank()) {
            return;
        }
        String normalizedEmail = properties.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return;
        }
        UserEntity admin = new UserEntity(
                normalizedEmail,
                passwordEncoder.encode(properties.password()),
                properties.firstName(),
                properties.lastName(),
                UserRole.ADMIN,
                true);
        userRepository.save(admin);
        LOG.info("Seeded local development admin account email={}", normalizedEmail);
    }
}
