package io.github.bemmmgr.efsp.tools;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

// Local provisioning only. These IDs match V6 and are never inferred from an HTTP request.
public final class PrepareDemoAuth {
    private static final Map<UUID, String> USERS = Map.of(
            UUID.fromString("20000000-0000-4000-8000-000000000001"), "anna@hollandia.example",
            UUID.fromString("20000000-0000-4000-8000-000000000002"), "piotr@polsteel.example",
            UUID.fromString("20000000-0000-4000-8000-000000000003"), "lena@baltic-coils.example",
            UUID.fromString("20000000-0000-4000-8000-000000000004"), "mark@northbank.example",
            UUID.fromString("20000000-0000-4000-8000-000000000005"), "ops@efsp.example");

    public static void main(String[] args) throws Exception {
        var directory = privateDirectory();
        var random = new SecureRandom();
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072, random);
        var pair = generator.generateKeyPair();
        var publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        var encoder = new BCryptPasswordEncoder(12, random);
        var hashes = new StringBuilder();
        var logins = new StringBuilder();
        for (var user : USERS.entrySet()) {
            var bytes = new byte[32];
            random.nextBytes(bytes);
            var password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            hashes.append(user.getKey()).append('=').append(encoder.encode(password)).append('\n');
            logins.append(user.getValue()).append('\t').append(password).append('\n');
        }

        // Only the operator reads demo-logins.tsv. Never mount the entire directory.
        writePrivate(directory.resolve("user-private.pk8"), pair.getPrivate().getEncoded());
        writePrivate(directory.resolve("user-public.keys"), ("user-1 " + publicKey + "\n").getBytes(UTF_8));
        writePrivate(directory.resolve("demo-hashes.properties"), hashes.toString().getBytes(UTF_8));
        writePrivate(directory.resolve("demo-logins.tsv"), logins.toString().getBytes(UTF_8));
        System.out.println("Created user signing material and five demo logins. Keep demo-logins.tsv private.");
    }

    private static void writePrivate(Path file, byte[] contents) throws IOException {
        var permissions = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
        try (var channel = Files.newByteChannel(file, Set.of(CREATE_NEW, WRITE), permissions)) {
            var data = ByteBuffer.wrap(contents);
            while (data.hasRemaining()) {
                channel.write(data);
            }
        }
    }

    private static Path privateDirectory() throws IOException {
        var value = System.getenv("EFSP_AUTH_DIR");
        if (value == null || !Path.of(value).isAbsolute()) {
            throw new IllegalArgumentException("Set EFSP_AUTH_DIR to an absolute path outside the checkout");
        }
        var dir = Path.of(value).toRealPath();
        if (dir.startsWith(Path.of("").toRealPath()) ||
                !Files.getPosixFilePermissions(dir).equals(PosixFilePermissions.fromString("rwx------"))) {
            throw new IllegalArgumentException("Use a private directory (0700) outside the checkout");
        }
        try (var contents = Files.list(dir)) {
            if (contents.findAny().isPresent()) {
                throw new IllegalArgumentException("EFSP_AUTH_DIR must be empty");
            }
        }
        return dir;
    }
}
