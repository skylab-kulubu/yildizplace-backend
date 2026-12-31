package com.weblab.rplace.weblab.rplace.core.utilities.mail;

import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;

public interface EmailService {

    /** Mails a login link to the address; a result with success false when it did not go. */
    Result sendLoginLink(String to, String link);

}
