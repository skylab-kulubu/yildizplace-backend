package com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender;

import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.util.StringJoiner;

/**
 * Sends mail over SMTP (PLACE_MAIL_SENDER=smtp, the default). Every attempt is counted in
 * place_mail_send_total{result="sent"|"failed"} (the management port's /actuator/prometheus);
 * a failure is also logged at ERROR with the exception classes only, since SMTP errors quote
 * the recipient's address.
 */
public class JavaMailSenderManager implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(JavaMailSenderManager.class);

    public static final String SEND_METRIC = "place.mail.send";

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
    public Result sendLoginLink(String to, String link) {
        String body= "<body style=\"margin:10px;padding:0 20px;font-family:Arial,sans-serif;background-color:#f8f8f8\">\n" +
                "<div style=\"padding:0 20px;border:2px solid #000;box-shadow:8px 8px 0 rgba(0,0,0,.75);background-color:#fff\">\n" +
                "<h1>SKY LAB YıldızPlace Katılım Bağlantısı</h1>\n" +
                "<p>Aşağıdaki butona tıklayarak etkinliğimize katılabilir ve topluluğumuzun renkli dünyasına adım atabilirsiniz. Her birinizin katkısı bizim için önemli!</p>\n" +
                "<a href=\""+link+"\" target=_blank style=\"display:inline-block;background-color:#fd4509;color:#fff;text-decoration:none;font-size:16px;margin-bottom:6px;padding:15px 30px;border:2px solid #000;box-shadow:8px 8px 0 rgba(0,0,0,.75)\">Katılmak için Tıkla</a>\n" +
                "<p style=font-size:12px>Buton çalışmıyor ise bu <a href=\""+link+"\">link</a> üzerinden katılabilirsiniz. <br>Unutmayınız, link kişiye özeldir. <b>Kimseyle paylaşmayınız.</b></p>\n" +
                "</div>\n" +
                "</body>";
        return sendMail(to, "YıldızPlace Giriş Bağlantısı", body);
    }

    private Result sendMail(String to, String subject, String body) {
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
            return mayHaveBeenTaken(e)
                    ? new MailMayArriveResult() : new ErrorResult(Messages.emailNotSent, ErrorCodes.MAIL_NOT_SENT);
        }
    }

    // The connection broke or went silent once the mail was on its way, so the server may have taken it.
    // Not when there was no connection (Spring gives that failure as the cause too) or the server said no.
    private static boolean mayHaveBeenTaken(Exception e) {
        if (!(e instanceof MailSendException unsent)) {
            return false;
        }
        Exception[] failures = unsent.getMessageExceptions();
        if (failures.length == 0) {
            // The mail went; only the goodbye failed.
            return true;
        }
        if (failures[0] == e.getCause()) {
            return false;
        }
        // An SMTP answer of -1: the connection ended without one.
        return !(failures[0] instanceof SendFailedException)
                || failures[0] instanceof SMTPSendFailedException refusal && refusal.getReturnCode() < 0;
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
