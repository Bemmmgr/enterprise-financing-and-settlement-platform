package io.github.bemmmgr.efsp.core.identity.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

record TrustedKeys(String keyId, JwtEncoder encoder, Map<String, RSAPublicKey> publicKeys) {
    static TrustedKeys load(Path directory, String keyId) throws IOException, GeneralSecurityException {
        var rsa = KeyFactory.getInstance("RSA");
        var publicKeys = new HashMap<String, RSAPublicKey>();
        // Each line contains a local key ID and one Base64-encoded X.509 SubjectPublicKeyInfo.
        for (String line : Files.readAllLines(directory.resolve("user-public.keys"))) {
            var fields = line.split(" ", 2);
            if (fields.length != 2 || !fields[0].matches("[A-Za-z0-9._-]{1,64}")) {
                throw new IllegalArgumentException("Invalid user public key entry");
            }
            var spec = new X509EncodedKeySpec(Base64.getDecoder().decode(fields[1]));
            var key = (RSAPublicKey) rsa.generatePublic(spec);
            if (key.getModulus().bitLength() < 3072 || publicKeys.putIfAbsent(fields[0], key) != null) {
                throw new IllegalArgumentException("Undersized user public key or duplicate key ID");
            }
        }

        var active = publicKeys.get(keyId);
        var spec = new PKCS8EncodedKeySpec(Files.readAllBytes(directory.resolve("user-private.pk8")));
        var privateKey = (RSAPrivateCrtKey) rsa.generatePrivate(spec);
        if (active == null || !active.getModulus().equals(privateKey.getModulus())
                || !active.getPublicExponent().equals(privateKey.getPublicExponent())) {
            throw new IllegalArgumentException("No matching public key for the active user signing key");
        }
        var encoder = NimbusJwtEncoder.withKeyPair(active, privateKey)
                .jwkPostProcessor(builder -> builder.keyID(keyId))
                .build();
        return new TrustedKeys(keyId, encoder, Map.copyOf(publicKeys));
    }
}
