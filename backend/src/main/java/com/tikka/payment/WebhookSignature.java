package com.tikka.payment;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** HMAC-SHA256 of the exact body, in lowercase hexadecimal: how the processor proves a webhook is its own. */
final class WebhookSignature {

	private final byte[] secret;

	WebhookSignature(String secret) {
		this.secret = secret.getBytes(StandardCharsets.UTF_8);
	}

	String sign(String body) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Compared in constant time, so the answer does not leak how many characters matched. */
	boolean matches(String body, String signature) {
		if (signature == null || signature.isBlank()) {
			return false;
		}
		return MessageDigest.isEqual(sign(body).getBytes(StandardCharsets.UTF_8),
				signature.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8));
	}

}
