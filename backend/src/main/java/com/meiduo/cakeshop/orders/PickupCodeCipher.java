package com.meiduo.cakeshop.orders;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Component
public class PickupCodeCipher {
    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    public PickupCodeCipher(@Value("${app.pickup-code-key:}") String configuredKey) {
        byte[] decoded = new byte[0];
        if (!configuredKey.isBlank()) {
            try { decoded = Base64.getDecoder().decode(configuredKey); }
            catch (IllegalArgumentException ignored) { decoded = configuredKey.getBytes(StandardCharsets.UTF_8); }
        }
        if (decoded.length != 32) throw new IllegalStateException("Set PICKUP_CODE_KEY to a 32-byte key encoded as Base64");
        key = decoded;
    }

    public byte[] encrypt(String code) {
        try {
            byte[] nonce = new byte[12]; random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(code.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
        } catch (Exception exception) { throw new IllegalStateException("Could not encrypt pickup code", exception); }
    }

    public String decrypt(byte[] payload) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(payload);
            byte[] nonce = new byte[12]; buffer.get(nonce);
            byte[] encrypted = new byte[buffer.remaining()]; buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception exception) { throw new IllegalStateException("Could not decrypt pickup code", exception); }
    }

    public boolean matches(byte[] payload, String submitted) {
        if (payload == null || payload.length < 29 || submitted == null) return false;
        try {
            ByteBuffer buffer = ByteBuffer.wrap(payload);
            byte[] nonce = new byte[12]; buffer.get(nonce);
            byte[] encrypted = new byte[buffer.remaining()]; buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            byte[] actual = cipher.doFinal(encrypted);
            byte[] expected = submitted.getBytes(StandardCharsets.UTF_8);
            boolean result = java.security.MessageDigest.isEqual(actual, expected);
            Arrays.fill(actual, (byte) 0);
            return result;
        } catch (Exception ignored) { return false; }
    }
}
