package com.devfalco.nummia.push;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Cifra o conteúdo da notificação para um aparelho (RFC 8291, {@code aes128gcm}). Só o aparelho
 * consegue ler: o serviço de push do navegador (Google, Mozilla, Apple) vê apenas dados cifrados.
 */
final class WebPushCrypto {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RECORD_SIZE = 4096;
    private static final int POINT_BYTES = 65;

    private WebPushCrypto() {
    }

    static byte[] encrypt(byte[] plain, byte[] devicePublic, byte[] deviceAuth) throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return encrypt(plain, devicePublic, deviceAuth, generator.generateKeyPair(), salt);
    }

    static byte[] encrypt(byte[] plain, byte[] devicePublic, byte[] deviceAuth, KeyPair server, byte[] salt)
            throws GeneralSecurityException {
        ECPublicKey serverPublic = (ECPublicKey) server.getPublic();
        byte[] serverPoint = encodePoint(serverPublic);

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(server.getPrivate());
        agreement.doPhase(decodePoint(devicePublic, serverPublic.getParams()), true);

        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), devicePublic, serverPoint);
        byte[] inputKey = hkdf(deviceAuth, agreement.generateSecret(), keyInfo, 32);
        byte[] contentKey = hkdf(salt, inputKey, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = hkdf(salt, inputKey, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "AES"), new GCMParameterSpec(128, nonce));
        // 0x02 marca o último (e único) registro.
        byte[] encrypted = cipher.doFinal(concat(plain, new byte[]{2}));
        return ByteBuffer.allocate(salt.length + 5 + serverPoint.length + encrypted.length)
                .put(salt).putInt(RECORD_SIZE).put((byte) serverPoint.length).put(serverPoint).put(encrypted).array();
    }

    /** HKDF-SHA256 para saídas de até 32 bytes. */
    private static byte[] hkdf(byte[] salt, byte[] key, byte[] info, int length) throws GeneralSecurityException {
        byte[] extracted = hmac(salt, key);
        return Arrays.copyOf(hmac(extracted, concat(info, new byte[]{1})), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    static byte[] encodePoint(ECPublicKey key) {
        byte[] out = new byte[POINT_BYTES];
        out[0] = 4;
        copyCoordinate(key.getW().getAffineX(), out, 1);
        copyCoordinate(key.getW().getAffineY(), out, 33);
        return out;
    }

    private static void copyCoordinate(BigInteger value, byte[] out, int offset) {
        byte[] bytes = value.toByteArray();
        int start = Math.max(0, bytes.length - 32); // tira o byte de sinal
        int length = bytes.length - start;
        System.arraycopy(bytes, start, out, offset + 32 - length, length);
    }

    private static ECPublicKey decodePoint(byte[] point, ECParameterSpec params) throws GeneralSecurityException {
        if (point.length != POINT_BYTES || point[0] != 4) {
            throw new InvalidKeyException("Chave do aparelho em formato inesperado");
        }
        BigInteger x = new BigInteger(1, point, 1, 32);
        BigInteger y = new BigInteger(1, point, 33, 32);
        // Um ponto fora da curva permitiria deduzir a chave privada.
        var curve = params.getCurve();
        BigInteger p = ((ECFieldFp) curve.getField()).getP();
        BigInteger right = x.pow(3).add(curve.getA().multiply(x)).add(curve.getB()).mod(p);
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 || !y.multiply(y).mod(p).equals(right)) {
            throw new InvalidKeyException("Chave do aparelho fora da curva");
        }
        return (ECPublicKey) KeyFactory.getInstance("EC")
                .generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params));
    }

    static boolean isValidDeviceKey(String p256dh, String auth) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            decodePoint(decodeBase64Url(p256dh), ((ECPublicKey) generator.generateKeyPair().getPublic()).getParams());
            return decodeBase64Url(auth).length == 16;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    static String encodeBase64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static byte[] decodeBase64Url(String value) {
        return Base64.getUrlDecoder().decode(value);
    }

    private static byte[] concat(byte[]... parts) {
        ByteBuffer buffer = ByteBuffer.allocate(Arrays.stream(parts).mapToInt(p -> p.length).sum());
        for (byte[] part : parts) buffer.put(part);
        return buffer.array();
    }
}
