package repository;

import model.TableInfo;
import model.Varint;
import util.BinaryUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class SQLiteParser {

    public int readPageSize(byte[] page) {
        int size = BinaryUtils.readUnsignedShort(page, 16);
        return size == 1 ? 65536 : size;
    }

    

    public int findRootPage(byte[] page, String tableName) {
        for (TableInfo t : readSchema(page)) {
            if (t.name().equals(tableName)) {
                return t.rootPageNum();
            }
        }
        throw new IllegalArgumentException("Table not found: " + tableName);
    }

    public List<TableInfo> readSchema(byte[] pageBytes) {
        List<TableInfo> tables = new ArrayList<>();

        int cellCount = readCellCount(pageBytes, 100);
        int pointerStart = 108;

        for (int i = 0; i < cellCount; i++) {
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, pointerStart + i * 2);
            tables.add(parseCell(pageBytes, cellOffset));
        }

        return tables;
    }

    public int readCellCount(byte[] page, int offset) {
        return BinaryUtils.readUnsignedShort(page, offset + 3);
    }

    private TableInfo parseCell(byte[] bytes, int offset) {
        int cursor = offset;

        Varint payload = readVarint(bytes, cursor);
        cursor += payload.length();

        Varint rowId = readVarint(bytes, cursor);
        cursor += rowId.length();

        int recordStart = cursor;

        Varint headerSize = readVarint(bytes, recordStart);
        int headerCursor = recordStart + headerSize.length();
        int bodyCursor = recordStart + (int) headerSize.value();

        List<Long> serialTypes = new ArrayList<>();

        while (headerCursor < recordStart + headerSize.value()) {
            Varint s = readVarint(bytes, headerCursor);
            serialTypes.add(s.value());
            headerCursor += s.length();
        }

        String type = null, name = null, tableName = null;
        int rootPage = 0;

        for (int i = 0; i < serialTypes.size(); i++) {
            long serial = serialTypes.get(i);
            int len = serialTypeLength(serial);
            byte[] field = BinaryUtils.slice(bytes, bodyCursor, len);

            switch (i) {
                case 0 -> type = readText(field, serial);
                case 1 -> name = readText(field, serial);
                case 2 -> tableName = readText(field, serial);
                case 3 -> rootPage = readInt(field, serial);
            }

            bodyCursor += len;
        }

        return new TableInfo(type, name, tableName, rootPage);
    }

    private static int serialTypeLength(long serialType) {
        return switch ((int) serialType) {
            case 0, 8, 9 -> 0;
            case 1 -> 1;
            case 2 -> 2;
            case 3 -> 3;
            case 4 -> 4;
            case 5 -> 6;
            case 6, 7 -> 8;
            default -> {
                if (serialType >= 12) {
                    yield (int)
                            ((serialType % 2 == 0) ? (serialType - 12) / 2 : (serialType - 13) / 2);
                }
                throw new IllegalArgumentException("Unsupported serial type: " + serialType);
            }
        };
    }

    private Varint readVarint(byte[] bytes, int offset) {
        long value = 0;

        for (int i = 0; i < 9; i++) {
            int b = Byte.toUnsignedInt(bytes[offset + i]);

            if (i == 8) return new Varint((value << 8) | b, 9);

            value = (value << 7) | (b & 0x7F);

            if ((b & 0x80) == 0) return new Varint(value, i + 1);
        }

        throw new IllegalStateException("Invalid varint");
    }

    private String readText(byte[] bytes, long serial) {
        if (serial < 13 || serial % 2 == 0) return null;
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private int readInt(byte[] bytes, long serial) {
        return switch ((int) serial) {
            case 0, 8 -> 0;
            case 9 -> 1;
            default -> BinaryUtils.readBigEndianInteger(bytes);
        };
    }
}