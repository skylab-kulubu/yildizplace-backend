package com.weblab.rplace.weblab.rplace.business.concretes;

import com.weblab.rplace.weblab.rplace.business.abstracts.BanService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.security.RandomTokens;
import com.weblab.rplace.weblab.rplace.core.security.eskylab.Frontend;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.*;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.UserDao;
import com.weblab.rplace.weblab.rplace.entities.User;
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

        // Only the message: the ban record names the moderator who made it.
        if (banService.isUserBanned(schoolMail).isSuccess()) {
            return new ErrorResult(Messages.userIsBanned, ErrorCodes.BANNED);
        }

        String token = RandomTokens.generate();

        // The link takes its place in the limits before its mail goes: requests that arrive
        // together cannot mail more than the limit. No lock and no connection is held during the mail.
        var reserved = userTokenService.reserveLoginLink(schoolMail, ipAddress, token);
        if (!reserved.isSuccess()) {
            return reserved;
        }

        var mailResult = emailService.sendLoginLink(schoolMail, frontend.loginLink(token));
        if (mailResult.isSuccess()) {
            return new SuccessResult(Messages.registrationSuccessful);
        }
        // A mail that may still arrive keeps its link: it works, and it counts.
        if (!(mailResult instanceof MailMayArriveResult)) {
            userTokenService.releaseLoginLink(token);
        }
        return mailResult;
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

    // Silent e-skylab logins in two tabs can arrive together for a new person: the database lets one
    // of them open the account and both read it back.
    @Override
    public User findOrCreateUser(String schoolMail) {
        User user = userDao.findBySchoolMail(schoolMail);
        if (user == null) {
            userDao.createIfAbsent(schoolMail);
            user = userDao.findBySchoolMail(schoolMail);
        }
        return user;
    }

    private boolean CheckIfSchoolMailCorrect(String schoolMail) {
        if (schoolMail == null || schoolMail.isEmpty()) {
            return false;
        }

        String regex = "^[a-z0-9.]+@std\\.yildiz\\.edu\\.tr$";

        return Pattern.matches(regex, schoolMail.toLowerCase());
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
