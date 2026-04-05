package controller;

import service.DatabaseService;
import java.util.List;
import java.util.stream.Collectors;

public class DatabaseController {

    private final DatabaseService service = new DatabaseService();

    public void handle(String[] args) {
        if (args.length < 2) {
            System.out.println("Missing <database path> and <command> arguments");
            return;
        }

        String dbPath = args[0];
        String command = args[1];

        try {
            switch (command) {
                case ".dbinfo" -> {
                    System.out.println("database page size: " + service.getPageSize(dbPath));
                    System.out.println("number of tables: " + service.getTableCount(dbPath));
                }
                case ".tables" -> {
                    System.out.println(String.join(" ", service.getTableNames(dbPath)));
                }
                default -> {
                    if (service.isCountQuery(command)) {
                        System.out.println(service.executeCountQuery(dbPath, command));
                    } else {
                      /*  List<List<String> columnValues = service.extractColumnValues(dbPath,command);
                         for (int i = 0; i < columnValues.get(0).size(); i++) {
                                StringBuilder row = new StringBuilder();

                                for (int j = 0; j < columnValues.size(); j++) {
                                    row.append(columnValues.get(j).get(i));
                                  if (j < columnValues.size() - 1) {
                                      row.append("|");
                                   }
                          }

                              System.out.println(row.toString());
                      } */ 

                     List<String> rows = service.extractColumnValues(dbPath,command);
                      System.out.println(rows.stream().collect(Collectors.joining(System.lineSeparator())));
                         
                   }

            
        }
                        //System.out.println("Missing or invalid command passed: " + command);
                    }
                
            }
         catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
}