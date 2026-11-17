package com.jogakbo.domain.file.repository;

import com.jogakbo.domain.file.entity.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {
    Optional<StoredFile> findByStorageKey(String key);

    Optional<StoredFile> findByIdAndUploaderIdAndPurpose(Long id, Long uploaderId, String purpose);
}
