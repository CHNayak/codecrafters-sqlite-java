package service;

import model.ColumnDefinition;
import model.LeafTableCell;
import model.SchemaRecord;
import model.SelectQuery;
import model.TableInfo;
import model.TableRecord;
import repository.DatabaseFileReader;
import repository.SQLiteParser;
import util.BinaryUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import model.WhereClause;   

public class DatabaseService {

    private final DatabaseFileReader fileReader = new DatabaseFileReader();
    private final SQLiteParser parser = new SQLiteParser();

    public int getPageSize(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        return parser.readPageSize(firstPage);
    }

    public int getTableCount(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        return parser.readCellCount(firstPage, 100);
    }

    public List<String> getTableNames(String path) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        List<TableInfo> tables = parser.readSchema(firstPage);

        return tables.stream()
                .map(TableInfo::name)
                .filter(name -> !name.startsWith("sqlite_"))
                .sorted()
                .collect(Collectors.toList());
    }

    public int executeCountQuery(String path, String command) throws IOException {
        byte[] firstPage = fileReader.readFirstPage(path);
        String tableName = extractTableName(command);

        int rootPage = parser.findRootPage(firstPage, tableName);
        int pageSize = parser.readPageSize(firstPage);

        byte[] page = fileReader.readPage(path, pageSize, rootPage);

        return parser.readCellCount(page, 0);
    }

    public boolean isCountQuery(String command) {
        return command.toUpperCase(Locale.ROOT).startsWith("SELECT COUNT(*) FROM ");
    }

    private String extractTableName(String command) {
        String[] parts = command.split(" ");
        String name = parts[parts.length - 1];
        return name.endsWith(";") ? name.substring(0, name.length() - 1) : name;
    }

    private  List<String> extractTableAndColumnNamesFromCreateSTMT(String sql) {
        List<String> result = new ArrayList<>();

        // Normalize whitespace
        sql = sql.replaceAll("\\s+", " ").trim();

        // Extract table name
        String lowerSql = sql.toLowerCase();
        int tableIndex = lowerSql.indexOf("create table");
        int start = tableIndex + "create table".length();
        int openParen = sql.indexOf("(", start);

        String tableName = sql.substring(start, openParen).trim();
        result.add(tableName);

        // Extract column definitions section
        int closeParen = sql.lastIndexOf(")");
        String columnsPart = sql.substring(openParen + 1, closeParen);

        // Split by commas (basic approach)
        String[] columns = columnsPart.split(",");

        for (String col : columns) {
            col = col.trim();

            // Skip empty or constraints if needed
            if (col.isEmpty()) continue;

            // Extract column name (first word)
            String[] parts = col.split(" ");
            if (parts.length > 0) {
                result.add(parts[0].trim());
            }
        }

        return result;
    }

    private  List<String> extractTableAndColumnNamesFromSelectSTMT(String sql) {
        List<String> result = new ArrayList<>();
        

        // Normalize whitespace
        sql = sql.replaceAll("\\s+", " ").trim();
        String lowerSql = sql.toLowerCase();

        // Find SELECT and FROM positions
        int selectIndex = lowerSql.indexOf("select");
        int fromIndex = lowerSql.indexOf("from");

        if (selectIndex == -1 || fromIndex == -1) {
            return result; // invalid query
        }

        // Extract columns part
        String columnsPart = sql.substring(selectIndex + 6, fromIndex).trim();
        String[] columns = columnsPart.split(",");

        // Extract table name
        String afterFrom = sql.substring(fromIndex + 4).trim();
        String[] parts = afterFrom.split(" ");
        String tableName = parts[0].trim();

        result.add(tableName);

        // Add column names
        for (String col : columns) {
            result.add(col.trim());
        }
        
       // System.out.println("Extracted table and column names from SELECT statement: " + result);
        return result;
        
    }

    private  WhereClause parseWhereClause(String query) {
    if (query == null) return null;

    // Normalize for easier parsing
    String lower = query.toLowerCase();

    int whereIndex = lower.indexOf("where");
    if (whereIndex == -1) return null;

    // Extract everything after WHERE
    String wherePart = query.substring(whereIndex + 5).trim();

    // Remove trailing semicolon if present
    if (wherePart.endsWith(";")) {
        wherePart = wherePart.substring(0, wherePart.length() - 1);
    }

    // Expect format: column = 'value'
    String[] parts = wherePart.split("=");

    if (parts.length != 2) return null;

    String columnName = parts[0].trim();

    String valuePart = parts[1].trim();

    // Remove quotes around value
    if (valuePart.startsWith("'") && valuePart.endsWith("'")) {
        valuePart = valuePart.substring(1, valuePart.length() - 1);
    }

    return new WhereClause(columnName, valuePart);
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
            String normalizedColumnDefinition = trimmedDefinition.toUpperCase(Locale.ROOT);
            boolean isIntegerPrimaryKey =
                    normalizedColumnDefinition.contains("INTEGER PRIMARY KEY");
            parsedColumns.add(new ColumnDefinition(columnName, isIntegerPrimaryKey));
        }

        return parsedColumns;
    }

 private  SelectQuery parseSelectQuery(String command) {
        String trimmedCommand = command.trim();
        if (trimmedCommand.endsWith(";")) {
            trimmedCommand = trimmedCommand.substring(0, trimmedCommand.length() - 1);
        }

        String upperCommand = trimmedCommand.toUpperCase(Locale.ROOT);
        int fromIndex = upperCommand.indexOf(" FROM ");
        String projection = trimmedCommand.substring("SELECT ".length(), fromIndex);
        String fromClause = trimmedCommand.substring(fromIndex + " FROM ".length()).trim();

        String tableName = fromClause;
        WhereClause whereClause = null;
        int whereIndex = fromClause.toUpperCase(Locale.ROOT).indexOf(" WHERE ");
        if (whereIndex >= 0) {
            tableName = fromClause.substring(0, whereIndex).trim();
            String whereExpression = fromClause.substring(whereIndex + " WHERE ".length()).trim();
            String[] whereParts = whereExpression.split("=", 2);
            String columnName = whereParts[0].trim();
            String expectedValue = whereParts[1].trim();
            if (expectedValue.startsWith("'") && expectedValue.endsWith("'")) {
                expectedValue = expectedValue.substring(1, expectedValue.length() - 1);
            }
            whereClause = new WhereClause(columnName, expectedValue);
        }

        List<String> columnNames = new ArrayList<>();
        for (String columnName : projection.split(",")) {
            columnNames.add(columnName.trim());
        }

        return new SelectQuery(columnNames, tableName, whereClause);
    }

     

      private  SchemaRecord readSchemaRecord(byte[] firstPage, String tableName) {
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

    private  SchemaRecord readSchemaRecord(byte[] pageBytes, int cellOffset) {
        LeafTableCell cell = parser.readLeafTableCell(pageBytes, cellOffset);
        return new SchemaRecord(
                readTextValue(cell, 0),
                readTextValue(cell, 1),
                readTextValue(cell, 2),
                readIntegerValue(cell, 3),
                readTextValue(cell, 4));
    }

       private  String readTextValue(LeafTableCell cell, int columnIndex) {
        byte[] fieldBytes = cell.fields().get(columnIndex);
        long serialType = cell.serialTypes().get(columnIndex);
        if (serialType < 13 || serialType % 2 == 0) {
            return null;
        }
        return new String(fieldBytes, StandardCharsets.UTF_8);
    }

    private  int readIntegerValue(LeafTableCell cell, int columnIndex) {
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

public  void extractColumnValues(String path, String command) throws IOException {
     SelectQuery selectQuery = parseSelectQuery(command);
     byte[] firstPage = fileReader.readFirstPage(path);
                        SchemaRecord schemaRecord =
                                readSchemaRecord(firstPage, selectQuery.tableName());
                        List<ColumnDefinition> columnDefinitions =
                                parseColumnDefinitions(schemaRecord.sql());
                        List<String> columnNames =
                                columnDefinitions.stream().map(ColumnDefinition::name).toList();
                        List<Integer> columnIndexes = new ArrayList<>();
                        for (String selectedColumn : selectQuery.columnNames()) {
                            int columnIndex = columnNames.indexOf(selectedColumn);
                            if (columnIndex < 0) {
                                throw new IllegalArgumentException(
                                        "Column not found: " + selectedColumn);
                            }
                            columnIndexes.add(columnIndex);
                        }

                        Integer filterColumnIndex = null;
                        if (selectQuery.whereClause() != null) {
                            filterColumnIndex =
                                    columnNames.indexOf(selectQuery.whereClause().columnName());
                            if (filterColumnIndex < 0) {
                                throw new IllegalArgumentException(
                                        "Column not found: " + selectQuery.whereClause().columnName());
                            }
                        }

                        List<TableRecord> tableRecords =
                                parser.readTableRecords(
                                        path,
                                        parser.readPageSize(firstPage),
                                        schemaRecord.rootPage(),
                                        columnDefinitions);
                        List<String> rows =
                                parser.readColumnValues(
                                        tableRecords,
                                        columnIndexes,
                                        filterColumnIndex,
                                        selectQuery.whereClause());
                        System.out.println(
                                rows.stream().collect(Collectors.joining(System.lineSeparator())));
                    
}



    /*
 
    public  void extractColumnValues(String path, String command) throws IOException {

        
        List<String> SelectCommandTablesColumn = extractTableAndColumnNamesFromSelectSTMT(command);
        String createStmt = null;
        List<Integer> RowPointer = new ArrayList<>();
        List<Integer> columnIndexes = new ArrayList<>();

        int i;

        byte[] firstPage = fileReader.readFirstPage(path);
        List<TableInfo> tables = parser.readSchema(firstPage);
        for(TableInfo table: tables){
            if(table.name().equals(SelectCommandTablesColumn.get(0))){
                 createStmt = table.Sqltext();                
                break;
            }
        }

        List<String> CreateCommandtableAndColumnNames = extractTableAndColumnNamesFromCreateSTMT(createStmt);
        //System.out.println("CreateStatement is "+createStmt);

        for(String tableColumn:CreateCommandtableAndColumnNames){
          //  System.out.println("create"+tableColumn) ;
        }
        for(String tableColumn:SelectCommandTablesColumn){
          //  System.out.println("select"+tableColumn) ;
        }
        WhereClause whereClause = null;
        whereClause = parseWhereClause(command);

        int rootPage = parser.findRootPage(firstPage, SelectCommandTablesColumn.get(0));
        int pageSize = parser.readPageSize(firstPage);  

        byte[] page = fileReader.readPage(path, pageSize, rootPage);
        int cellCount = parser.readCellCount(page, 0);       
        int pointerStart = 8;  
        for (int k = 0; k < cellCount; k++) {
            int cellOffset = BinaryUtils.readUnsignedShort(page, pointerStart + k * 2);
            RowPointer.add(cellOffset);
           
           //System.out.println("Cell offset: " + cellOffset);       
        }    
       
        for(i = 1; i < SelectCommandTablesColumn.size(); i++){
              
            int index = CreateCommandtableAndColumnNames.indexOf(SelectCommandTablesColumn.get(i));
                columnIndexes.add(index - 1);

                   List<String> columnValues = parser.extractColumnValuesFromCell(page, RowPointer, index);
                result.add(columnValues);
                for(String columnValue: columnValues){
                    //System.out.println("returned values are " + columnValue);
                } 

        }
               
            if(whereClause != null) {              
                int filterColumnIndex = CreateCommandtableAndColumnNames.indexOf(whereClause.columnName());
            filterColumnIndex = filterColumnIndex - 1;            
            
            List<String> rows =  parser.readColumnValues(page,columnIndexes,filterColumnIndex,whereClause);
             System.out.println(rows.stream().collect(Collectors.joining(System.lineSeparator())));
            }else{
                List<String> rows =  parser.readColumnValues(page,columnIndexes,null,null);
             System.out.println(rows.stream().collect(Collectors.joining(System.lineSeparator())));
            }

    }   */
}



