package dental.flow.api.boot.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Emite e valida o token de acesso (JWT HS256, curto). O token de renovação é opaco e fica em RefreshTokenService. */
@Service
public class JwtService {
    static final String ISSUER = "dentalflow-api";
    private static final String TYPE_CLAIM = "typ";
    private static final String ACCESS_TYPE = "access";
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final SecurityProperties properties;
    private final Clock clock;

    public JwtService(SecurityProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        SecretKey key = new SecretKeySpec(secretBytes(properties.jwtSecret()), "HmacSHA256");
        this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);
        nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps, new JwtIssuerValidator(ISSUER)));
        this.decoder = nimbus;
    }

    public IssuedToken issue(DentalFlowUserPrincipal user, String sessionRef) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.accessTokenTtl());
        var builder = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.getUsername())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(TYPE_CLAIM, ACCESS_TYPE)
                .claim("uid", user.userId())
                .claim("role", user.accessLevel())
                .claim("sid", sessionRef);
        if (user.clinicId() != null) {
            builder.claim("cid", user.clinicId());
        }
        JwtClaimsSet claims = builder.build();
        String value = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new IssuedToken(value, expiresAt);
    }

    /** Lê o login e a referência da sessão de um token de acesso emitido por esta API. */
    public Optional<AccessIdentity> identityFrom(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            if (!ACCESS_TYPE.equals(jwt.getClaimAsString(TYPE_CLAIM)) || jwt.getExpiresAt() == null) {
                return Optional.empty();
            }
            String login = jwt.getSubject();
            String sessionRef = jwt.getClaimAsString("sid");
            return login == null || sessionRef == null || sessionRef.isBlank()
                    ? Optional.empty() : Optional.of(new AccessIdentity(login, sessionRef));
        } catch (JwtException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static byte[] secretBytes(String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("DENTALFLOW_JWT_SECRET não definido: usando chave aleatória; as sessões caem quando a API reinicia.");
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("DENTALFLOW_JWT_SECRET precisa ter pelo menos 32 bytes.");
        }
        return bytes;
    }

    public record IssuedToken(String value, Instant expiresAt) {
    }

    public record AccessIdentity(String login, String sessionRef) {
    }
}
