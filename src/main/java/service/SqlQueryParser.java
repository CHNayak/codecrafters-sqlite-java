package service;

import model.SelectQuery;
import model.WhereClause;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SqlQueryParser {

    public boolean isCountQuery(String command) {
        return command.toUpperCase(Locale.ROOT).startsWith("SELECT COUNT(*) FROM ");
    }

    public String extractTableNameFromCountQuery(String command) {
        String[] parts = command.split(" ");
        String name = parts[parts.length - 1];
        return name.endsWith(";") ? name.substring(0, name.length() - 1) : name;
    }

    public SelectQuery parseSelectQuery(String command) {
        String trimmedCommand = command.trim();
        if (trimmedCommand.endsWith(";")) {
            trimmedCommand = trimmedCommand.substring(0, trimmedCommand.length() - 1);
        }

        String upperCommand = trimmedCommand.toUpperCase(Locale.ROOT);
        int fromIndex = upperCommand.indexOf(" FROM ");
        if (fromIndex < 0) {
            throw new IllegalArgumentException("Invalid SELECT query: missing FROM clause");
        }

        String projection = trimmedCommand.substring("SELECT ".length(), fromIndex);
        String fromClause = trimmedCommand.substring(fromIndex + " FROM ".length()).trim();

        String tableName = fromClause;
        WhereClause whereClause = null;
        int whereIndex = fromClause.toUpperCase(Locale.ROOT).indexOf(" WHERE ");
        if (whereIndex >= 0) {
            tableName = fromClause.substring(0, whereIndex).trim();
            whereClause = parseWhereClause(fromClause.substring(whereIndex + " WHERE ".length()).trim());
        }

        List<String> columnNames = new ArrayList<>();
        for (String columnName : projection.split(",")) {
            columnNames.add(columnName.trim());
        }

        return new SelectQuery(columnNames, tableName, whereClause);
    }

    private WhereClause parseWhereClause(String whereExpression) {
        String[] whereParts = whereExpression.split("=", 2);
        if (whereParts.length != 2) {
            throw new IllegalArgumentException("Invalid WHERE clause: " + whereExpression);
        }

        String columnName = whereParts[0].trim();
        String expectedValue = whereParts[1].trim();
        if (expectedValue.startsWith("'") && expectedValue.endsWith("'")) {
            expectedValue = expectedValue.substring(1, expectedValue.length() - 1);
        }

        return new WhereClause(columnName, expectedValue);
    }
}
