package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.file.storage.FileStorage;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 분쟁 증빙 사진의 확인과 비공개 저장. files 행을 만들지 않아 공개 파일 API 로는 열리지 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DisputeEvidenceFiles {
    private static final int MAX_PHOTOS = 5;
    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/heic");
    private static final Set<String> HEIC_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1");
    private static final Map<String, String> CONTENT_TYPES =
            Map.of("jpg", "image/jpeg", "png", "image/png", "webp", "image/webp", "heic", "image/heic");

    private final FileStorage storage;

    public List<Photo> read(List<MultipartFile> files) {
        if (files == null) return List.of();
        var uploaded = files.stream().filter(file -> file != null && !(file.isEmpty()
                && (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()))).toList();
        if (uploaded.size() > MAX_PHOTOS) throw invalid("사진은 " + MAX_PHOTOS + "장까지 올릴 수 있어요.");
        var photos = new ArrayList<Photo>();
        for (var file : uploaded) {
            if (file.getSize() > MAX_BYTES) throw invalid("사진은 장당 10MB까지예요.");
            byte[] content;
            try {
                content = file.getBytes();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
            var format = format(content);
            if (format == null || file.getContentType() == null || !TYPES.contains(file.getContentType())) {
                throw invalid("사진 형식을 확인해 주세요. (jpeg · png · webp · heic)");
            }
            photos.add(new Photo(content, format));
        }
        return List.copyOf(photos);
    }

    /** 모두 저장하거나 하나도 남기지 않는다. 저장한 key 목록을 돌려준다. */
    public List<String> store(List<Photo> photos) {
        var keys = new ArrayList<String>();
        try {
            for (var photo : photos) {
                String key = "dispute-" + UUID.randomUUID() + "." + photo.format().extension();
                Path temporary = Files.createTempFile("dispute-", ".upload");
                try {
                    Files.write(temporary, photo.content());
                    keys.add(key);
                    storage.put(key, temporary, photo.format().contentType());
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
            return List.copyOf(keys);
        } catch (IOException | RuntimeException failure) {
            delete(keys);
            log.warn("분쟁 증빙 저장 실패: {}", failure.getClass().getSimpleName());
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "사진을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    /** 저장해 둔 사진. 형식은 저장할 때 파일 내용으로 정한 확장자를 따른다. 원본이 없으면 빈 값. */
    public Optional<StoredPhoto> open(String key) {
        String contentType = CONTENT_TYPES.get(key.substring(key.lastIndexOf('.') + 1));
        if (contentType == null) return Optional.empty();
        try {
            return storage.open(key).map(resource -> new StoredPhoto(resource, contentType));
        } catch (RuntimeException failure) {
            log.warn("분쟁 증빙 읽기 실패: {}", failure.getClass().getSimpleName());
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "사진을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    public void delete(List<String> keys) {
        for (String key : keys) {
            try {
                storage.delete(key);
            } catch (RuntimeException failure) {
                log.warn("분쟁 증빙 정리 실패: {}", key);
            }
        }
    }

    private static Format format(byte[] content) {
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) return new Format("jpg", "image/jpeg");
        if (startsWith(content, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return new Format("png", "image/png");
        if (content.length >= 12 && ascii(content, 0).equals("RIFF") && ascii(content, 8).equals("WEBP")) {
            return new Format("webp", "image/webp");
        }
        if (content.length >= 12 && ascii(content, 4).equals("ftyp") && HEIC_BRANDS.contains(ascii(content, 8))) {
            return new Format("heic", "image/heic");
        }
        return null;
    }

    private static boolean startsWith(byte[] content, int... signature) {
        if (content.length < signature.length) return false;
        for (int index = 0; index < signature.length; index++) {
            if ((content[index] & 0xFF) != signature[index]) return false;
        }
        return true;
    }

    private static String ascii(byte[] content, int offset) {
        return new String(Arrays.copyOfRange(content, offset, offset + 4), StandardCharsets.US_ASCII);
    }

    private static Web3Exception invalid(String message) {
        return new Web3Exception(Web3ErrorCode.INVALID, message);
    }

    public record Photo(byte[] content, Format format) {
        public String digest() {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    public record Format(String extension, String contentType) {}

    public record StoredPhoto(Resource resource, String contentType) {}
}
