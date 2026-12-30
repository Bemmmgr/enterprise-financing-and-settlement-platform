package io.github.bemmmgr.efsp.core.identity.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.security.GeneralSecurityException;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class AuthTestConfiguration {
    @Bean
    DynamicPropertyRegistrar userKeyProperties() throws IOException, GeneralSecurityException {
        var directory = Files.createTempDirectory("efsp-test-keys-");
        directory.toFile().deleteOnExit();
        directory.resolve("user-private.pk8").toFile().deleteOnExit();
        directory.resolve("user-public.keys").toFile().deleteOnExit();
        var fixture = UserKeyFixture.create(directory);
        return registry -> {
            registry.add("efsp.auth.directory", () -> directory.toString());
            registry.add("efsp.auth.user-key-id", fixture::keyId);
        };
    }
}
