package service;

import model.ColumnDefinition;
import model.SchemaRecord;
import model.SelectQuery;
import model.TableInfo;
import model.TableRecord;
import repository.DatabaseFile;
import repository.DatabaseFileReader;
import repository.SQLiteParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Coordinates high-level SQLite operations for the command-line controller.
 * File parsing, schema reads, SQL parsing, and B-tree traversal live in focused collaborators.
 */
public class DatabaseService {

    private final DatabaseFileReader fileReader = new DatabaseFileReader();
    private final SQLiteParser parser = new SQLiteParser();
    private final SqlQueryParser queryParser = new SqlQueryParser();
    private final SchemaReader schemaReader = new SchemaReader(parser);
    private final TableBTreeReader tableBTreeReader = new TableBTreeReader(fileReader, parser);
    private final IndexBTreeReader indexBTreeReader = new IndexBTreeReader(fileReader, parser);
    private final QueryResultFormatter resultFormatter = new QueryResultFormatter();

    /**
     * Retrieves the page size of the SQLite database.
     * The page size is stored in the database header (bytes 16-17).
     *
     * @param path Path to the SQLite database file
     * @return Page size in bytes (typically 512, 1024, 2048, 4096, etc.)
     * @throws IOException If unable to read the database file
     */
    public int getPageSize(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        return parser.readPageSize(firstPage);
    }

    /**
     * Counts the total number of tables in the database.
     * Reads the cell count from the database header's schema table.
     *
     * @param path Path to the SQLite database file
     * @return Number of tables (including internal sqlite_ tables)
     * @throws IOException If unable to read the database file
     */
    public int getTableCount(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        return parser.readCellCount(firstPage, 100);
    }

    /**
     * Retrieves all user-defined table names from the database (excluding internal SQLite tables).
     * Results are sorted alphabetically.
     *
     * @param path Path to the SQLite database file
     * @return List of user-defined table names sorted alphabetically
     * @throws IOException If unable to read the database file
     */
    public List<String> getTableNames(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        List<TableInfo> tables = parser.readSchema(firstPage);

        return tables.stream()
                .map(TableInfo::name)
                .filter(name -> !name.startsWith("sqlite_"))
                .sorted()
                .collect(Collectors.toList());
    }

    /**
     * Executes a COUNT(*) query on a specified table.
     * Efficiently counts rows without scanning the entire table data.
     *
     * @param path Path to the SQLite database file
     * @param command Query string in format: "SELECT COUNT(*) FROM table_name"
     * @return Total count of rows in the table root page
     * @throws IOException If unable to read the database file
     */
    public int executeCountQuery(String path, String command) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        String tableName = queryParser.extractTableNameFromCountQuery(command);

        int rootPage = parser.findRootPage(firstPage, tableName);
        int pageSize = parser.readPageSize(firstPage);

        byte[] page = fileReader.readPage(path, pageSize, rootPage);
        return parser.readCellCount(page, 0);
    }

    /**
     * Determines if a command is a COUNT(*) query.
     *
     * @param command Query string to check
     * @return True if the command is a COUNT(*) query, false otherwise
     */
    public boolean isCountQuery(String command) {
        return queryParser.isCountQuery(command);
    }

    /**
     * Executes a SELECT query and retrieves specified column values.
     * Supports WHERE clauses for filtering and uses indexes when available for optimization.
     * Results are returned as formatted strings with pipe-separated columns and newline-separated rows.
     *
     * @param path Path to the SQLite database file
     * @param command Query string (e.g., "SELECT col1, col2 FROM table WHERE col3 = 'value'")
     * @return Formatted result string with rows and columns separated by pipes and newlines
     * @throws IOException If unable to read the database file
     */
    public String extractColumnValues(String path, String command) throws IOException {
        SelectQuery selectQuery = queryParser.parseSelectQuery(command);
        byte[] firstPage = fileReader.readFirstPage(path);
        int pageSize = parser.readPageSize(firstPage);

        SchemaRecord schemaRecord = schemaReader.readSchemaRecord(firstPage, selectQuery.tableName());
        List<ColumnDefinition> columnDefinitions =
                schemaReader.parseColumnDefinitions(schemaRecord.sql());
        List<String> columnNames = columnDefinitions.stream().map(ColumnDefinition::name).toList();

        List<Integer> columnIndexes = resolveSelectedColumnIndexes(selectQuery, columnNames);
        Integer filterColumnIndex = resolveFilterColumnIndex(selectQuery, columnNames);
        SchemaRecord indexRecord = findUsableIndex(firstPage, selectQuery, filterColumnIndex);

        List<TableRecord> tableRecords =
                readMatchingRecords(path, pageSize, schemaRecord, columnDefinitions, selectQuery, indexRecord);
        List<String> rows =
                resultFormatter.formatRows(
                        tableRecords, columnIndexes, filterColumnIndex, selectQuery.whereClause());

        return String.join(System.lineSeparator(), rows);
    }

    private List<Integer> resolveSelectedColumnIndexes(
            SelectQuery selectQuery, List<String> columnNames) {
        List<Integer> columnIndexes = new ArrayList<>();

        for (String selectedColumn : selectQuery.columnNames()) {
            int columnIndex = columnNames.indexOf(selectedColumn);
            if (columnIndex < 0) {
                throw new IllegalArgumentException("Column not found: " + selectedColumn);
            }
            columnIndexes.add(columnIndex);
        }

        return columnIndexes;
    }

    private Integer resolveFilterColumnIndex(SelectQuery selectQuery, List<String> columnNames) {
        if (selectQuery.whereClause() == null) {
            return null;
        }

        int filterColumnIndex = columnNames.indexOf(selectQuery.whereClause().columnName());
        if (filterColumnIndex < 0) {
            throw new IllegalArgumentException(
                    "Column not found: " + selectQuery.whereClause().columnName());
        }

        return filterColumnIndex;
    }

    private SchemaRecord findUsableIndex(
            byte[] firstPage, SelectQuery selectQuery, Integer filterColumnIndex) {
        if (filterColumnIndex == null) {
            return null;
        }

        return schemaReader.findIndexForColumn(
                firstPage, selectQuery.tableName(), selectQuery.whereClause().columnName());
    }

    private List<TableRecord> readMatchingRecords(
            String path,
            int pageSize,
            SchemaRecord tableSchema,
            List<ColumnDefinition> columnDefinitions,
            SelectQuery selectQuery,
            SchemaRecord indexRecord)
            throws IOException {
        if (indexRecord == null) {
            return tableBTreeReader.readTableRecords(
                    path, pageSize, tableSchema.rootPage(), columnDefinitions);
        }

        List<TableRecord> tableRecords = new ArrayList<>();
        try (DatabaseFile databaseFile = fileReader.openDatabaseFile(path, pageSize)) {
            List<Long> matchingRowIds =
                    indexBTreeReader.readMatchingRowIdsFromIndex(
                            databaseFile,
                            indexRecord.rootPage(),
                            selectQuery.whereClause().expectedValue());

            for (Long rowId : matchingRowIds) {
                TableRecord tableRecord =
                        tableBTreeReader.findTableRecordByRowId(
                                databaseFile, tableSchema.rootPage(), rowId, columnDefinitions);
                if (tableRecord != null) {
                    tableRecords.add(tableRecord);
                }
            }
        }

        return tableRecords;
    }
}
