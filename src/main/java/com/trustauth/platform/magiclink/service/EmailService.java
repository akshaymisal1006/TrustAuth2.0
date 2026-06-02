package com.trustauth.platform.magiclink.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

@Service
@Slf4j
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    @Value("${trustauth.magic-link.from-address}")
    private String fromAddress;

    @Async("authEventExecutor")
    public void sendMagicLink(String to, String username, String magicUrl, long ttlMinutes) {
        try {
            Context ctx = new Context();
            ctx.setVariable("username", username);
            ctx.setVariable("magicUrl", magicUrl);
            ctx.setVariable("ttlMinutes", ttlMinutes);

            String html = templateEngine.process("magic-link-email", ctx);

            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(to);
            helper.setSubject("Your TrustAuth sign-in link");
            helper.setText(html, true);
            mailSender.send(msg);

            log.info("Magic link email sent to={}", to);
        } catch (MessagingException e) {
            log.error("Failed to send magic link email to={}: {}", to, e.getMessage());
        }
    }
}
