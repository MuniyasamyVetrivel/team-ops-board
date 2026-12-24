package com.teamops.finance.entity;

/** How a tool's login is protected. */
public enum MfaMethod {

	MICROSOFT_AUTHENTICATOR, GOOGLE_AUTHENTICATOR, SMS_OTP, EMAIL_OTP, SECURITY_KEY, PASSKEY, OTHER, NOT_ENABLED

}
