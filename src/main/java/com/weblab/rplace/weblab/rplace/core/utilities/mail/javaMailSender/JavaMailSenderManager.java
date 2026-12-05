package com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender;

import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.StringJoiner;

/**
 * Sends mail over SMTP. Every attempt is counted in place_mail_send_total{result="sent"|"failed"}
 * (the management port's /actuator/prometheus); a failure is also logged at ERROR with the
 * exception classes only, since SMTP errors quote the recipient's address.
 */
@Service
public class JavaMailSenderManager implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(JavaMailSenderManager.class);

    static final String SEND_METRIC = "place.mail.send";

    private final JavaMailSender javaMailSender;

    private final Counter sent;

    private final Counter failed;

    @Value("${spring.mail.username}")
    private String from;

    public JavaMailSenderManager(JavaMailSender javaMailSender, MeterRegistry meterRegistry) {
        this.javaMailSender = javaMailSender;
        this.sent = Counter.builder(SEND_METRIC).description("Mails Place tried to send, by result")
                .tag("result", "sent").register(meterRegistry);
        this.failed = Counter.builder(SEND_METRIC).description("Mails Place tried to send, by result")
                .tag("result", "failed").register(meterRegistry);
    }

    @Override
    public Result sendMail(String to, String subject, String body) {
        MimeMessage mimeMessage = javaMailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true);
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body, true);

            javaMailSender.send(mimeMessage);
            sent.increment();
            return new SuccessResult(Messages.emailSent);
        } catch (Exception e) {
            failed.increment();
            log.error("Mail \"{}\" could not be sent ({} failures since start): {}",
                    subject, (long) failed.count(), causeClasses(e));
            return new ErrorResult(Messages.emailNotSent, ErrorCodes.MAIL_NOT_SENT);
        }
    }

    // The classes of the exception and its causes (MailSendException < MailConnectException < ...),
    // enough to tell a refused connection from a refused login; never the messages.
    private static String causeClasses(Throwable e) {
        StringJoiner chain = new StringJoiner(" < ");
        for (Throwable t = e; t != null && chain.length() < 500; t = t.getCause() == t ? null : t.getCause()) {
            chain.add(t.getClass().getName());
        }
        return chain.toString();
    }
}
