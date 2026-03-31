package controller;

import service.DatabaseService;
import java.util.List;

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
                        List<List<String>> columnValues = service.extractColumnValues(dbPath,command);
                        for(List<String> row : columnValues){
                            for(String value : row){
                                System.out.print(value + " "+System.lineSeparator());
                            }   
                        }
                        //System.out.println("Missing or invalid command passed: " + command);
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
}