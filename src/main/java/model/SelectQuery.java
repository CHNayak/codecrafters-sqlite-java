package model;

import java.util.List;

public record SelectQuery(List<String> columnNames, String tableName, WhereClause whereClause) {

}
