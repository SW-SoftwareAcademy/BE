package com.jogakbo.domain.file.repository;

import com.jogakbo.domain.file.entity.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {
    Optional<StoredFile> findByStorageKeyAndPurpose(String storageKey, String purpose);

    Optional<StoredFile> findByIdAndUploaderIdAndPurpose(Long id, Long uploaderId, String purpose);
}
