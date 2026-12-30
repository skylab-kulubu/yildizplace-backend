package com.weblab.rplace.weblab.rplace.business.abstracts;

import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendRequestDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendResponseDto;

import java.util.List;

public interface UserTokenService {

    DataResult<UserToken> getUserToken(String token);

    Result addToken(UserToken userToken);

    DataResult<List<UserToken>> getAll();

    // The session with this user_token value, or null; login links are not sessions.
    UserToken findSession(String sessionToken);

    DataResult<UserToken> useLoginLink(String token);

    // Ends the session with this value; login links and unknown values are left alone.
    Result endSession(String sessionToken);

    // Writes the row of a login link that is about to be mailed, or refuses it with RATE_LIMITED: at most 5
    // an hour to one address, PLACE_LOGIN_LINKS_PER_IP_PER_HOUR from one network, and
    // PLACE_LOGIN_LINKS_PER_TEN_MINUTES and PLACE_LOGIN_LINKS_PER_DAY from everybody together, also for
    // requests that arrive at the same moment. A row whose mail never went (the process died) counts until
    // these times are over.
    Result reserveLoginLink(String schoolMail, String ipAddress, String linkToken);

    // The mail certainly did not go: the link is gone and no longer counts.
    void releaseLoginLink(String linkToken);

    DataResult<TokenExtendResponseDto> extendToken(TokenExtendRequestDto tokenVerifyRequestDto);

    DataResult<UserToken> getAuthenticatedUsersToken();

}
