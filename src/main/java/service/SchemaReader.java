package service;

import model.ColumnDefinition;
import model.LeafTableCell;
import model.SchemaRecord;
import repository.SQLiteParser;
import util.BinaryUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SchemaReader {

    private final SQLiteParser parser;

    public SchemaReader(SQLiteParser parser) {
        this.parser = parser;
    }

    public SchemaRecord readSchemaRecord(byte[] firstPage, String tableName) {
        int cellCount = parser.readCellCount(firstPage, 100);

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = 108 + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(firstPage, cellPointerOffset);
            SchemaRecord record = readSchemaRecord(firstPage, cellOffset);
            if (record.tblName().equals(tableName)) {
                return record;
            }
        }

        throw new IllegalArgumentException("Table not found: " + tableName);
    }

    public List<ColumnDefinition> parseColumnDefinitions(String createTableSql) {
        int openParenIndex = createTableSql.indexOf('(');
        int closeParenIndex = createTableSql.lastIndexOf(')');
        String columnDefinitions = createTableSql.substring(openParenIndex + 1, closeParenIndex);
        String[] definitions = columnDefinitions.split(",");
        List<ColumnDefinition> parsedColumns = new ArrayList<>();

        for (String definition : definitions) {
            String trimmedDefinition = definition.trim();
            if (trimmedDefinition.isEmpty()) {
                continue;
            }

            String normalizedDefinition = trimmedDefinition.toUpperCase(Locale.ROOT);
            if (normalizedDefinition.startsWith("PRIMARY KEY")
                    || normalizedDefinition.startsWith("FOREIGN KEY")
                    || normalizedDefinition.startsWith("UNIQUE")
                    || normalizedDefinition.startsWith("CHECK")
                    || normalizedDefinition.startsWith("CONSTRAINT")) {
                continue;
            }

            String[] parts = trimmedDefinition.split("\\s+");
            String columnName = parts[0];
            boolean isIntegerPrimaryKey = normalizedDefinition.contains("INTEGER PRIMARY KEY");
            parsedColumns.add(new ColumnDefinition(columnName, isIntegerPrimaryKey));
        }

        return parsedColumns;
    }

    public SchemaRecord findIndexForColumn(byte[] firstPage, String tableName, String columnName) {
        int cellCount = parser.readCellCount(firstPage, 100);

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = 108 + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(firstPage, cellPointerOffset);
            SchemaRecord record = readSchemaRecord(firstPage, cellOffset);
            if (!"index".equals(record.type())
                    || !tableName.equals(record.tblName())
                    || record.sql() == null) {
                continue;
            }

            String normalizedSql = record.sql().toUpperCase(Locale.ROOT);
            String normalizedColumnName = columnName.toUpperCase(Locale.ROOT);
            if (normalizedSql.contains("(" + normalizedColumnName + ")")) {
                return record;
            }
        }

        return null;
    }

    private SchemaRecord readSchemaRecord(byte[] pageBytes, int cellOffset) {
        LeafTableCell cell = parser.readLeafTableCell(pageBytes, cellOffset);
        return new SchemaRecord(
                readTextValue(cell, 0),
                readTextValue(cell, 1),
                readTextValue(cell, 2),
                readIntegerValue(cell, 3),
                readTextValue(cell, 4));
    }

    private String readTextValue(LeafTableCell cell, int columnIndex) {
        byte[] fieldBytes = cell.fields().get(columnIndex);
        long serialType = cell.serialTypes().get(columnIndex);
        if (serialType < 13 || serialType % 2 == 0) {
            return null;
        }
        return new String(fieldBytes, StandardCharsets.UTF_8);
    }

    private int readIntegerValue(LeafTableCell cell, int columnIndex) {
        byte[] fieldBytes = cell.fields().get(columnIndex);
        long serialType = cell.serialTypes().get(columnIndex);
        return switch ((int) serialType) {
            case 0 -> 0;
            case 1, 2, 3, 4, 5, 6 -> BinaryUtils.readBigEndianInteger(fieldBytes);
            case 8 -> 0;
            case 9 -> 1;
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported integer serial type: " + serialType);
        };
    }
}
