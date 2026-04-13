package util;

import java.nio.ByteBuffer;

public class BinaryUtils {

    public static int readUnsignedShort(byte[] bytes, int offset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(bytes, offset, 2).getShort());
    }

      public static int readUnsignedInt(byte[] bytes, int offset) {
        return ByteBuffer.wrap(bytes, offset, 4).getInt();
    }

    public static int readBigEndianInteger(byte[] bytes) {
        int val = 0;
        for (byte b : bytes) {
            val = (val << 8) | Byte.toUnsignedInt(b);
        }
        return val;
    }

    public static byte[] slice(byte[] bytes, int offset, int length) {
        byte[] out = new byte[length];
        System.arraycopy(bytes, offset, out, 0, length);
        return out;
    }
}