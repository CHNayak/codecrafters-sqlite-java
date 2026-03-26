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

    switch (command) {
      case ".tables" -> {
        try {
          FileInputStream databaseFile = new FileInputStream(new File(databaseFilePath));

          int pageSize = GetPageSize(databaseFile);
          int cellCount = GetCellCount(databaseFile);

          // You can use print statements as follows for debugging, they'll be visible when running tests.
          System.err.println("Logs from your program will appear here!");

           System.out.println("database page size: " + pageSize);
           System.out.println("number of tables: "  + cellCount );
        } catch (IOException e) {
          System.out.println("Error reading file: " + e.getMessage());
        }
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
}
