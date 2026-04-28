package controller;

import service.DatabaseService;
import java.util.List;
import java.util.stream.Collectors;

/**
 * DatabaseController handles command-line arguments and routes them to appropriate service methods.
 * It acts as the main entry point for database operations and manages user output.
 */
public class DatabaseController {

    private final DatabaseService service = new DatabaseService();

    /**
     * Handles command-line arguments and executes corresponding database operations.
     * Supported commands:
     *   .dbinfo   - Display database page size and table count
     *   .tables   - List all user-defined table names
     *   SELECT    - Execute SELECT queries with optional WHERE clauses
     *   COUNT(*)  - Count rows in a table
     *
     * @param args Command-line arguments: [database_path] [command] [optional_filters]
     */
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
                        System.out.println(service.extractColumnValues(dbPath, command));
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
}