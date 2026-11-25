package com.jogakbo.domain.file.storage;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 업로드 파일 원본 저장소(DEC-013). app.files.storage=local(기본, 로컬·테스트) 또는 s3(운영).
 * 조회 URL(/api/v1/files/{storageKey})과 권한 검사는 저장소와 관계없이 백엔드가 유지한다.
 */
public interface FileStorage {
    /** 임시 파일 내용을 key로 저장한다. 같은 key가 이미 있으면 실패한다(로컬). */
    void put(String key, Path source, String contentType) throws IOException;

    /** 원본이 있는지. S3는 업로드 성공 뒤에만 DB 행이 생기므로 원격 확인 없이 true를 돌려준다. */
    boolean exists(String key);

    /** 원본 스트림. 없으면 빈 값. */
    Optional<Resource> open(String key);

    /** 롤백된 업로드 정리용. 없으면 무시한다. */
    void delete(String key);

    /** PDF 렌더링처럼 파일 경로가 필요한 처리. S3는 임시 파일로 내려받아 처리 후 지운다. */
    <T> T withLocalFile(String key, LocalFileAction<T> action) throws IOException;

    String type();

    @FunctionalInterface
    interface LocalFileAction<T> {
        T apply(Path path) throws IOException;
    }
}
