package com.teamops.finance.entity;

/**
 * How often a tool or licence is paid for. YEARLY is "Annually" and ONE_OFF "One-time purchase"; MULTI_YEAR is paid
 * once for several years, FREE costs nothing.
 */
public enum BillingCycle {

	MONTHLY, QUARTERLY, HALF_YEARLY, YEARLY, MULTI_YEAR, ONE_OFF, FREE

}
