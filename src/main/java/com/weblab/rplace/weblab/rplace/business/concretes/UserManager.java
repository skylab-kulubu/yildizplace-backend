package com.weblab.rplace.weblab.rplace.business.concretes;

import com.weblab.rplace.weblab.rplace.business.abstracts.BanService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.security.RandomTokens;
import com.weblab.rplace.weblab.rplace.core.security.TokenHashes;
import com.weblab.rplace.weblab.rplace.core.security.eskylab.Frontend;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.results.*;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.UserDao;
import com.weblab.rplace.weblab.rplace.entities.Role;
import com.weblab.rplace.weblab.rplace.entities.User;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.UserTokenKind;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class UserManager implements UserService, UserDetailsService {

    // Between two pixels of one person.
    private static final Duration PLACEMENT_WAIT = Duration.ofSeconds(3);

    private final UserDao userDao;

    private final EmailService emailService;

    private final UserTokenService userTokenService;

    private final BanService banService;

    private final Frontend frontend;

    @Value("${school.mail.enabled}")
    private Boolean isSchoolMailEnabled;

    public UserManager(EmailService emailService, UserDao userDao, @Lazy UserTokenService userTokenService, @Lazy BanService banService, Frontend frontend) {
        this.emailService = emailService;
        this.userDao = userDao;
        this.userTokenService = userTokenService;
        this.banService = banService;
        this.frontend = frontend;
    }

    @Override
    public Result registerUser(String schoolMail, String ipAddress) {

        schoolMail = User.normalizeSchoolMail(schoolMail);

        if(!isSchoolMailAllowed(schoolMail)){
            return new ErrorResult(Messages.invalidSchoolMail, ErrorCodes.INVALID_SCHOOL_MAIL);
        }

        // Bans first: a banned person or address gets no mail.
        if (banService.isIpAddressBanned(ipAddress)) {
            return new ErrorResult(Messages.ipBanned, ErrorCodes.BANNED);
        }

        if(!CheckIfMaxTokenCountReachedByIp(ipAddress).isSuccess()){
            return new ErrorResult(Messages.maxTokenCountReachedByIp, ErrorCodes.RATE_LIMITED);
        }

        if (!CheckIfMaxTokenCountReachedBySchoolMail(schoolMail).isSuccess()) {
            return new ErrorResult(Messages.maxTokenCountReachedByUser, ErrorCodes.RATE_LIMITED);
        }

        // Only the message: the ban record names the moderator who made it.
        if (banService.isUserBanned(schoolMail).isSuccess()) {
            return new ErrorResult(Messages.userIsBanned, ErrorCodes.BANNED);
        }


        User user = findOrCreateUser(schoolMail);

        String token = RandomTokens.generate();
        String link = frontend.loginLink(token);

        String body= "<body style=\"margin:10px;padding:0 20px;font-family:Arial,sans-serif;background-color:#f8f8f8\">\n" +
                "<div style=\"padding:0 20px;border:2px solid #000;box-shadow:8px 8px 0 rgba(0,0,0,.75);background-color:#fff\">\n" +
                "<h1>SKY LAB YıldızPlace Katılım Bağlantısı</h1>\n" +
                "<p>Aşağıdaki butona tıklayarak etkinliğimize katılabilir ve topluluğumuzun renkli dünyasına adım atabilirsiniz. Her birinizin katkısı bizim için önemli!</p>\n" +
                "<a href=\""+link+"\" target=_blank style=\"display:inline-block;background-color:#fd4509;color:#fff;text-decoration:none;font-size:16px;margin-bottom:6px;padding:15px 30px;border:2px solid #000;box-shadow:8px 8px 0 rgba(0,0,0,.75)\">Katılmak için Tıkla</a>\n" +
                "<p style=font-size:12px>Buton çalışmıyor ise bu <a href=\""+link+"\">link</a> üzerinden katılabilirsiniz. <br>Unutmayınız, link kişiye özeldir. <b>Kimseyle paylaşmayınız.</b></p>\n" +
                "</div>\n" +
                "</body>";
        // No link row when the mail did not go: the hourly limits count only mailed links.
        var mailResult = emailService.sendMail(schoolMail, "YıldızPlace Giriş Bağlantısı", body);
        if (!mailResult.isSuccess()) {
            return mailResult;
        }

        UserToken userToken = new UserToken().builder()
                .tokenHash(TokenHashes.sha256Hex(token))
                .userId(user.getId())
                .isUsed(false)
                .createdAt(new Date())
                .userIp(ipAddress)
                .kind(UserTokenKind.LINK)
                .build();

        userTokenService.addToken(userToken);

        return new SuccessResult(Messages.registrationSuccessful);

    }

    @Override
    public DataResult<User> logInWithLink(String linkToken, String ipAddress) {
        // Before the link is used, so it still works from another address while it lasts.
        if (banService.isIpAddressBanned(ipAddress)) {
            return ErrorDataResult.withCode(Messages.ipBanned, ErrorCodes.BANNED);
        }

        var linkResult = userTokenService.useLoginLink(linkToken);

        if (!linkResult.isSuccess()) {
            return ErrorDataResult.withCode(Messages.loginLinkInvalid, ErrorCodes.LOGIN_LINK_INVALID);
        }

        // The account went away after the link was mailed (retention): the link is no good either.
        var userResult = getUserById(linkResult.getData().getUserId());
        if (!userResult.isSuccess()) {
            return ErrorDataResult.withCode(Messages.loginLinkInvalid, ErrorCodes.LOGIN_LINK_INVALID);
        }

        if(!isSchoolMailAllowed(userResult.getData().getSchoolMail())){
            return ErrorDataResult.withCode(Messages.invalidSchoolMail, ErrorCodes.INVALID_SCHOOL_MAIL);
        }

        // A link mailed before the ban does not log in after it.
        if (banService.isUserIdBanned(userResult.getData().getId())) {
            return ErrorDataResult.withCode(Messages.userIsBanned, ErrorCodes.BANNED);
        }

        return new SuccessDataResult<>(userResult.getData(), Messages.loginSuccess);
    }

    @Override
    public boolean isSchoolMailAllowed(String schoolMail) {
        return !isSchoolMailEnabled || CheckIfSchoolMailCorrect(schoolMail);
    }

    // Serialized: school_mail has no unique constraint, and silent e-skylab logins in two tabs
    // can arrive together for a new person. Place runs as a single instance.
    @Override
    public synchronized User findOrCreateUser(String schoolMail) {
        User user = userDao.findBySchoolMail(schoolMail);
        if(user == null){
            user = new User();
            user.setAuthorities(Set.of(Role.ROLE_USER));
            user.setLastPlacedAt(null);
            user.setSchoolMail(schoolMail);

            addUser(user);
        }
        return user;
    }

    private Result CheckIfMaxTokenCountReachedBySchoolMail(String schoolMail) {
        var maxTokenCountByUserPerHour = 5;

        var result = userTokenService.getLoginLinksBetweenDatesBySchoolMail(new Date(System.currentTimeMillis() - 3600000),
                new Date(), schoolMail);

        if (result.getData() == null) {
           return new SuccessDataResult<>();
        }

        if (result.getData().size() >= maxTokenCountByUserPerHour) {
            return new ErrorResult(Messages.maxTokenCountReachedByUser);
        } else {
            return new SuccessResult();
        }
    }

    private Result CheckIfMaxTokenCountReachedByIp(String ipAddress) {
        var maxTokenCountByIpPerHour = 100;

        var result = userTokenService.getLoginLinksBetweenDatesByIp(new Date(System.currentTimeMillis() - 3600000),
                new Date(), ipAddress);

        if (result.getData() == null) {
            return new SuccessDataResult<>();
        }

        if (result.getData().size() >= maxTokenCountByIpPerHour) {
            return new ErrorResult(Messages.maxTokenCountReachedByIp);
        } else {
            return new SuccessResult();
        }
    }

    private boolean CheckIfSchoolMailCorrect(String schoolMail) {
        if (schoolMail == null || schoolMail.isEmpty()) {
            return false;
        }

        String regex = "^[a-z0-9.]+@std\\.yildiz\\.edu\\.tr$";

        return Pattern.matches(regex, schoolMail.toLowerCase());
    }

    @Override
    public Result addUser(User user){
        userDao.save(user);
        return new SuccessResult(Messages.userSuccessfullyAdded);
    }

    @Override
    public DataResult<User> getUserById(int id) {
        User result = userDao.findById(id);

        if (result == null) {
            return ErrorDataResult.withCode(Messages.userNotFound, ErrorCodes.USER_NOT_FOUND);
        }

        return new SuccessDataResult<>(result, Messages.userFound);
    }

    @Override
    public DataResult<User> getUserBySchoolMail(String schoolMail) {
        User result = userDao.findBySchoolMail(schoolMail);

        if (result == null) {
            return ErrorDataResult.withCode(Messages.userNotFound, ErrorCodes.USER_NOT_FOUND);
        }

        return new SuccessDataResult<>(result, Messages.userFound);
    }


    @Override
    public DataResult<User> getAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String usersSchoolMail = authentication.getName();
        return getUserBySchoolMail(usersSchoolMail);
    }

    @Override
    public boolean claimPlacement(int userId, boolean withoutWaiting) {
        Date now = new Date();
        Date lastPlacedBefore = new Date(now.getTime() - PLACEMENT_WAIT.toMillis());
        return userDao.claimPlacement(userId, now, lastPlacedBefore, withoutWaiting) > 0;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userDao.findBySchoolMail(username);
    }


}
