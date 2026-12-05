package tech.xingyunqi.template.platform.web;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析 {@code 1MiB}、{@code 512KiB}、{@code 2MB}、{@code 1024} 形式的字节数；单位均按 1024 进位。 */
public final class ByteSizes {

    private static final Pattern SIZE = Pattern.compile("^(\\d+)\\s*([KMG]?)(I?B)?$");

    private ByteSizes() {}

    public static long parse(String text) {
        Matcher matcher = SIZE.matcher(text.strip().toUpperCase(Locale.ROOT));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid byte size \"" + text + "\"; expected e.g. 1MiB");
        }
        long value = Long.parseLong(matcher.group(1));
        int shift = switch (matcher.group(2)) {
            case "K" -> 10;
            case "M" -> 20;
            case "G" -> 30;
            default -> 0;
        };
        return Math.multiplyExact(value, 1L << shift);
    }
}
