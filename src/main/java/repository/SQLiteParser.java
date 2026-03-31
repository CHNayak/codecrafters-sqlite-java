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

    public List<String> extractColumnValuesFromCell(byte[] page, List<Integer> RowPointer, int columnIndex) {
        List<String> result = new ArrayList<>();
        System.out.println("Extracting column values from cell for column index: " + columnIndex);
        
        for(int k = 0; k < RowPointer.size(); k++){
             int cellOffset = RowPointer.get(k);
             int cursor = cellOffset;

             Varint payloadLength = readVarint(page, cursor);
             cursor += payloadLength.length();

             Varint rowId = readVarint(page, cursor);
             cursor += rowId.length();



            
            int recordStart = cursor;
            Varint header = readVarint(page, cursor);
            int headerCursor = recordStart + header.length();
                       
            int bodyCursor = recordStart + (int) header.value();

            List<Long> serialTypes = new ArrayList<>();

            System.out.println("header value: " + header.value() + ", header length: " + header.length() + ", record start: " + recordStart );

            while (headerCursor < recordStart + header.value()) {
                Varint s = readVarint(page, headerCursor);
                serialTypes.add(s.value());
                headerCursor += s.length();
                
            }

               

            for (int j = 0; j < serialTypes.size(); j++) {
                long serial = serialTypes.get(j);
                int len = serialTypeLength(serial);
                byte[] field = BinaryUtils.slice(page, bodyCursor, len);

                if(j == columnIndex-1){
                    System.out.println("INIF Extracting value for column index " + columnIndex + " with serial type " + serial);
                    if(serial <12){
                        result.add(readText(field, serial));
                        }
                    else{
                    result.add(readText(field, serial));
                }
                    break;
                }

                bodyCursor += len;
            }
        }

        

        return result;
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

        String type = null, name = null, tableName = null,Sqltext = null;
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
                case 4 -> Sqltext = readText(field, serial);
            }

            bodyCursor += len;
        }
       // System.out.println("Parsed TableInfo: type=" + type + ", name=" + name + ", tableName=" + tableName + ", rootPage=" + rootPage+", Sqltext="+Sqltext);

        return new TableInfo(type, name, tableName, rootPage, Sqltext);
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