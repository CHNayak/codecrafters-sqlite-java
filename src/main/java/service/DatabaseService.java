package service;

import model.TableInfo;
import repository.DatabaseFileReader;
import repository.SQLiteParser;
import util.BinaryUtils;

import java.io.IOException;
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

    public  void extractColumnValues(String path, String command) throws IOException {

        List<List<String>> result = new ArrayList<>();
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

                /*   List<String> columnValues = parser.extractColumnValuesFromCell(page, RowPointer, index);
                result.add(columnValues);
                for(String columnValue: columnValues){
                    //System.out.println("returned values are " + columnValue);
                } */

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

    }
}



