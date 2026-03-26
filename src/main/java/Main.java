import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

public class Main {
  public static void main(String[] args){
    if (args.length < 2) {
      System.out.println("Missing <database path> and <command>");
      return;
    }

    String databaseFilePath = args[0];
    String command = args[1];

    int pageSize = 0;
    int cellCount = 0;
    String[] tableNames = new String[0];

     try {
          FileInputStream databaseFile = new FileInputStream(new File(databaseFilePath));

          pageSize = GetPageSize(databaseFile);
          cellCount = GetCellCount(databaseFile);
          tableNames = GetTableNames(databaseFile, cellCount);
         

          // You can use print statements as follows for debugging, they'll be visible when running tests.
          System.err.println("Logs from your program will appear here!");

          
        } catch (IOException e) {
          System.out.println("Error reading file: " + e.getMessage());
        }

    switch (command) {
      case ".dbinfo" -> {
           System.out.println("database page size: " + pageSize);
           System.out.println("number of tables: "  + cellCount );
       
      }
      case ".tables" -> {
       //  String[] tableNames = GetTableNames(FileInputStream databaseFile, cellCount);
        

        
      }
      default -> System.out.println("Missing or invalid command passed: " + command);
    }
  }

  private static int GetPageSize(FileInputStream databaseFile) throws IOException {
    databaseFile.skip(16);
    byte[] pageSizeBytes = new byte[2];
    if (databaseFile.read(pageSizeBytes) != 2) {
      throw new IOException("Unexpected EOF while reading page size");
    }
    short pageSizeSigned = ByteBuffer.wrap(pageSizeBytes).getShort();
    return Short.toUnsignedInt(pageSizeSigned);
  }

  private static int GetCellCount(FileInputStream databaseFile) throws IOException {
    byte[] cellCountBytes = new byte[2];
    databaseFile.skip(85);
    if (databaseFile.read(cellCountBytes) != 2) {
      throw new IOException("Unexpected EOF while reading cell count");
    }
    short cellCountSigned = ByteBuffer.wrap(cellCountBytes).getShort();
    return Short.toUnsignedInt(cellCountSigned);
  }

  private static String[] GetTableNames(FileInputStream databaseFile, int tablesCount) throws IOException {
    if (tablesCount < 0) {
      return new String[0];
    }
    databaseFile.skip(3 );
    int[] tables = new int[tablesCount];
    
    byte[] twoBytes = new byte[2];
    for (int i = 0; i < tablesCount; i++) {
      if (databaseFile.read(twoBytes) != 2) {
        throw new IOException("Unexpected EOF while reading table entry " + i);
      }
      short value = ByteBuffer.wrap(twoBytes).getShort();
      tables[i] = Short.toUnsignedInt(value);
      System.out.println("cell value is : " + tables[i]);
    }
    String[] tableNames = new String[tablesCount];

    return tableNames;
  }
}
