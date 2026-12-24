package com.teamops.finance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class ToolSecretsTest {

	private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

	private static final String OTHER_KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

	@Test
	void aPasswordComesBackOnlyWithTheSameKey() {
		ToolSecrets secrets = new ToolSecrets(KEY);
		String stored = secrets.encrypt("S3cret pässword!");

		assertThat(stored).startsWith("v1:").doesNotContain("S3cret");
		// A fresh IV each time: the same password never looks the same twice.
		assertThat(secrets.encrypt("S3cret pässword!")).isNotEqualTo(stored);
		assertThat(secrets.decrypt(stored)).isEqualTo("S3cret pässword!");
		assertThatThrownBy(() -> new ToolSecrets(OTHER_KEY).decrypt(stored)).extracting("code")
			.isEqualTo("TOOL_PASSWORD_UNREADABLE");
		assertThatThrownBy(() -> secrets.decrypt(stored.substring(0, stored.length() - 4) + "AAAA")).extracting("code")
			.isEqualTo("TOOL_PASSWORD_UNREADABLE");
		assertThatThrownBy(() -> secrets.decrypt("plain text")).extracting("code").isEqualTo("TOOL_PASSWORD_UNREADABLE");
	}

	@Test
	void withoutAKeyNothingIsSavedOrShown() {
		ToolSecrets none = new ToolSecrets("");
		assertThat(none.available()).isFalse();
		assertThatThrownBy(() -> none.encrypt("x")).extracting("code").isEqualTo("TOOLS_SECRET_KEY_MISSING");
		assertThatThrownBy(() -> none.decrypt("v1:AAAA")).extracting("code").isEqualTo("TOOLS_SECRET_KEY_MISSING");
	}

	@Test
	void aMalformedKeyStopsTheServerFromStarting() {
		assertThatThrownBy(() -> new ToolSecrets("not base64!")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new ToolSecrets(Base64.getEncoder().encodeToString(new byte[16])))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("32 bytes");
	}

}
