package com.busbooking.service;

import com.busbooking.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Resolves the effective client IP address for rate limiting without DNS lookups
 * and without blindly trusting {@code X-Forwarded-For}.
 *
 * <p>{@code X-Forwarded-For} is inspected only when {@link HttpServletRequest#getRemoteAddr()}
 * matches an explicitly configured trusted proxy IP or CIDR block (IPv4 or IPv6).
 * When inspected, the forwarding chain is peeled right-to-left to stop at the
 * first untrusted valid numeric IP literal.</p>
 */
@Component
public class ClientIpResolver {

    public static final String X_FORWARDED_FOR_HEADER = "X-Forwarded-For";
    private static final String UNKNOWN_CLIENT = "unknown";

    private final List<IpCidr> trustedProxyCidrs;

    @Autowired
    public ClientIpResolver(RateLimitProperties properties) {
        this(properties != null ? properties.trustedProxies() : List.of());
    }

    public ClientIpResolver(List<String> trustedProxies) {
        List<IpCidr> parsed = new ArrayList<>();
        if (trustedProxies != null) {
            for (String entry : trustedProxies) {
                if (entry != null && !entry.isBlank()) {
                    parsed.add(IpCidr.parse(entry.trim()));
                }
            }
        }
        this.trustedProxyCidrs = List.copyOf(parsed);
    }

    public String resolve(HttpServletRequest request) {
        byte[] remoteBytes = parseNumericIpBytes(request.getRemoteAddr());
        if (remoteBytes == null) {
            String raw = request.getRemoteAddr();
            return (raw == null || raw.isBlank()) ? UNKNOWN_CLIENT : raw.trim();
        }

        String normalizedRemote = formatCanonical(remoteBytes);
        if (!isTrustedProxy(remoteBytes)) {
            return normalizedRemote;
        }

        List<String> forwardedChain = collectForwardedForEntries(request);
        // Walk right-to-left: skip trusted proxy hops, stop at first untrusted valid IP.
        for (int i = forwardedChain.size() - 1; i >= 0; i--) {
            byte[] candidate = parseNumericIpBytes(forwardedChain.get(i));
            if (candidate == null) {
                // Malformed token in the untrusted boundary: refuse to trust earlier entries.
                return normalizedRemote;
            }
            if (!isTrustedProxy(candidate)) {
                return formatCanonical(candidate);
            }
        }

        return normalizedRemote;
    }

    private boolean isTrustedProxy(byte[] ipBytes) {
        for (IpCidr cidr : trustedProxyCidrs) {
            if (cidr.matches(ipBytes)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> collectForwardedForEntries(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders(X_FORWARDED_FOR_HEADER);
        if (headers == null || !headers.hasMoreElements()) {
            return Collections.emptyList();
        }
        List<String> entries = new ArrayList<>();
        while (headers.hasMoreElements()) {
            String headerValue = headers.nextElement();
            if (headerValue != null && !headerValue.isBlank()) {
                for (String part : headerValue.split(",")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        entries.add(trimmed);
                    }
                }
            }
        }
        return entries;
    }

    private static String formatCanonical(byte[] normalizedBytes) {
        try {
            return InetAddress.getByAddress(normalizedBytes).getHostAddress();
        } catch (UnknownHostException ex) {
            return UNKNOWN_CLIENT;
        }
    }

    /**
     * Parses strictly numeric IPv4 or IPv6 literals into raw network-order bytes
     * without triggering DNS resolution. IPv4-mapped IPv6 addresses ({@code ::ffff:a.b.c.d})
     * are normalized to their 4-byte IPv4 representation.
     */
    static byte[] parseNumericIpBytes(String raw) {
        ParsedIp parsed = parseNumericIp(raw);
        return parsed == null ? null : parsed.normalizedBytes();
    }

    private static ParsedIp parseNumericIp(String raw) {
        if (raw == null) {
            return null;
        }
        String candidate = raw.trim();
        if (candidate.isEmpty()) {
            return null;
        }
        // Strip surrounding brackets on IPv6 literals if present (e.g. [::1])
        if (candidate.startsWith("[") && candidate.endsWith("]") && candidate.length() > 2) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        // Strip IPv6 zone ID if present (e.g. fe80::1%eth0)
        int zoneIndex = candidate.indexOf('%');
        if (zoneIndex > 0) {
            candidate = candidate.substring(0, zoneIndex);
        }

        if (candidate.indexOf(':') >= 0) {
            return parseIpv6Literal(candidate);
        }
        byte[] ipv4 = parseIpv4Literal(candidate);
        return ipv4 == null ? null : new ParsedIp(ipv4, false);
    }

    private static byte[] parseIpv4Literal(String s) {
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.length() > 3) {
                return null;
            }
            for (int c = 0; c < p.length(); c++) {
                char ch = p.charAt(c);
                if (ch < '0' || ch > '9') {
                    return null;
                }
            }
            if (p.length() > 1 && p.charAt(0) == '0') {
                return null;
            }
            int value = Integer.parseInt(p);
            if (value > 255) {
                return null;
            }
            bytes[i] = (byte) value;
        }
        return bytes;
    }

    private static ParsedIp parseIpv6Literal(String s) {
        // Validate allowed characters strictly so InetAddress never falls back to DNS.
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9')
                    || (ch >= 'a' && ch <= 'f')
                    || (ch >= 'A' && ch <= 'F');
            if (!hex && ch != ':' && ch != '.') {
                return null;
            }
        }
        int doubleColon = s.indexOf("::");
        if (doubleColon >= 0 && s.indexOf("::", doubleColon + 2) >= 0) {
            return null;
        }

        // Handle embedded trailing IPv4 (e.g. ::ffff:192.0.2.128)
        byte[] trailingIpv4 = null;
        String working = s;
        int lastColon = s.lastIndexOf(':');
        if (s.indexOf('.') >= 0) {
            if (lastColon < 0) {
                return null;
            }
            trailingIpv4 = parseIpv4Literal(s.substring(lastColon + 1));
            if (trailingIpv4 == null) {
                return null;
            }
            working = s.substring(0, lastColon + 1) + "0:0";
        }

        int[] hextets = new int[8];
        if (doubleColon >= 0) {
            String leftPart = working.substring(0, doubleColon);
            String rightPart = working.substring(doubleColon + 2);
            String[] left = leftPart.isEmpty() ? new String[0] : leftPart.split(":", -1);
            String[] right = rightPart.isEmpty() ? new String[0] : rightPart.split(":", -1);
            if (left.length + right.length >= 8) {
                return null;
            }
            for (int i = 0; i < left.length; i++) {
                int parsed = parseHextet(left[i]);
                if (parsed < 0) {
                    return null;
                }
                hextets[i] = parsed;
            }
            int rightOffset = 8 - right.length;
            for (int i = 0; i < right.length; i++) {
                int parsed = parseHextet(right[i]);
                if (parsed < 0) {
                    return null;
                }
                hextets[rightOffset + i] = parsed;
            }
        } else {
            String[] parts = working.split(":", -1);
            if (parts.length != 8) {
                return null;
            }
            for (int i = 0; i < 8; i++) {
                int parsed = parseHextet(parts[i]);
                if (parsed < 0) {
                    return null;
                }
                hextets[i] = parsed;
            }
        }

        byte[] bytes = new byte[16];
        for (int i = 0; i < 8; i++) {
            bytes[i * 2] = (byte) ((hextets[i] >>> 8) & 0xFF);
            bytes[i * 2 + 1] = (byte) (hextets[i] & 0xFF);
        }
        if (trailingIpv4 != null) {
            System.arraycopy(trailingIpv4, 0, bytes, 12, 4);
        }

        // Normalize IPv4-mapped IPv6 (::ffff:a.b.c.d / ::ffff:xxxx:xxxx) to 4-byte IPv4.
        if (isIpv4MappedIpv6(bytes)) {
            byte[] ipv4 = new byte[4];
            System.arraycopy(bytes, 12, ipv4, 0, 4);
            return new ParsedIp(ipv4, true);
        }
        return new ParsedIp(bytes, false);
    }

    private record ParsedIp(byte[] normalizedBytes, boolean ipv4MappedIpv6) {}

    private static int parseHextet(String part) {
        if (part.isEmpty() || part.length() > 4) {
            return -1;
        }
        return Integer.parseInt(part, 16);
    }

    private static boolean isIpv4MappedIpv6(byte[] b) {
        if (b.length != 16) {
            return false;
        }
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return b[10] == (byte) 0xFF && b[11] == (byte) 0xFF;
    }

    record IpCidr(byte[] networkBytes, int prefixBits) {
        static IpCidr parse(String raw) {
            int slash = raw.indexOf('/');
            String ipPart = slash >= 0 ? raw.substring(0, slash).trim() : raw;
            ParsedIp parsed = parseNumericIp(ipPart);
            if (parsed == null) {
                throw new IllegalArgumentException("Invalid trusted proxy IP/CIDR entry: " + raw);
            }
            byte[] ipBytes = parsed.normalizedBytes();
            if (slash < 0) {
                return new IpCidr(ipBytes, ipBytes.length * 8);
            }

            String bitsPart = raw.substring(slash + 1).trim();
            int rawPrefixBits;
            try {
                rawPrefixBits = Integer.parseInt(bitsPart);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Invalid CIDR prefix length in entry: " + raw, ex);
            }

            if (parsed.ipv4MappedIpv6()) {
                // RFC 4291 maps IPv4 into bits 96..127 of an IPv4-mapped IPv6 prefix.
                // Reject /0../95 explicitly so entries like ::ffff:10.0.0.0/24 are never
                // silently misinterpreted as IPv4 /24.
                if (rawPrefixBits < 96 || rawPrefixBits > 128) {
                    throw new IllegalArgumentException(
                            "IPv4-mapped IPv6 CIDR prefix length must be between 96 and 128: " + raw
                    );
                }
                return new IpCidr(ipBytes, rawPrefixBits - 96);
            }

            int maxBits = ipBytes.length * 8;
            if (rawPrefixBits < 0 || rawPrefixBits > maxBits) {
                throw new IllegalArgumentException("CIDR prefix length out of range for entry: " + raw);
            }
            return new IpCidr(ipBytes, rawPrefixBits);
        }

        boolean matches(byte[] candidate) {
            if (candidate.length != networkBytes.length) {
                return false;
            }
            int fullBytes = prefixBits / 8;
            int remainingBits = prefixBits % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != networkBytes[i]) {
                    return false;
                }
            }
            if (remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                return (candidate[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
            }
            return true;
        }
    }
}
