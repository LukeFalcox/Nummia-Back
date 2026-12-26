package com.devfalco.nummia.push;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.twofactor.SecretCipher;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.security.interfaces.ECPublicKey;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Identidade do Nummia nos serviços de push (VAPID, RFC 8292). O par de chaves é criado na
 * primeira vez que alguém ativa as notificações e fica cifrado no banco, então não há nada para
 * configurar no servidor. Se a chave que cifra o banco mudar, um par novo é criado e os aparelhos
 * se registram de novo ao abrir o app.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VapidKeys {

    /** Os serviços de push recusam tokens com validade acima de 24 horas. */
    private static final Duration TOKEN_TTL = Duration.ofHours(12);

    private final PushKeyRepository repository;
    private final SecretCipher cipher;
    private final NummiaProperties properties;

    private volatile ECKey cached;

    /** Chave pública no formato que o navegador pede (ponto sem compressão em base64url). */
    public String publicKey() {
        return WebPushCrypto.encodeBase64Url(WebPushCrypto.encodePoint(publicPart(key())));
    }

    /** Cabeçalho {@code Authorization} para o serviço de push do endereço informado. */
    public String authorization(URI endpoint) {
        try {
            var claims = new JWTClaimsSet.Builder()
                    .audience(endpoint.getScheme() + "://" + endpoint.getAuthority())
                    .expirationTime(Date.from(Instant.now().plus(TOKEN_TTL)))
                    .subject(properties.frontendUrl().startsWith("https://")
                            ? properties.frontendUrl() : "https://nummia.app.br")
                    .build();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(), claims);
            jwt.sign(new ECDSASigner(key()));
            return "vapid t=" + jwt.serialize() + ", k=" + publicKey();
        } catch (JOSEException e) {
            throw new IllegalStateException("Falha ao assinar o token de push", e);
        }
    }

    private ECKey key() {
        ECKey key = cached;
        if (key == null) {
            synchronized (this) {
                key = cached;
                if (key == null) cached = key = loadOrCreate();
            }
        }
        return key;
    }

    private ECKey loadOrCreate() {
        ECKey stored = load();
        if (stored != null) return stored;
        try {
            ECKey created = new ECKeyGenerator(Curve.P_256).generate();
            repository.saveAndFlush(new PushKey(PushKey.ID, cipher.encrypt(created.toJSONString()), Instant.now()));
            return created;
        } catch (DataIntegrityViolationException e) {
            // Outra instância criou no mesmo instante.
            ECKey other = load();
            if (other != null) return other;
            throw e;
        } catch (JOSEException e) {
            throw new IllegalStateException("Falha ao criar as chaves de push", e);
        }
    }

    private ECKey load() {
        return repository.findById(PushKey.ID).map(k -> {
            try {
                return ECKey.parse(cipher.decrypt(k.getEncryptedJwk()));
            } catch (ParseException | IllegalStateException e) {
                log.warn("As chaves de push não puderam ser lidas; um par novo será criado.");
                return null;
            }
        }).orElse(null);
    }

    private static ECPublicKey publicPart(ECKey key) {
        try {
            return key.toECPublicKey();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
