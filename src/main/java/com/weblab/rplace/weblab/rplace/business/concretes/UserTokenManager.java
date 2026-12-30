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
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

@Service
public class UserTokenManager implements UserTokenService {

    private static final int LINKS_PER_ADDRESS_PER_HOUR = 5;

    private final UserTokenDao userTokenDao;

    private final UserService userService;

    private final TurnstileService turnstileService;

    private final Clock clock;

    private final int linksPerIpPerHour;

    private final int linksPerTenMinutes;

    private final int linksPerDay;

    @Value("${place.login.link-ttl}")
    private Duration loginLinkTtl;

    // PLACE_LOGIN_LINK_SINGLE_USE; false lets a link log in again until it expires.
    @Value("${place.login.link-single-use}")
    private boolean loginLinkSingleUse;

    public UserTokenManager(@Lazy UserService userService, UserTokenDao userTokenDao, TurnstileService turnstileService, Clock clock,
                            @Value("${place.login.links-per-ip-per-hour}") int linksPerIpPerHour,
                            @Value("${place.login.links-per-ten-minutes}") int linksPerTenMinutes,
                            @Value("${place.login.links-per-day}") int linksPerDay) {
        requirePositive("PLACE_LOGIN_LINKS_PER_IP_PER_HOUR", linksPerIpPerHour);
        requirePositive("PLACE_LOGIN_LINKS_PER_TEN_MINUTES", linksPerTenMinutes);
        requirePositive("PLACE_LOGIN_LINKS_PER_DAY", linksPerDay);
        this.userService = userService;
        this.userTokenDao = userTokenDao;
        this.turnstileService = turnstileService;
        this.clock = clock;
        this.linksPerIpPerHour = linksPerIpPerHour;
        this.linksPerTenMinutes = linksPerTenMinutes;
        this.linksPerDay = linksPerDay;
    }

    private static void requirePositive(String setting, int value) {
        if (value < 1) {
            throw new IllegalStateException(setting + " must be a positive number");
        }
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
    @Transactional
    public Result reserveLoginLink(String schoolMail, String ipAddress, String linkToken) {
        userTokenDao.lockLoginLinks();
        Date now = Date.from(clock.instant());

        // Everybody together: the mailbox these mails leave from also carries the platform's login codes.
        if (linksSince(now, Duration.ofMinutes(10)) >= linksPerTenMinutes || linksSince(now, Duration.ofDays(1)) >= linksPerDay) {
            return new ErrorResult(Messages.maxTokenCountReached, ErrorCodes.RATE_LIMITED);
        }

        Date anHourAgo = new Date(now.getTime() - Duration.ofHours(1).toMillis());
        if (userTokenDao.countByKindAndUserIpAndCreatedAtAfter(UserTokenKind.LINK, ipAddress, anHourAgo) >= linksPerIpPerHour) {
            return new ErrorResult(Messages.maxTokenCountReachedByIp, ErrorCodes.RATE_LIMITED);
        }

        User user = userService.findOrCreateUser(schoolMail);
        if (userTokenDao.countByKindAndUserIdAndCreatedAtAfter(UserTokenKind.LINK, user.getId(), anHourAgo) >= LINKS_PER_ADDRESS_PER_HOUR) {
            return new ErrorResult(Messages.maxTokenCountReachedByUser, ErrorCodes.RATE_LIMITED);
        }

        userTokenDao.save(UserToken.builder()
                .tokenHash(TokenHashes.sha256Hex(linkToken))
                .userId(user.getId())
                .isUsed(false)
                .createdAt(now)
                .userIp(ipAddress)
                .kind(UserTokenKind.LINK)
                .build());
        return new SuccessResult(Messages.tokenAdded);
    }

    private long linksSince(Date now, Duration ago) {
        return userTokenDao.countByKindAndCreatedAtAfter(UserTokenKind.LINK, new Date(now.getTime() - ago.toMillis()));
    }

    @Override
    public void releaseLoginLink(String linkToken) {
        userTokenDao.deleteLink(TokenHashes.sha256Hex(linkToken));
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
