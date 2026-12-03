import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Офлайн-инструмент выпуска лицензий QMDM (сторона ВЕНДОРА).
 *
 * <p><b>ВАЖНО.</b> Этот файл НЕ входит в боевой образ backend: приватный ключ не должен
 * попадать в продукт ({@code .clinerules/04-security-mdm.md} §4). Держите ключ и инструмент
 * в защищённом окружении вендора.
 *
 * <p><b>Запуск (Java 21, single-file):</b>
 * <pre>
 * java tools/license-issuer/LicenseIssuer.java --key private.pem \
 *   --license-id LIC-2026-0001 --customer "ТОО Ромашка" \
 *   --valid-from 2026-01-01 --valid-until 2027-01-01 \
 *   --max-subscribers 100 --fingerprint &lt;instanceId из панели&gt; \
 *   --features remote_control,geofence --out license.json
 * </pre>
 *
 * <p><b>Совместимость канонизации.</b> Формат строки подписи обязан совпадать с
 * {@code com.qmdm.license.LicenseCanonicalizer}. При изменении формата — менять оба места.
 */
public final class LicenseIssuer {

    /** Префикс формата — должен совпадать с LicenseCanonicalizer.PREFIX. */
    static final String PREFIX = "QMDM-LIC-v1";

    public static void main(String[] args) throws Exception {
        java.util.Map<String, String> a = parseArgs(args);
        if (a.containsKey("help") || a.isEmpty()) {
            printHelp();
            System.exit(a.isEmpty() ? 1 : 0);
        }

        String keyPath = required(a, "key");
        String licenseId = required(a, "license-id");
        String customer = required(a, "customer");
        String validFrom = required(a, "valid-from");
        String validUntil = required(a, "valid-until");
        int maxSubs = Integer.parseInt(required(a, "max-subscribers"));
        String fingerprint = a.getOrDefault("fingerprint", "");
        String featuresCsv = a.getOrDefault("features", "");
        String out = a.getOrDefault("out", "license.json");

        LocalDate from = LocalDate.parse(validFrom);
        LocalDate until = LocalDate.parse(validUntil);
        if (until.isBefore(from)) {
            throw new IllegalArgumentException("valid-until раньше valid-from");
        }
        if (maxSubs <= 0) {
            throw new IllegalArgumentException("max-subscribers должен быть > 0");
        }

        PrivateKey privateKey = readPrivateKey(Files.readString(Path.of(keyPath), StandardCharsets.UTF_8));

        String issuedAt = LocalDate.now().toString();
        String features = normalizeFeatures(featuresCsv);

        // Каноническая строка — ДОЛЖНА совпадать с серверной LicenseCanonicalizer.
        String canonical = PREFIX + "\n" + licenseId + "\n" + customer + "\n" + issuedAt + "\n"
                + validFrom + "\n" + validUntil + "\n" + maxSubs + "\n" + features + "\n" + fingerprint;

        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(privateKey);
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));
        String sig = Base64.getEncoder().encodeToString(signer.sign());

        String json = buildJson(licenseId, customer, issuedAt, validFrom, validUntil,
                maxSubs, features, fingerprint, sig);
        Files.writeString(Path.of(out), json, StandardCharsets.UTF_8);
        System.out.println("License written: " + out);
    }

    private static String buildJson(String licenseId, String customer, String issuedAt,
                                    String validFrom, String validUntil, int maxSubs,
                                    String featuresCsv, String fingerprint, String sig) {
        List<String> features = featuresCsv.isEmpty() ? List.of()
                : new ArrayList<>(List.of(featuresCsv.split(",")));
        StringBuilder fb = new StringBuilder("[");
        for (int i = 0; i < features.size(); i++) {
            if (i > 0) {
                fb.append(",");
            }
            fb.append('"').append(escape(features.get(i))).append('"');
        }
        fb.append("]");

        return "{\n"
                + "  \"v\": 1,\n"
                + "  \"claims\": {\n"
                + "    \"licenseId\": \"" + escape(licenseId) + "\",\n"
                + "    \"customer\": \"" + escape(customer) + "\",\n"
                + "    \"issuedAt\": \"" + escape(issuedAt) + "\",\n"
                + "    \"validFrom\": \"" + escape(validFrom) + "\",\n"
                + "    \"validUntil\": \"" + escape(validUntil) + "\",\n"
                + "    \"maxSubscribers\": " + maxSubs + ",\n"
                + "    \"features\": " + fb + ",\n"
                + "    \"instanceFingerprint\": \"" + escape(fingerprint) + "\"\n"
                + "  },\n"
                + "  \"sig\": \"" + sig + "\"\n"
                + "}\n";
    }

    /** Сортировка и нижний регистр — как в LicenseCanonicalizer.normalizedFeatures. */
    static String normalizeFeatures(String csv) {
        if (csv == null || csv.isBlank()) {
            return "";
        }
        List<String> list = new ArrayList<>();
        for (String f : csv.split(",")) {
            if (f != null && !f.isBlank()) {
                list.add(f.trim().toLowerCase(Locale.ROOT));
            }
        }
        list.sort(String::compareTo);
        return String.join(",", list);
    }

    private static PrivateKey readPrivateKey(String rawPem) throws Exception {
        String pem = rawPem;
        if (pem.contains("-----BEGIN")) {
            pem = pem.replaceAll("-----BEGIN [A-Z ]+-----", "")
                    .replaceAll("-----END [A-Z ]+-----", "")
                    .replaceAll("\\s", "");
        }
        byte[] der = Base64.getDecoder().decode(pem);
        return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    private static java.util.Map<String, String> parseArgs(String[] args) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                continue;
            }
            String name = arg.substring(2);
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                map.put(name, args[i + 1]);
                i++;
            } else {
                map.put(name, "");
            }
        }
        return map;
    }

    private static String required(java.util.Map<String, String> a, String name) {
        String v = a.get(name);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Не задан обязательный аргумент --" + name);
        }
        return v;
    }

    private static void printHelp() {
        System.out.println("QMDM license issuer (offline)");
        System.out.println("Обязательные: --key <private.pem> --license-id <id> --customer <name> "
                + "--valid-from <yyyy-MM-dd> --valid-until <yyyy-MM-dd> --max-subscribers <n>");
        System.out.println("Опциональные: --fingerprint <instanceId> --features a,b --out <file>");
    }
}
