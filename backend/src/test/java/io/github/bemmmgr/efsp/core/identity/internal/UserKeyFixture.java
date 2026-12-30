package io.github.bemmmgr.efsp.core.identity.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

record UserKeyFixture(Path directory, String keyId, RSAPublicKey publicKey) {
    static UserKeyFixture create(Path directory) throws GeneralSecurityException, IOException {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        var pair = generator.generateKeyPair();
        var keyId = "test-user-key";
        Files.write(directory.resolve("user-private.pk8"), pair.getPrivate().getEncoded());
        var encoded = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        Files.writeString(directory.resolve("user-public.keys"), keyId + " " + encoded + "\n");
        return new UserKeyFixture(directory, keyId, (RSAPublicKey) pair.getPublic());
    }
}
