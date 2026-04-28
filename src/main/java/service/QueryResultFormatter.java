package service;

import model.TableRecord;
import model.WhereClause;

import java.util.ArrayList;
import java.util.List;

public class QueryResultFormatter {

    public List<String> formatRows(
            List<TableRecord> tableRecords,
            List<Integer> columnIndexes,
            Integer filterColumnIndex,
            WhereClause whereClause) {
        List<String> rows = new ArrayList<>();

        for (TableRecord tableRecord : tableRecords) {
            if (whereClause != null
                    && !tableRecord.values().get(filterColumnIndex).equals(whereClause.expectedValue())) {
                continue;
            }

            List<String> rowValues = new ArrayList<>();
            for (int columnIndex : columnIndexes) {
                rowValues.add(tableRecord.values().get(columnIndex));
            }
            rows.add(String.join("|", rowValues));
        }

        return rows;
    }
}
