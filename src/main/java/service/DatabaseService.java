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
        Collections.reverse(result);
        System.out.println("Extracted table and column names from SELECT statement: " + result);
        return result;
        
    }

    public  List<List<String>> extractColumnValues(String path, String command) throws IOException {

        List<List<String>> result = new ArrayList<>();
        List<String> SelectCommandTablesColumn = extractTableAndColumnNamesFromSelectSTMT(command);
        String createStmt = null;
        List<Integer> RowPointer = new ArrayList<>();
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

        for(i = 1; i < CreateCommandtableAndColumnNames.size(); i++){
              
            if(SelectCommandTablesColumn.contains(CreateCommandtableAndColumnNames.get(i))){
                
               
                List<String> columnValues = parser.extractColumnValuesFromCell(page, RowPointer, i);
                result.add(columnValues);
                for(String columnValue: columnValues){
                   // System.out.println("returned values are " + columnValue);
                }
            
            
        }
    }     
        
    return result;

    }
}