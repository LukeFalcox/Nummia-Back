package com.devfalco.nummia.push;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.util.Base64URL;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Arrays;

import static com.devfalco.nummia.push.WebPushCrypto.decodeBase64Url;
import static org.assertj.core.api.Assertions.assertThat;

class WebPushCryptoTest {

    private static final String DEVICE_KEY =
            "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
    private static final String DEVICE_AUTH = "BTBZMqHH6r4Tts7J_aSIgg";

    /** Exemplo oficial da RFC 8291, apêndice A. */
    @Test
    void matchesTheRfcExample() throws Exception {
        byte[] serverPoint = decodeBase64Url(
                "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        ECKey server = new ECKey.Builder(Curve.P_256,
                Base64URL.encode(Arrays.copyOfRange(serverPoint, 1, 33)),
                Base64URL.encode(Arrays.copyOfRange(serverPoint, 33, 65)))
                .d(new Base64URL("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")).build();

        byte[] body = WebPushCrypto.encrypt(
                "When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
                decodeBase64Url(DEVICE_KEY), decodeBase64Url(DEVICE_AUTH),
                new KeyPair(server.toECPublicKey(), server.toECPrivateKey()),
                decodeBase64Url("DGv6ra1nlYgDCS1FRnbzlw"));

        assertThat(WebPushCrypto.encodeBase64Url(body)).isEqualTo(
                "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6Tlz"
                        + "AC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
    }

    @Test
    void refusesKeysOutsideTheCurve() {
        assertThat(WebPushCrypto.isValidDeviceKey(DEVICE_KEY, DEVICE_AUTH)).isTrue();
        assertThat(WebPushCrypto.isValidDeviceKey(DEVICE_KEY.replace("AYW", "AYX"), DEVICE_AUTH)).isFalse();
        assertThat(WebPushCrypto.isValidDeviceKey(DEVICE_KEY, "curto")).isFalse();
        assertThat(WebPushCrypto.isValidDeviceKey("não é base64", DEVICE_AUTH)).isFalse();
    }

    @Test
    void onlySendsToBrowserPushServices() {
        assertThat(PushService.isPushService("https://fcm.googleapis.com/fcm/send/abc:def")).isTrue();
        assertThat(PushService.isPushService("https://updates.push.services.mozilla.com/wpush/v2/x")).isTrue();
        assertThat(PushService.isPushService("https://web.push.apple.com/x")).isTrue();
        assertThat(PushService.isPushService("http://fcm.googleapis.com/x")).isFalse();
        assertThat(PushService.isPushService("https://fcm.googleapis.com.exemplo.com/x")).isFalse();
        assertThat(PushService.isPushService("https://fcm.googleapis.com@10.0.0.1/x")).isFalse();
        assertThat(PushService.isPushService("https://localhost:8080/x")).isFalse();
    }
}
