package com.weblab.rplace.weblab.rplace.business.concretes;

import com.weblab.rplace.weblab.rplace.business.abstracts.BanService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.*;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.BannedIpDao;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.BannedUserDao;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.UserTokenDao;
import com.weblab.rplace.weblab.rplace.entities.BannedIp;
import com.weblab.rplace.weblab.rplace.entities.BannedUser;
import com.weblab.rplace.weblab.rplace.entities.ModerationAuditEntry;
import com.weblab.rplace.weblab.rplace.entities.Role;
import com.weblab.rplace.weblab.rplace.entities.User;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Date;
import java.util.List;

@Service
public class BanManager implements BanService {

    private final BannedIpDao bannedIpDao;

    private final BannedUserDao bannedUserDao;

    private final UserService userService;

    private final ModerationAudit audit;

    private final UserTokenDao userTokenDao;

    private final Clock clock;

    public BanManager(BannedIpDao bannedIpDao, BannedUserDao bannedUserDao, UserService userService, ModerationAudit audit,
                      UserTokenDao userTokenDao, Clock clock) {
        this.bannedIpDao = bannedIpDao;
        this.bannedUserDao = bannedUserDao;
        this.userService = userService;
        this.audit = audit;
        this.userTokenDao = userTokenDao;
        this.clock = clock;
    }

    @Override
    public DataResult<List<BannedIp>> getBannedIps() {
        var result = bannedIpDao.findAll();

        if (result == null){
            return new ErrorDataResult<>(Messages.bannedIpsNotFound);
        }

        return new SuccessDataResult<>(result, Messages.bannedIpsFound);
    }

    @Override
    public DataResult<List<BannedUser>> getBannedUsers() {
        var result = bannedUserDao.findAll();

        if (result == null){
            return new ErrorDataResult<>(Messages.bannedUsersNotFound);
        }

        return new SuccessDataResult<>(result, Messages.bannedUsersFound);
    }

    @Override
    public Result banIp(String ip, String reason) {
        var loggedInUserResult = userService.getAuthenticatedUser();

        if (!loggedInUserResult.isSuccess()){
            return loggedInUserResult;
        }

        var loggedInUser = loggedInUserResult.getData();

        if(CheckIfIpAlreadyBanned(ip)){
            return new ErrorResult(Messages.ipAlreadyBanned, ErrorCodes.IP_ALREADY_BANNED);
        }


        BannedIp bannedIp = BannedIp.builder()
                .bannedBy(loggedInUser)
                .bannedAt(new Date())
                .ip(ip)
                .reason(reason)
                .build();

        bannedIpDao.save(bannedIp);
        audit.record(ModerationAuditEntry.BAN_IP, ip, reason);

        return new SuccessResult(Messages.ipBanSuccess);
    }

    private boolean CheckIfIpAlreadyBanned(String ip) {

        var result = isIpBanned(ip);

        if (result.isSuccess()){
            return true;
        }
        return false;
    }

    @Override
    public Result banUser(String schoolMail, String reason) {
       var loggedInUserResult = userService.getAuthenticatedUser();

       if (!loggedInUserResult.isSuccess()){
           return loggedInUserResult;
         }

        var loggedInUser = loggedInUserResult.getData();
        schoolMail = User.normalizeSchoolMail(schoolMail);

        // The ban would end the very session that could lift it.
        if (schoolMail.equals(loggedInUser.getSchoolMail())) {
            return new ErrorResult(Messages.cannotBanYourself, ErrorCodes.CANNOT_BAN_SELF);
        }

        if(CheckIfUserAlreadyBanned(schoolMail)){
            return new ErrorResult(Messages.userAlreadyBanned, ErrorCodes.USER_ALREADY_BANNED);
        }


        DataResult<User> userToBanResult = userService.getUserBySchoolMail(schoolMail);

        if (!userToBanResult.isSuccess()){
            return userToBanResult;
        }

        // Place knows an admin only by a live session with that role: the role itself is Keycloak's.
        if (!isAdmin(SecurityContextHolder.getContext().getAuthentication())
                && userTokenDao.existsByUserIdAndRoleAndExpiresAtAfter(userToBanResult.getData().getId(), Role.ROLE_ADMIN, clock.instant())) {
            return new ErrorResult(Messages.cannotBanAdmin, ErrorCodes.CANNOT_BAN_ADMIN);
        }

        BannedUser bannedUser = BannedUser.builder()
                .bannedUser(userToBanResult.getData())
                .bannedAt(new Date())
                .reason(reason)
                .bannedBy(loggedInUser)
                .build();

        bannedUserDao.save(bannedUser);
        audit.record(ModerationAuditEntry.BAN_USER, schoolMail, reason);
        return new SuccessResult(Messages.userBanSuccess);
    }

    private static boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(granted -> Role.ROLE_ADMIN.getAuthority().equals(granted.getAuthority()));
    }

    private boolean CheckIfUserAlreadyBanned(String schoolMail) {

        var result = isUserBanned(schoolMail);

        if (result.isSuccess()){
            return true;
        }
        return false;
    }

    @Override
    @Transactional
    public Result unbanIp(String ip, String reason) {
        BannedIp bannedIp = bannedIpDao.findByIp(ip);
        if (bannedIp == null) {
            return new ErrorResult(Messages.ipNotBanned, ErrorCodes.IP_NOT_BANNED);
        }

        bannedIpDao.delete(bannedIp);
        audit.record(ModerationAuditEntry.UNBAN_IP, ip, reason);
        return new SuccessResult(Messages.ipUnbanSuccess);
    }

    @Override
    @Transactional
    public Result unbanUser(String schoolMail, String reason) {
        schoolMail = User.normalizeSchoolMail(schoolMail);
        DataResult<User> userResult = userService.getUserBySchoolMail(schoolMail);
        if (!userResult.isSuccess()) {
            return new ErrorResult(userResult.getMessage(), userResult.getCode());
        }

        BannedUser bannedUser = bannedUserDao.findByBannedUser(userResult.getData());
        if (bannedUser == null) {
            return new ErrorResult(Messages.userNotBanned, ErrorCodes.USER_NOT_BANNED);
        }

        bannedUserDao.delete(bannedUser);
        audit.record(ModerationAuditEntry.UNBAN_USER, schoolMail, reason);
        return new SuccessResult(Messages.userUnbanSuccess);
    }

    @Override
    public boolean isIpAddressBanned(String ip) {
        return ip != null && bannedIpDao.existsByIp(ip);
    }

    @Override
    public boolean isUserIdBanned(int userId) {
        return bannedUserDao.existsByBannedUser_Id(userId);
    }

    @Override
    public DataResult<List<ModerationAuditEntry>> getAuditLog() {
        return new SuccessDataResult<>(audit.newestFirst(), Messages.auditLogListed);
    }

    @Override
    public DataResult<BannedIp> isIpBanned(String ip) {
        var result = bannedIpDao.findByIp(ip);

        if (result == null){
            return ErrorDataResult.withCode(Messages.ipNotBanned, ErrorCodes.IP_NOT_BANNED);
        }

        return new SuccessDataResult<BannedIp>(result, Messages.ipBanned);
    }

    @Override
    public DataResult<BannedUser> isUserBanned(String bannedUserSchoolMail) {
        var bannedUserResult = userService.getUserBySchoolMail(bannedUserSchoolMail);

        if (!bannedUserResult.isSuccess()){
            return ErrorDataResult.withCode(bannedUserResult.getMessage(), bannedUserResult.getCode());
        }

        var result = bannedUserDao.findByBannedUser(bannedUserResult.getData());

        if (result == null){
            return ErrorDataResult.withCode(Messages.userNotBanned, ErrorCodes.USER_NOT_BANNED);
        }

        return new SuccessDataResult<BannedUser>(result, Messages.userIsBanned);
    }
}
