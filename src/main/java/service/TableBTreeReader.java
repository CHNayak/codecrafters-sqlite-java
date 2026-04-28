package service;

import model.ColumnDefinition;
import model.LeafTableCell;
import model.TableRecord;
import model.Varint;
import repository.DatabaseFile;
import repository.DatabaseFileReader;
import repository.SQLiteParser;
import util.BinaryUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class TableBTreeReader {

    private final DatabaseFileReader fileReader;
    private final SQLiteParser parser;

    public TableBTreeReader(DatabaseFileReader fileReader, SQLiteParser parser) {
        this.fileReader = fileReader;
        this.parser = parser;
    }

    public List<TableRecord> readTableRecords(
            String databaseFilePath,
            int pageSize,
            int pageNumber,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        byte[] pageBytes = fileReader.readPage(databaseFilePath, pageSize, pageNumber);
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

    public TableRecord findTableRecordByRowId(
            DatabaseFile databaseFile,
            int pageNumber,
            long targetRowId,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        byte[] pageBytes = fileReader.readPage(databaseFile, pageNumber);
        int pageHeaderOffset = pageNumber == 1 ? 100 : 0;
        int pageType = Byte.toUnsignedInt(pageBytes[pageHeaderOffset]);

        if (pageType == 0x0D) {
            return findTableRecordByRowIdInLeafPage(
                    pageBytes, pageHeaderOffset, targetRowId, columnDefinitions);
        }

        if (pageType == 0x05) {
            return findTableRecordByRowIdInInteriorPage(
                    databaseFile, pageBytes, pageHeaderOffset, targetRowId, columnDefinitions);
        }

        throw new IllegalArgumentException("Unsupported table page type: " + pageType);
    }

    private List<TableRecord> readLeafTableRecords(
            byte[] pageBytes, int pageHeaderOffset, List<ColumnDefinition> columnDefinitions) {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 8;
        List<TableRecord> tableRecords = new ArrayList<>();

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            tableRecords.add(parser.readTableRecord(pageBytes, cellOffset, columnDefinitions));
        }

        return tableRecords;
    }

    private List<TableRecord> readInteriorTableRecords(
            String databaseFilePath,
            int pageSize,
            byte[] pageBytes,
            int pageHeaderOffset,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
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

    private TableRecord findTableRecordByRowIdInLeafPage(
            byte[] pageBytes,
            int pageHeaderOffset,
            long targetRowId,
            List<ColumnDefinition> columnDefinitions) {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 8;

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            LeafTableCell cell = parser.readLeafTableCell(pageBytes, cellOffset);
            if (cell.rowId() == targetRowId) {
                return parser.readTableRecord(pageBytes, cellOffset, columnDefinitions);
            }
            if (cell.rowId() > targetRowId) {
                return null;
            }
        }

        return null;
    }

    private TableRecord findTableRecordByRowIdInInteriorPage(
            DatabaseFile databaseFile,
            byte[] pageBytes,
            int pageHeaderOffset,
            long targetRowId,
            List<ColumnDefinition> columnDefinitions)
            throws IOException {
        int cellCount = parser.readCellCount(pageBytes, pageHeaderOffset);
        int cellPointerArrayOffset = pageHeaderOffset + 12;

        for (int i = 0; i < cellCount; i++) {
            int cellPointerOffset = cellPointerArrayOffset + (i * 2);
            int cellOffset = BinaryUtils.readUnsignedShort(pageBytes, cellPointerOffset);
            int leftChildPageNumber = BinaryUtils.readUnsignedInt(pageBytes, cellOffset);
            long rowId = readInteriorTableCellRowId(pageBytes, cellOffset);

            if (targetRowId <= rowId) {
                return findTableRecordByRowId(
                        databaseFile, leftChildPageNumber, targetRowId, columnDefinitions);
            }
        }

        int rightMostPageNumber = BinaryUtils.readUnsignedInt(pageBytes, pageHeaderOffset + 8);
        return findTableRecordByRowId(
                databaseFile, rightMostPageNumber, targetRowId, columnDefinitions);
    }

    private long readInteriorTableCellRowId(byte[] pageBytes, int cellOffset) {
        Varint rowId = parser.readVarint(pageBytes, cellOffset + 4);
        return rowId.value();
    }
}
