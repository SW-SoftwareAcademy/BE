package com.jogakbo.domain.file.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.files.storage", havingValue = "local", matchIfMissing = true)
public class LocalFileStorage implements FileStorage {
    private final Path storageDirectory;

    public LocalFileStorage(@Value("${app.files.storage-directory}") String storageDirectory) {
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    @Override
    public void put(String key, Path source, String contentType) throws IOException {
        Files.createDirectories(storageDirectory);
        Files.copy(source, path(key));
    }

    @Override
    public boolean exists(String key) {
        return Files.isRegularFile(path(key));
    }

    @Override
    public Optional<Resource> open(String key) {
        Path path = path(key);
        return Files.isRegularFile(path) ? Optional.of(new FileSystemResource(path)) : Optional.empty();
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(path(key));
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    @Override
    public <T> T withLocalFile(String key, LocalFileAction<T> action) throws IOException {
        Path path = path(key);
        if (!Files.isRegularFile(path)) throw new NoSuchFileException(key);
        return action.apply(path);
    }

    @Override
    public String type() {
        return "local";
    }

    private Path path(String key) {
        Path path = storageDirectory.resolve(key).normalize();
        if (!storageDirectory.equals(path.getParent())) {
            throw new IllegalStateException("저장 파일 경로가 올바르지 않습니다.");
        }
        return path;
    }
}
