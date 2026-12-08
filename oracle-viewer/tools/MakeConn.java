import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes one encrypted connection file ("conn-&lt;customer&gt;.qvc") for a customer.
 *
 * The envelope and key material match
 * app/src/main/java/com/micropos/qviewer/ConnectionProfile.java exactly; keep
 * the two KEY_MATERIAL strings identical or the app cannot read the file.
 *
 * Usage:
 *   javac -d tools/build tools/MakeConn.java
 *   java -cp tools/build MakeConn --customer "محل النور" --host 192.168.1.20 \
 *        --port 1521 --sid xe --user s2026 --password s \
 *        [--branch "فرع الجيزة"] [--year S2026] [--out file]
 *
 * One file per branch: the app saves each file as its own connection and
 * switches between them, so a customer with several stores loads one file
 * per store and keeps his fiscal years apart.
 *
 *   java -cp tools/build MakeConn --selftest
 */
public final class MakeConn {

    private static final String FORMAT = "qviewer-conn";
    private static final int VERSION = 1;

    /** Must match ConnectionProfile.KEY_MATERIAL in the app. */
    private static final String KEY_MATERIAL =
            "qviewer/conn/v1/9f3b7c1d5a2e6048b1c7d9f0a3e5b8c2-resala-tech-seed";

    private MakeConn() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parse(args);

        if (options.containsKey("selftest")) {
            selftest();
            return;
        }

        String customer = need(options, "customer");
        String branch = options.containsKey("branch") ? options.get("branch").trim() : "";
        String host = need(options, "host");
        String port = options.containsKey("port") ? options.get("port").trim() : "1521";
        String sid = need(options, "sid");
        String user = need(options, "user");
        String password = options.containsKey("password") ? options.get("password") : "";
        String year = options.containsKey("year") ? options.get("year").trim() : "";
        String issued = options.containsKey("issued")
                ? options.get("issued").trim()
                : new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());

        validate(host, port, sid, user, password);

        String payload = "{"
                + "\"app\":\"qviewer\","
                + "\"customer\":" + quote(customer) + ","
                + "\"branch\":" + quote(branch) + ","
                + "\"host\":" + quote(host) + ","
                + "\"port\":" + Integer.parseInt(port) + ","
                + "\"sid\":" + quote(sid) + ","
                + "\"user\":" + quote(user) + ","
                + "\"password\":" + quote(password) + ","
                + "\"year\":" + quote(year.toUpperCase(Locale.US)) + ","
                + "\"issued\":" + quote(issued)
                + "}";

        byte[] file = seal(payload);

        File target = options.containsKey("out")
                ? new File(options.get("out"))
                : new File(defaultName(customer, branch));
        if (target.getParentFile() != null && !target.getParentFile().exists()) {
            target.getParentFile().mkdirs();
        }
        FileOutputStream output = new FileOutputStream(target);
        try {
            output.write(file);
            output.flush();
        } finally {
            output.close();
        }

        System.out.println("customer : " + customer);
        if (branch.length() > 0) {
            System.out.println("branch   : " + branch);
        }
        System.out.println("server   : " + host + ":" + port + ":" + sid);
        System.out.println("user     : " + user);
        System.out.println("file     : " + target.getAbsolutePath()
                + " (" + file.length + " bytes)");
        System.out.println("The customer loads this file once with «تحميل بيانات الاتصال».");
    }

    /** Fails on the vendor's machine instead of on the customer's phone. */
    private static void validate(String host, String port, String sid, String user,
                                 String password) {
        if (!host.matches("(?i)[a-z0-9]([a-z0-9\\-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9\\-]{0,61}[a-z0-9])?)*")) {
            throw new IllegalArgumentException("host is not an IP address or host name: " + host);
        }
        int number;
        try {
            number = Integer.parseInt(port);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("port must be a number: " + port);
        }
        if (number < 1 || number > 65535) {
            throw new IllegalArgumentException("port out of range: " + port);
        }
        if (!sid.matches("[A-Za-z0-9_$#.]{1,40}")) {
            throw new IllegalArgumentException("sid is not a plain Oracle service name: " + sid);
        }
        if (!user.matches("[A-Za-z0-9_$#]{1,40}")) {
            throw new IllegalArgumentException("user is not a plain Oracle user name: " + user);
        }
        if (password.length() == 0 || password.length() > 128) {
            throw new IllegalArgumentException("password must be 1..128 characters");
        }
        for (int index = 0; index < password.length(); index++) {
            if (password.charAt(index) < 0x20 || password.charAt(index) == 0x7F) {
                throw new IllegalArgumentException("password contains a control character");
            }
        }
    }

    private static byte[] seal(String payload) throws Exception {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key(), "AES"),
                new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("qviewer-conn/" + VERSION).getBytes(StandardCharsets.UTF_8));
        byte[] data = cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8));

        return ("{\"fmt\":" + quote(FORMAT)
                + ",\"v\":" + VERSION
                + ",\"n\":" + quote(Base64.getEncoder().encodeToString(nonce))
                + ",\"d\":" + quote(Base64.getEncoder().encodeToString(data))
                + "}").getBytes(StandardCharsets.UTF_8);
    }

    private static String open(String envelope) throws Exception {
        int version = Integer.parseInt(field(envelope, "v"));
        byte[] nonce = Base64.getDecoder().decode(field(envelope, "n"));
        byte[] data = Base64.getDecoder().decode(field(envelope, "d"));

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key(), "AES"),
                new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("qviewer-conn/" + version).getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(data), StandardCharsets.UTF_8);
    }

    private static byte[] key() throws Exception {
        return MessageDigest.getInstance("SHA-256")
                .digest(KEY_MATERIAL.getBytes(StandardCharsets.UTF_8));
    }

    /** Round trip plus tamper detection, run before handing files to customers. */
    private static void selftest() throws Exception {
        String sample = "{\"app\":\"qviewer\",\"host\":\"192.168.100.57\"}";
        byte[] sealed = seal(sample);
        String envelope = new String(sealed, StandardCharsets.UTF_8);
        if (!sample.equals(open(envelope))) {
            throw new IllegalStateException("round trip mismatch");
        }

        byte[] tampered = sealed.clone();
        tampered[tampered.length - 6] ^= 0x01;
        boolean rejected = false;
        try {
            open(new String(tampered, StandardCharsets.UTF_8));
        } catch (Exception expected) {
            rejected = true;
        }
        if (!rejected) {
            throw new IllegalStateException("tampered file was accepted");
        }

        System.out.println("selftest OK: round trip and tamper detection");
    }

    /** Reads a string or number value without pulling in a JSON library. */
    private static String field(String json, String key) {
        String needle = "\"" + key + "\":";
        int start = json.indexOf(needle);
        if (start < 0) {
            throw new IllegalArgumentException("missing field: " + key);
        }
        start += needle.length();
        if (json.charAt(start) != '"') {
            int end = start;
            while (end < json.length() && "0123456789-".indexOf(json.charAt(end)) >= 0) {
                end++;
            }
            return json.substring(start, end);
        }
        start++;
        StringBuilder value = new StringBuilder();
        for (int index = start; index < json.length(); index++) {
            char letter = json.charAt(index);
            if (letter == '"') {
                return value.toString();
            }
            value.append(letter);
        }
        throw new IllegalArgumentException("unterminated string: " + key);
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char letter = value.charAt(index);
            if (letter == '"' || letter == '\\') {
                out.append('\\').append(letter);
            } else if (letter == '\n') {
                out.append("\\n");
            } else if (letter == '\r') {
                out.append("\\r");
            } else if (letter == '\t') {
                out.append("\\t");
            } else {
                out.append(letter);
            }
        }
        return out.append('"').toString();
    }

    private static String defaultName(String customer, String branch) {
        StringBuilder name = new StringBuilder("conn-").append(slug(customer));
        if (branch.length() > 0) {
            name.append('-').append(slug(branch));
        }
        return name.append(".qvc").toString();
    }

    /** File-name safe form of a customer or branch name. */
    private static String slug(String value) {
        StringBuilder name = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char letter = value.charAt(index);
            name.append(Character.isLetterOrDigit(letter) ? letter : '-');
        }
        return name.toString();
    }

    private static String need(Map<String, String> options, String key) {
        String value = options.get(key);
        if (value == null || value.trim().length() == 0) {
            throw new IllegalArgumentException("missing --" + key);
        }
        return value.trim();
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> options = new LinkedHashMap<String, String>();
        for (int index = 0; index < args.length; index++) {
            String arg = args[index];
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("unexpected argument: " + arg);
            }
            String name = arg.substring(2);
            String value;
            int equals = name.indexOf('=');
            if (equals >= 0) {
                value = name.substring(equals + 1);
                name = name.substring(0, equals);
            } else if (index + 1 < args.length && !args[index + 1].startsWith("--")) {
                value = args[++index];
            } else {
                value = "";
            }
            options.put(name, value);
        }
        return options;
    }
}
