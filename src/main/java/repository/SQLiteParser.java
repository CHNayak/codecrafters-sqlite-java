package repository;

import model.LeafTableCell;
import model.TableInfo;
import model.TableRecord;
import model.Varint;
import model.WhereClause;
import util.BinaryUtils;
import model.ColumnDefinition;

import java.io.FileInputStream;
import java.io.IOException;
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
                    
                    if(serial <12){
                        result.add(Integer.toString(readInt(field, serial) ));
                        }
                    else{
                    result.add(readText(field, serial));
                }
                    break;
                }

                bodyCursor += len;
            }
        }

        
       //System.out.println("Extracted column values: " + result);    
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

 private  TableRecord readTableRecord(
            byte[] pageBytes, int cellOffset, List<ColumnDefinition> columnDefinitions) {
        LeafTableCell cell = readLeafTableCell(pageBytes, cellOffset);
        List<String> values = new ArrayList<>();
        for (int columnIndex = 0; columnIndex < cell.serialTypes().size(); columnIndex++) {
            values.add(readColumnValue(cell, columnIndex, columnDefinitions.get(columnIndex)));
        }

        return new TableRecord(cell.rowId(), values);
    }

    
    public  LeafTableCell readLeafTableCell(byte[] pageBytes, int cellOffset) {
        int cursor = cellOffset;

        Varint payloadLength = readVarint(pageBytes, cursor);
        cursor += payloadLength.length();

        Varint rowId = readVarint(pageBytes, cursor);
        cursor += rowId.length();

        int recordStart = cursor;
        Varint headerSize = readVarint(pageBytes, recordStart);
        int headerCursor = recordStart + headerSize.length();
        int bodyCursor = recordStart + (int) headerSize.value();

        List<Long> serialTypes = new ArrayList<>();
        while (headerCursor < recordStart + headerSize.value()) {
            Varint serialType = readVarint(pageBytes, headerCursor);
            serialTypes.add(serialType.value());
            headerCursor += serialType.length();
        }

        List<byte[]> fields = new ArrayList<>();
        for (long serialType : serialTypes) {
            int fieldLength = serialTypeLength(serialType);
            fields.add(BinaryUtils.slice(pageBytes, bodyCursor, fieldLength));
            bodyCursor += fieldLength;
        }

        return new LeafTableCell(payloadLength.value(), rowId.value(), serialTypes, fields);
    }

     private  String readColumnValue(
            LeafTableCell cell, int columnIndex, ColumnDefinition columnDefinition) {
        byte[] fieldBytes = cell.fields().get(columnIndex);
        long serialType = cell.serialTypes().get(columnIndex);
        return switch ((int) serialType) {
            case 0 -> columnDefinition.isIntegerPrimaryKey() ? Long.toString(cell.rowId()) : "";
            case 1, 2, 3, 4, 5, 6 -> Integer.toString(BinaryUtils.readBigEndianInteger(fieldBytes));
            case 8 -> "0";
            case 9 -> "1";
            default -> {
                if (serialType >= 13 && serialType % 2 == 1) {
                    yield new String(fieldBytes, StandardCharsets.UTF_8);
                }
                if (serialType >= 12 && serialType % 2 == 0) {
                    yield new String(fieldBytes, StandardCharsets.UTF_8);
                }
                throw new IllegalArgumentException(
                        "Unsupported column serial type: "
                                + serialType
                                + " for rowid "
                                + cell.rowId());
            }
        };
    }

 public  List<String> readColumnValues(
            List<TableRecord> tableRecords,
            List<Integer> columnIndexes,
            Integer filterColumnIndex,
            WhereClause whereClause) {
        List<String> rows = new ArrayList<>();

        for (TableRecord tableRecord : tableRecords) {
            if (whereClause != null
                    && !tableRecord
                            .values()
                            .get(filterColumnIndex)
                            .equals(whereClause.expectedValue())) {
                continue;
            }

            List<String> rowValues = new ArrayList<>();
            for (int columnIndex : columnIndexes) {
                rowValues.add(tableRecord.values().get(columnIndex));
            }
            rows.add(String.join("|", rowValues));
        }

        return rows;
    }


 private static byte[] readPage(String databaseFilePath, int pageSize, int pageNumber)
            throws IOException {
        try (FileInputStream databaseFile = new FileInputStream(databaseFilePath)) {
            long pageOffset = (long) (pageNumber - 1) * pageSize;
            databaseFile.skipNBytes(pageOffset);
            return databaseFile.readNBytes(pageSize);
        }
    }

    public  List<TableRecord> readTableRecords(
            String databaseFilePath,
            int pageSize,
            int pageNumber,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        byte[] pageBytes = readPage(databaseFilePath, pageSize, pageNumber);
        int pageHeaderOffset = pageNumber == 1 ? 100 : 0;
        int pageType = Byte.toUnsignedInt(pageBytes[pageHeaderOffset]);

        if (pageType == 0x0D) {
            return readLeafTableRecords(pageBytes, pageHeaderOffset, columnDefinitions);
        }

        if (pageType == 0x05) {
            return readInteriorTableRecords(
                    databaseFilePath, pageSize, pageBytes, pageHeaderOffset, columnDefinitions);
        }

        throw new IllegalArgumentException("Unsupported table page type: " + pageType);
    }

    private  List<TableRecord> readLeafTableRecords(
            byte[] pageBytes, int pageHeaderOffset, List<ColumnDefinition> columnDefinitions) {
        int cellCount = readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 8;
        List<TableRecord> tableRecords = new ArrayList<>();

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            tableRecords.add(readTableRecord(pageBytes, cellOffset, columnDefinitions));
        }

        return tableRecords;
    }

    private  List<TableRecord> readInteriorTableRecords(
            String databaseFilePath,
            int pageSize,
            byte[] pageBytes,
            int pageHeaderOffset,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        int cellCount = readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 12;
        List<TableRecord> tableRecords = new ArrayList<>();

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            int leftChildPageNumber = BinaryUtils.readUnsignedInt(pageBytes, cellOffset);
            tableRecords.addAll(
                    readTableRecords(
                            databaseFilePath, pageSize, leftChildPageNumber, columnDefinitions));
        }

        int rightMostPointerOffset = pageHeaderOffset + 8;
        int rightMostPageNumber = BinaryUtils.readUnsignedInt(pageBytes, rightMostPointerOffset);
        tableRecords.addAll(
                readTableRecords(
                        databaseFilePath, pageSize, rightMostPageNumber, columnDefinitions));
        return tableRecords;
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

    public Varint readVarint(byte[] bytes, int offset) {
        long value = 0;

        for (int i = 0; i < 9; i++) {
            int b = Byte.toUnsignedInt(bytes[offset + i]);

            if (i == 8) return new Varint((value << 8) | b, 9);

            value = (value << 7) | (b & 0x7F);

            if ((b & 0x80) == 0) return new Varint(value, i + 1);
        }

        throw new IllegalStateException("Invalid varint");
    }

    public String readText(byte[] bytes, long serial) {
        if (serial < 13 || serial % 2 == 0) return null;
        return new String(bytes, StandardCharsets.UTF_8);
    }

  

    public int readInt(byte[] bytes, long serial) {
        return switch ((int) serial) {
            case 0, 8 -> 0;
            case 9 -> 1;
            default -> BinaryUtils.readBigEndianInteger(bytes);
        };
    }
}

 