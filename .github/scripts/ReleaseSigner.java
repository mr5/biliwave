import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Base64;
import java.util.Properties;

// Run with JDK 17 on a clean signing runner. Never load the project build or expose passwords in argv.
class ReleaseSigner {
    private static String required(Properties values, String key) {
        String value = values.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected apksigner and two unsigned APKs");
        var decoder = Base64.getMimeDecoder();
        var config = new Properties();
        config.load(new ByteArrayInputStream(decoder.decode(System.getenv("SIGNING_PROPERTIES"))));
        var key = Files.createTempFile("release-", ".jks",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try {
            Files.write(key, decoder.decode(System.getenv("SIGN_KEY")));
            for (int i = 1; i < args.length; i++) {
                var apk = Path.of(args[i]);
                var command = new ProcessBuilder(args[0], "sign", "--ks", key.toString(),
                        "--ks-key-alias", required(config, "releaseKeyAlias"),
                        "--ks-pass", "env:STORE_PASS", "--key-pass", "env:KEY_PASS",
                        "--v4-signing-enabled", "false", "--out", Path.of("dist", apk.getFileName().toString()).toString(),
                        apk.toString());
                var env = command.environment();
                env.remove("SIGN_KEY");
                env.remove("SIGNING_PROPERTIES");
                env.put("STORE_PASS", required(config, "releaseStorePassword"));
                env.put("KEY_PASS", required(config, "releaseKeyPassword"));
                if (command.inheritIO().start().waitFor() != 0) throw new IllegalStateException("Signing failed");
            }
        } finally {
            Files.deleteIfExists(key);
        }
    }
}
