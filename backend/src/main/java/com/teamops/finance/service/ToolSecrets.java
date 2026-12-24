package com.teamops.finance.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.teamops.common.exception.ApiException;

/**
 * Encrypts the login passwords kept with tools and licences: AES-256-GCM with {@code TOOLS_SECRET_KEY} (base64 of 32
 * bytes), a random 12-byte IV per value, stored as {@code v1:base64(iv + ciphertext + tag)}. Without a key nothing
 * can be saved or read (503 TOOLS_SECRET_KEY_MISSING); a value written with another key reads as 409
 * TOOL_PASSWORD_UNREADABLE. Plain passwords exist only in the save request and the reveal response.
 */
@Component
public class ToolSecrets {

	static final String PREFIX = "v1:";

	private static final int IV_BYTES = 12;

	private static final int TAG_BITS = 128;

	/** Binds each value to its purpose, so it cannot be passed off as another kind of secret. */
	private static final byte[] AAD = "team-ops:finance_licences.login_password".getBytes(StandardCharsets.US_ASCII);

	private final SecretKey key;

	private final SecureRandom random = new SecureRandom();

	public ToolSecrets(@Value("${app.tools.secret-key:}") String base64Key) {
		this.key = parse(base64Key);
	}

	/** Whether passwords can be saved and revealed. */
	public boolean available() {
		return key != null;
	}

	public String encrypt(String plain) {
		SecretKey k = requireKey();
		byte[] iv = new byte[IV_BYTES];
		random.nextBytes(iv);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, iv));
			cipher.updateAAD(AAD);
			byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			return PREFIX + Base64.getEncoder()
				.encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Could not encrypt the password", ex);
		}
	}

	public String decrypt(String stored) {
		SecretKey k = requireKey();
		try {
			if (stored == null || !stored.startsWith(PREFIX)) {
				throw new GeneralSecurityException("Unknown format");
			}
			byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
			if (all.length <= IV_BYTES) {
				throw new GeneralSecurityException("Too short");
			}
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
			cipher.updateAAD(AAD);
			return new String(cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException | IllegalArgumentException ex) {
			throw ApiException.conflict("TOOL_PASSWORD_UNREADABLE",
					"The saved password can't be read with the current TOOLS_SECRET_KEY. Enter it again.");
		}
	}

	private SecretKey requireKey() {
		if (key == null) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "TOOLS_SECRET_KEY_MISSING",
					"Passwords can't be saved or shown: the server has no TOOLS_SECRET_KEY. Ask an administrator.");
		}
		return key;
	}

	private static SecretKey parse(String base64Key) {
		if (base64Key == null || base64Key.isBlank()) {
			return null;
		}
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(base64Key.trim());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("TOOLS_SECRET_KEY must be base64 (generate with: openssl rand -base64 32)");
		}
		if (bytes.length != 32) {
			throw new IllegalStateException("TOOLS_SECRET_KEY must be 32 bytes, base64 encoded (openssl rand -base64 32)");
		}
		return new SecretKeySpec(bytes, "AES");
	}

}
