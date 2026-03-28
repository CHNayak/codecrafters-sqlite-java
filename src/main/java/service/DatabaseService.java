package service;

import model.TableInfo;
import repository.DatabaseFileReader;
import repository.SQLiteParser;

import java.io.IOException;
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
}