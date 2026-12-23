package com.weblab.rplace.weblab.rplace.business.concretes;

import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.security.TokenHashes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.*;
import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.UserTokenDao;
import com.weblab.rplace.weblab.rplace.entities.User;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.UserTokenKind;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendRequestDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendResponseDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

@Service
public class UserTokenManager implements UserTokenService {

    private final UserTokenDao userTokenDao;

    private final UserService userService;

    private final TurnstileService turnstileService;

    private final Clock clock;

    @Value("${place.login.link-ttl}")
    private Duration loginLinkTtl;

    // PLACE_LOGIN_LINK_SINGLE_USE; false lets a link log in again until it expires.
    @Value("${place.login.link-single-use}")
    private boolean loginLinkSingleUse;

    public UserTokenManager(@Lazy UserService userService, UserTokenDao userTokenDao, TurnstileService turnstileService, Clock clock) {
        this.userService = userService;
        this.userTokenDao = userTokenDao;
        this.turnstileService = turnstileService;
        this.clock = clock;
    }

    @Override
    public DataResult<UserToken> getUserToken(String token) {
        UserToken userToken = findByValue(token);

        if (userToken == null) {
            return ErrorDataResult.withCode(Messages.tokenNotFound, ErrorCodes.TOKEN_NOT_FOUND);
        }

        return new SuccessDataResult<UserToken>(userToken, Messages.tokenFound);
    }

    @Override
    public Result addToken(UserToken userToken) {
        userTokenDao.save(userToken);
        return new SuccessResult(Messages.tokenAdded);
    }

    @Override
    public DataResult<List<UserToken>> getAll() {
        return new SuccessDataResult<List<UserToken>>(userTokenDao.findAll(), Messages.tokenListed);
    }

    @Override
    public UserToken findSession(String sessionToken) {
        String tokenHash = TokenHashes.sha256Hex(sessionToken);
        UserToken session = userTokenDao.findSessionByTokenHash(tokenHash);
        if (session == null && hashIfStoredInTheClear(sessionToken, tokenHash)) {
            session = userTokenDao.findSessionByTokenHash(tokenHash);
        }
        return session != null && TokenHashes.matches(sessionToken, session.getTokenHash()) ? session : null;
    }

    @Override
    public DataResult<UserToken> useLoginLink(String token) {
        Date now = Date.from(clock.instant());
        Date createdAfter = new Date(now.getTime() - loginLinkTtl.toMillis());

        String tokenHash = TokenHashes.sha256Hex(token);

        int used = userTokenDao.useLink(tokenHash, now, createdAfter, !loginLinkSingleUse);
        if (used == 0 && hashIfStoredInTheClear(token, tokenHash)) {
            used = userTokenDao.useLink(tokenHash, now, createdAfter, !loginLinkSingleUse);
        }
        if (used == 0) {
            return ErrorDataResult.withCode(Messages.loginLinkInvalid, ErrorCodes.LOGIN_LINK_INVALID);
        }

        return new SuccessDataResult<>(userTokenDao.findByTokenHash(tokenHash), Messages.tokenFound);
    }

    @Override
    public Result endSession(String sessionToken) {
        String tokenHash = TokenHashes.sha256Hex(sessionToken);
        if (userTokenDao.deleteSession(tokenHash) == 0 && hashIfStoredInTheClear(sessionToken, tokenHash)) {
            userTokenDao.deleteSession(tokenHash);
        }
        return new SuccessResult();
    }

    // The row with this link or session value, found by its hash.
    private UserToken findByValue(String value) {
        if (value == null) {
            return null;
        }
        String tokenHash = TokenHashes.sha256Hex(value);
        UserToken userToken = userTokenDao.findByTokenHash(tokenHash);
        if (userToken == null && hashIfStoredInTheClear(value, tokenHash)) {
            userToken = userTokenDao.findByTokenHash(tokenHash);
        }
        return userToken;
    }

    // A value an earlier version stored in the clear and the start has not hashed yet (written by the
    // old instance while this one was starting): hashed now, so it keeps working.
    private boolean hashIfStoredInTheClear(String value, String tokenHash) {
        return userTokenDao.hashStoredInTheClear(value, tokenHash) > 0;
    }

    @Override
    public DataResult<List<UserToken>> getLoginLinksBetweenDatesByIp(Date startDate, Date endDate ,String ipAddress) {
        List<UserToken> result = userTokenDao.findAllByCreatedAtBetweenAndUserIpAndKind(startDate, endDate, ipAddress, UserTokenKind.LINK);

        if (result == null) {
            return new ErrorDataResult<List<UserToken>>(Messages.tokenNotFound);
        }

        return new SuccessDataResult<List<UserToken>>(result, Messages.tokenFound);
    }

    @Override
    public DataResult<List<UserToken>> getLoginLinksBetweenDatesBySchoolMail(Date startDate, Date endDate, String schoolMail) {
        DataResult<User> userResult = userService.getUserBySchoolMail(schoolMail);

        if (!userResult.isSuccess()) {
            return new ErrorDataResult<List<UserToken>>(userResult.getMessage());
        }


        List<UserToken> result = userTokenDao.findAllByCreatedAtBetweenAndUserIdAndKind(startDate, endDate, userResult.getData().getId(), UserTokenKind.LINK);

        if (result == null) {
            return new ErrorDataResult<List<UserToken>>(Messages.tokenNotFound);
        }

        return new SuccessDataResult<List<UserToken>>(result, Messages.tokenFound);
    }

    @Override
    public DataResult<TokenExtendResponseDto> extendToken(TokenExtendRequestDto tokenExtendRequestDto) {

        var authTokenResult = getAuthenticatedUsersToken();
        if (!authTokenResult.isSuccess()) {
            return ErrorDataResult.withCode(Messages.tokenNotFound, ErrorCodes.SESSION_NOT_FOUND);
        }

        var userToken = authTokenResult.getData();

        if (userToken == null){
            return ErrorDataResult.withCode(Messages.tokenNotFound, ErrorCodes.SESSION_NOT_FOUND);
        }

        boolean isTurnstileValid = turnstileService.verifyToken(tokenExtendRequestDto.getSecurityToken());

        if (!isTurnstileValid){
            return ErrorDataResult.withCode(Messages.turnstileVerificationFailed, ErrorCodes.TURNSTILE_FAILED);
        }

        LocalDateTime newExpiryDate = LocalDateTime.now().plusSeconds(90);
        // The session may have ended (a logout in another tab) while Turnstile answered.
        if (userTokenDao.extend(userToken.getId(), newExpiryDate, tokenExtendRequestDto.getSecurityToken()) == 0) {
            return ErrorDataResult.withCode(Messages.tokenNotFound, ErrorCodes.SESSION_NOT_FOUND);
        }

        long unixValidUntil = newExpiryDate
                .atZone(ZoneId.systemDefault())
                .toEpochSecond();

        TokenExtendResponseDto responseDto = new TokenExtendResponseDto();
        responseDto.setValidUntil(unixValidUntil);

        return new SuccessDataResult<>(responseDto, Messages.tokenExtended);
    }

    @Override
    public DataResult<UserToken> getAuthenticatedUsersToken() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth != null && auth.getCredentials() != null) {
            String token = auth.getCredentials().toString();
            UserToken userToken = findByValue(token);
            if (userToken != null) {
                return new SuccessDataResult<UserToken>(userToken, Messages.tokenFound);
            }
        }

        return ErrorDataResult.withCode(Messages.tokenNotFound, ErrorCodes.SESSION_NOT_FOUND);
    }


}
