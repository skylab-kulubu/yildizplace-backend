package com.weblab.rplace.weblab.rplace.core.configs;

import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender.JavaMailSenderManager;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.skyNotify.SkyNotifyManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MailSenderConfig {

    // Only the chosen sender is made, so only its settings are needed. An unknown PLACE_MAIL_SENDER,
    // or a sender without its settings, stops the application from starting.
    @Bean
    public EmailService emailService(@Value("${place.mail.sender}") String sender, ApplicationContext context) {
        var beans = context.getAutowireCapableBeanFactory();
        return switch (sender) {
            case "smtp" -> beans.createBean(JavaMailSenderManager.class);
            case "skynotify" -> beans.createBean(SkyNotifyManager.class);
            default -> throw new IllegalArgumentException("PLACE_MAIL_SENDER must be one of smtp, skynotify; got '" + sender + "'");
        };
    }
}
