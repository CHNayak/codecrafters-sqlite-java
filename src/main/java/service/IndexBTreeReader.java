package service;

import model.Varint;
import repository.DatabaseFile;
import repository.DatabaseFileReader;
import repository.SQLiteParser;
import util.BinaryUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class IndexBTreeReader {

    private final DatabaseFileReader fileReader;
    private final SQLiteParser parser;

    public IndexBTreeReader(DatabaseFileReader fileReader, SQLiteParser parser) {
        this.fileReader = fileReader;
        this.parser = parser;
    }

    public List<Long> readMatchingRowIdsFromIndex(
            DatabaseFile databaseFile, int pageNumber, String expectedValue) throws IOException {
        byte[] pageBytes = fileReader.readPage(databaseFile, pageNumber);
        int pageHeaderOffset = pageNumber == 1 ? 100 : 0;
        int pageType = Byte.toUnsignedInt(pageBytes[pageHeaderOffset]);

        if (pageType == 0x0A) {
            return readMatchingRowIdsFromLeafIndexPage(pageBytes, pageHeaderOffset, expectedValue);
        }

        if (pageType == 0x02) {
            return readMatchingRowIdsFromInteriorIndexPage(
                    databaseFile, pageBytes, pageHeaderOffset, expectedValue);
        }

        throw new IllegalArgumentException("Unsupported index page type: " + pageType);
    }

    private List<Long> readMatchingRowIdsFromLeafIndexPage(
            byte[] pageBytes, int pageHeaderOffset, String expectedValue) {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 8;
        List<Long> rowIds = new ArrayList<>();

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            IndexRecord indexRecord = readLeafIndexRecord(pageBytes, cellOffset);
            int comparison = indexRecord.key.compareTo(expectedValue);

            if (comparison < 0) {
                continue;
            }
            if (comparison > 0) {
                break;
            }

            rowIds.add(indexRecord.rowId);
        }

        return rowIds;
    }

    private List<Long> readMatchingRowIdsFromInteriorIndexPage(
            DatabaseFile databaseFile, byte[] pageBytes, int pageHeaderOffset, String expectedValue)
            throws IOException {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 12;
        List<Long> rowIds = new ArrayList<>();

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            int leftChildPageNumber = BinaryUtils.readUnsignedInt(pageBytes, cellOffset);
            InteriorIndexCell interiorCell = readInteriorIndexCell(pageBytes, cellOffset);
            int comparison = compareIndexKey(interiorCell.key, expectedValue);

            if (comparison >= 0) {
                rowIds.addAll(
                        readMatchingRowIdsFromIndex(
                                databaseFile, leftChildPageNumber, expectedValue));
            }
            if (comparison == 0) {
                rowIds.add(interiorCell.rowId);
            }
            if (comparison > 0) {
                return rowIds;
            }
        }

        int rightMostPageNumber = BinaryUtils.readUnsignedInt(pageBytes, pageHeaderOffset + 8);
        rowIds.addAll(
                readMatchingRowIdsFromIndex(databaseFile, rightMostPageNumber, expectedValue));
        return rowIds;
    }

    private int compareIndexKey(String indexKey, String expectedValue) {
        if (indexKey == null) {
            return -1;
        }
        return indexKey.compareTo(expectedValue);
    }

    private IndexRecord readLeafIndexRecord(byte[] pageBytes, int cellOffset) {
        IndexCellPayload payload = readIndexCellPayload(pageBytes, cellOffset);
        return new IndexRecord(readIndexKey(payload), readIndexRowId(payload));
    }

    private InteriorIndexCell readInteriorIndexCell(byte[] pageBytes, int cellOffset) {
        int payloadOffset = cellOffset + 4;
        IndexCellPayload payload = readIndexCellPayload(pageBytes, payloadOffset);
        return new InteriorIndexCell(
                BinaryUtils.readUnsignedInt(pageBytes, cellOffset),
                readIndexKey(payload),
                readIndexRowId(payload));
    }

    private IndexCellPayload readIndexCellPayload(byte[] pageBytes, int cellOffset) {
        Varint payloadLength = parser.readVarint(pageBytes, cellOffset);
        RecordPayload payload = readRecordPayload(pageBytes, cellOffset + payloadLength.length());
        return new IndexCellPayload(payloadLength.value(), payload.serialTypes, payload.fields);
    }

    private RecordPayload readRecordPayload(byte[] pageBytes, int recordStart) {
        Varint headerSize = parser.readVarint(pageBytes, recordStart);
        int headerCursor = recordStart + headerSize.length();
        int bodyCursor = recordStart + (int) headerSize.value();

        List<Long> serialTypes = new ArrayList<>();
        while (headerCursor < recordStart + headerSize.value()) {
            Varint serialType = parser.readVarint(pageBytes, headerCursor);
            serialTypes.add(serialType.value());
            headerCursor += serialType.length();
        }

        List<byte[]> fields = new ArrayList<>();
        for (long serialType : serialTypes) {
            int fieldLength = parser.serialTypeLength(serialType);
            fields.add(BinaryUtils.slice(pageBytes, bodyCursor, fieldLength));
            bodyCursor += fieldLength;
        }

        return new RecordPayload(serialTypes, fields);
    }

    private String readIndexKey(IndexCellPayload payload) {
        return readTextValue(payload.fields.get(0), payload.serialTypes.get(0));
    }

    private long readIndexRowId(IndexCellPayload payload) {
        int lastFieldIndex = payload.fields.size() - 1;
        return readLongValue(
                payload.fields.get(lastFieldIndex), payload.serialTypes.get(lastFieldIndex));
    }

    private String readTextValue(byte[] fieldBytes, long serialType) {
        if (serialType < 13 || serialType % 2 == 0) {
            return null;
        }
        return new String(fieldBytes, StandardCharsets.UTF_8);
    }

    private long readLongValue(byte[] fieldBytes, long serialType) {
        return switch ((int) serialType) {
            case 0, 8 -> 0L;
            case 1, 2, 3, 4, 5, 6 -> readBigEndianLong(fieldBytes);
            case 9 -> 1L;
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported integer serial type: " + serialType);
        };
    }

    private long readBigEndianLong(byte[] bytes) {
        long value = 0;
        for (byte currentByte : bytes) {
            value = (value << 8) | Byte.toUnsignedInt(currentByte);
        }
        return value;
    }

    private record IndexCellPayload(long payloadLength, List<Long> serialTypes, List<byte[]> fields) {}

    private record IndexRecord(String key, long rowId) {}

    private record InteriorIndexCell(int leftChildPageNumber, String key, long rowId) {}

    private record RecordPayload(List<Long> serialTypes, List<byte[]> fields) {}
}
