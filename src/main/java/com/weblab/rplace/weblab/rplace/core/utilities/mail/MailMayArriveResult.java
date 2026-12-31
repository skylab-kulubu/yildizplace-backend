package com.weblab.rplace.weblab.rplace.core.utilities.mail;

import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;

/**
 * The mail was handed over but the answer never came: it may have been taken and may still arrive.
 * The person gets the same answer as for a mail that did not go.
 */
public class MailMayArriveResult extends ErrorResult {

    public MailMayArriveResult() {
        super(Messages.emailNotSent, ErrorCodes.MAIL_NOT_SENT);
    }
}
