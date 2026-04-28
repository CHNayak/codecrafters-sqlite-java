package repository;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashMap;

public class DatabaseFileReader {

    public byte[] readFirstPage(String path) throws IOException {
        try (FileInputStream file = new FileInputStream(path)) {
            byte[] header = file.readNBytes(18);

            int pageSize = ((header[16] & 0xFF) << 8) | (header[17] & 0xFF);
            if (pageSize == 1) pageSize = 65536;

            byte[] page = new byte[pageSize];
            System.arraycopy(header, 0, page, 0, header.length);

            byte[] rest = file.readNBytes(pageSize - header.length);
            System.arraycopy(rest, 0, page, header.length, rest.length);

            return page;
        }
    }

    public byte[] readPage(String path, int pageSize, int pageNumber) throws IOException {
        try (FileInputStream file = new FileInputStream(path)) {
            file.skip((long) (pageNumber - 1) * pageSize);
            return file.readNBytes(pageSize);
        }
    }

    public DatabaseFile openDatabaseFile(String path, int pageSize) throws IOException {
        return new DatabaseFile(new RandomAccessFile(path, "r"), pageSize, new HashMap<>());
    }

    public byte[] readPage(DatabaseFile databaseFile, int pageNumber) throws IOException {
        byte[] cachedPage = databaseFile.pageCache().get(pageNumber);
        if (cachedPage != null) {
            return cachedPage;
        }

        byte[] pageBytes = new byte[databaseFile.pageSize()];
        long pageOffset = (long) (pageNumber - 1) * databaseFile.pageSize();
        databaseFile.randomAccessFile().seek(pageOffset);
        databaseFile.randomAccessFile().readFully(pageBytes);
        databaseFile.pageCache().put(pageNumber, pageBytes);
        return pageBytes;
    }
}
