package repository;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Map;

public record DatabaseFile(
        RandomAccessFile randomAccessFile,
        int pageSize,
        Map<Integer, byte[]> pageCache)
        implements AutoCloseable {

    @Override
    public void close() throws IOException {
        randomAccessFile.close();
    }
}
