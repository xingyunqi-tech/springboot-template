package tech.xingyunqi.template.platform.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** 约定 §7：按 {@code TRUSTED_PROXIES}（层数或 CIDR 列表）从 {@code X-Forwarded-For} 右起取客户端 IP；IPv6 主体取 /64。 */
public final class ClientIps {

    private final int hops;
    private final List<Cidr> trusted;

    public ClientIps(String trustedProxies) {
        String text = trustedProxies.strip();
        if (text.isEmpty() || text.chars().allMatch(Character::isDigit)) {
            this.hops = text.isEmpty() ? 0 : Integer.parseInt(text);
            this.trusted = List.of();
        } else {
            this.hops = -1;
            this.trusted = Arrays.stream(text.split(","))
                    .map(String::strip)
                    .filter(s -> !s.isEmpty())
                    .map(Cidr::parse)
                    .toList();
        }
    }

    public String resolve(HttpServletRequest request) {
        List<String> chain = new ArrayList<>();
        chain.add(request.getRemoteAddr());
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null) {
            String[] parts = forwarded.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String part = parts[i].strip();
                if (!part.isEmpty()) {
                    chain.add(part);
                }
            }
        }
        if (hops >= 0) {
            return chain.get(Math.min(hops, chain.size() - 1));
        }
        for (String address : chain) {
            if (trusted.stream().noneMatch(cidr -> cidr.contains(address))) {
                return address;
            }
        }
        return chain.get(chain.size() - 1);
    }

    /** 限流主体：{@code ip:{IPv4}} 或 {@code ip:{IPv6 /64}}。 */
    public static String subject(String ip) {
        InetAddress address = parse(ip);
        if (address instanceof Inet6Address) {
            byte[] bytes = address.getAddress();
            for (int i = 8; i < bytes.length; i++) {
                bytes[i] = 0;
            }
            return "ip:" + format(bytes) + "/64";
        }
        return "ip:" + (address == null ? ip : address.getHostAddress());
    }

    static @Nullable InetAddress parse(String ip) {
        if (ip.isEmpty() || (ip.indexOf(':') < 0 && !ip.matches("^[0-9.]+$"))) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(ip);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** RFC 5952 文本形式。 */
    static String format(byte[] bytes) {
        int[] hextets = new int[8];
        for (int i = 0; i < 8; i++) {
            hextets[i] = ((bytes[2 * i] & 0xff) << 8) | (bytes[2 * i + 1] & 0xff);
        }
        int bestStart = -1;
        int bestLength = 0;
        for (int i = 0; i < 8; ) {
            if (hextets[i] != 0) {
                i++;
                continue;
            }
            int start = i;
            while (i < 8 && hextets[i] == 0) {
                i++;
            }
            if (i - start > bestLength) {
                bestStart = start;
                bestLength = i - start;
            }
        }
        if (bestLength < 2) {
            bestStart = -1;
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == bestStart) {
                text.append("::");
                i += bestLength - 1;
                continue;
            }
            if (!text.isEmpty() && text.charAt(text.length() - 1) != ':') {
                text.append(':');
            }
            text.append(Integer.toHexString(hextets[i]));
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }

    record Cidr(byte[] network, int prefix) {

        static Cidr parse(String text) {
            int slash = text.indexOf('/');
            InetAddress address = ClientIps.parse(slash < 0 ? text : text.substring(0, slash));
            if (address == null) {
                throw new IllegalArgumentException("TRUSTED_PROXIES contains an invalid address: " + text);
            }
            int bits = address instanceof Inet4Address ? 32 : 128;
            int prefix = slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1));
            if (prefix < 0 || prefix > bits) {
                throw new IllegalArgumentException("TRUSTED_PROXIES contains an invalid prefix: " + text);
            }
            return new Cidr(address.getAddress(), prefix);
        }

        boolean contains(String ip) {
            InetAddress address = ClientIps.parse(ip);
            if (address == null || address.getAddress().length != network.length) {
                return false;
            }
            byte[] bytes = address.getAddress();
            for (int bit = 0; bit < prefix; bit++) {
                int mask = 0x80 >> (bit % 8);
                if ((bytes[bit / 8] & mask) != (network[bit / 8] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }
}
