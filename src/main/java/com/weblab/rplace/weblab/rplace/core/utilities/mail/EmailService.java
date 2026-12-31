package com.weblab.rplace.weblab.rplace.core.utilities.mail;

import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;

public interface EmailService {

    /**
     * Mails a login link to the address. A result with success false when it did not go; a
     * MailMayArriveResult when nobody knows, since the answer was lost.
     */
    Result sendLoginLink(String to, String link);

}
