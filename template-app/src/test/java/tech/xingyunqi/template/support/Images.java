package tech.xingyunqi.template.support;

import java.util.Arrays;

/** 按文件头识别类型所需的最小样本。 */
public final class Images {

    private Images() {}

    public static byte[] png(int size) {
        byte[] bytes = Arrays.copyOf(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, size);
        for (int i = 8; i < size; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }
}
