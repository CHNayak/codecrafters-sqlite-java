
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList; 
import java.util.Collections; 
import java.util.List;    

public class Main {
    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Missing <database path> and <command>");
            return;
        }

        String databaseFilePath = args[0];
        String command = args[1];

        switch (command) {
            case ".dbinfo" -> {
                try {
                    byte[] firstPage = readFirstPage(databaseFilePath);
                    int pageSize = readPageSize(firstPage);
                    int numberOfTables = readSchemaTableCount(firstPage);
                    System.out.println("database page size: " + pageSize);
                    System.out.println("number of tables: " + numberOfTables);
                } catch (IOException e) {
                    System.out.println("Error reading file: " + e.getMessage());
                }
            }
            case ".tables" -> {
                try {
                    byte[] firstPage = readFirstPage(databaseFilePath);
                    List<String> tableNames = readUserTableNames(firstPage);
                    System.out.println(String.join(" ", tableNames));
                } catch (IOException e) {
                    System.out.println("Error reading file: " + e.getMessage());
                }
            }
            default -> System.out.println("Missing or invalid command passed: " + command);
        }
    }

    private static byte[] readFirstPage(String databaseFilePath) throws IOException {
        try (FileInputStream databaseFile = new FileInputStream(databaseFilePath)) {
            byte[] headerBytes = databaseFile.readNBytes(18);
            short pageSizeSigned = ByteBuffer.wrap(headerBytes, 16, 2).getShort();
            int pageSize = Short.toUnsignedInt(pageSizeSigned);
            if (pageSize == 1) {
                pageSize = 65536;
            }

            byte[] firstPage = new byte[pageSize];
            System.arraycopy(headerBytes, 0, firstPage, 0, headerBytes.length);
            byte[] remainingBytes = databaseFile.readNBytes(pageSize - headerBytes.length);
            System.arraycopy(
                    remainingBytes, 0, firstPage, headerBytes.length, remainingBytes.length);
            return firstPage;
        }
    }

    private static int readPageSize(byte[] firstPage) {
        short pageSizeSigned = ByteBuffer.wrap(firstPage, 16, 2).getShort();
        int pageSize = Short.toUnsignedInt(pageSizeSigned);
        return pageSize == 1 ? 65536 : pageSize;
    }

      private static int readSchemaTableCount(byte[] firstPage) {
        return readCellCount(firstPage);
    }

    private static int readCellCount(byte[] firstPage) {
        return readUnsignedShort(firstPage, 103);
    }
    
     private static int readUnsignedShort(byte[] bytes, int offset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(bytes, offset, 2).getShort());
    }

     private static List<String> readUserTableNames(byte[] firstPage) {
        List<TableInfo> tableInfos = readTableInfoFromFirstPage(firstPage);
        List<String> tableNames = new ArrayList<>();

       /*  for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = readUnsignedShort(firstPage, cellPointerOffset);
           // System.out.println(cellOffset);
            String tableName = readTableNameFromCell(firstPage, cellOffset);
            if (!tableName.startsWith("sqlite_")) {
                tableNames.add(tableName);
            }
        }*/
       tableInfos = readTableInfoFromFirstPage(firstPage);
         for(TableInfo tableInfo: tableInfos){
            if (!tableInfo.name.startsWith("sqlite_")) {
                tableNames.add(tableInfo.name);
            }
        }

        Collections.sort(tableNames);
        return tableNames;
    }

   private static List<TableInfo> readTableInfoFromFirstPage(byte[] pageBytes) {
        List<TableInfo> tableInfos = new ArrayList<>();
        int cellCount = readCellCount(pageBytes);
        int cellPointerArrayOffset = 108; // First page header (100) + leaf page header (8).

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = readUnsignedShort(pageBytes, cellPointerOffset);
            int cursor = cellOffset;

            Varint payloadLength = readVarint(pageBytes, cursor);
            cursor += payloadLength.length;

            Varint rowId = readVarint(pageBytes, cursor);
            cursor += rowId.length;

            int recordStart = cursor;
            Varint headerSize = readVarint(pageBytes, recordStart);
            int headerCursor = recordStart + headerSize.length;
            int bodyCursor = recordStart + (int) headerSize.value;

            List<Long> serialTypes = new ArrayList<>();
            while (headerCursor < recordStart + headerSize.value) {
                Varint serialType = readVarint(pageBytes, headerCursor);
                serialTypes.add(serialType.value);
                headerCursor += serialType.length;
            }

            String tableName = null;
            int pageNum = 0;
            for (int columnIndex = 0; columnIndex < serialTypes.size(); columnIndex++) {
                long serialType = serialTypes.get(columnIndex);
                int fieldLength = serialTypeLength(serialType);

                if (columnIndex == 2) {
                    tableName = new String(pageBytes, bodyCursor, fieldLength, StandardCharsets.UTF_8);
                }

                if (columnIndex == 3) {
                    pageNum = Integer.parseInt(new String(pageBytes, bodyCursor, fieldLength, StandardCharsets.UTF_8));
                }

                bodyCursor += fieldLength;
            }

            if (tableName != null) {
                tableInfos.add(new TableInfo(tableName, pageNum));
            }
        }

        return tableInfos;
    }

/*
    private static String readTableNameFromCell(byte[] pageBytes, int cellOffset) {
        int cursor = cellOffset;

        Varint payloadLength = readVarint(pageBytes, cursor);
        cursor += payloadLength.length;

        Varint rowId = readVarint(pageBytes, cursor);
        cursor += rowId.length;

        int recordStart = cursor;
        Varint headerSize = readVarint(pageBytes, recordStart);
        int headerCursor = recordStart + headerSize.length;
        int bodyCursor = recordStart + (int) headerSize.value;

        List<Long> serialTypes = new ArrayList<>();
        while (headerCursor < recordStart + headerSize.value) {
            Varint serialType = readVarint(pageBytes, headerCursor);
            serialTypes.add(serialType.value);
            headerCursor += serialType.length;
        }

        for (int columnIndex = 0; columnIndex < serialTypes.size(); columnIndex++) {
            long serialType = serialTypes.get(columnIndex);
            int fieldLength = serialTypeLength(serialType);

            if (columnIndex == 2) {
                return new String(pageBytes, bodyCursor, fieldLength, StandardCharsets.UTF_8);
            }

            bodyCursor += fieldLength;
        }

        throw new IllegalStateException("sqlite_schema row missing tbl_name");
    }
         */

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

     private static Varint readVarint(byte[] bytes, int offset) {
        long value = 0;

        for (int i = 0; i < 9; i++) {
            int currentByte = Byte.toUnsignedInt(bytes[offset + i]);
            if (i == 8) {
                value = (value << 8) | currentByte;
                return new Varint(value, 9);
            }

            value = (value << 7) | (currentByte & 0x7F);
            if ((currentByte & 0x80) == 0) {
                return new Varint(value, i + 1);
            }
        }

        throw new IllegalStateException("Invalid varint at offset " + offset);
    }

    private record Varint(long value, int length) {}
    private record TableInfo(String name,int pageNum) {}
  }
