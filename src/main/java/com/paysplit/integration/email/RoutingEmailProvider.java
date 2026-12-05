package com.paysplit.integration.email;

import com.paysplit.integration.brevo.BrevoEmailAdapter;
import com.paysplit.integration.resend.ResendEmailAdapter;
import com.paysplit.notification.domain.EmailProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Primary
@Component
public class RoutingEmailProvider implements EmailProvider {

    private static final Logger LOG = LoggerFactory.getLogger(RoutingEmailProvider.class);

    private final BrevoEmailAdapter brevoEmailAdapter;
    private final ResendEmailAdapter resendEmailAdapter;

    public RoutingEmailProvider(
            BrevoEmailAdapter brevoEmailAdapter,
            ResendEmailAdapter resendEmailAdapter) {
        this.brevoEmailAdapter = brevoEmailAdapter;
        this.resendEmailAdapter = resendEmailAdapter;
    }

    @Override
    public void send(EmailMessage message) {
        if (brevoEmailAdapter.isConfigured()) {
            brevoEmailAdapter.send(message);
            return;
        }
        if (resendEmailAdapter.isConfigured()) {
            resendEmailAdapter.send(message);
            return;
        }
        String devCode = message.tags() != null ? message.tags().getOrDefault("devOtp", "") : "";
        LOG.info(
                "DEV_EMAIL_DISPATCH to={} subject='{}' devOtp={}",
                message.to(),
                message.subject(),
                devCode);
    }
}
