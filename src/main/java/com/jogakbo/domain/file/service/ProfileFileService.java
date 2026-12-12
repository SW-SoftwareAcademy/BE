package com.jogakbo.domain.file.service;

import com.jogakbo.domain.file.dto.response.FileUploadResponse;
import com.jogakbo.domain.file.entity.StoredFile;
import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.domain.file.repository.StoredFileRepository;
import com.jogakbo.domain.file.storage.FileStorage;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ProfileFileService {
    public static final String ARTIST_PORTFOLIO = "ARTIST_PORTFOLIO";
    public static final String ARTIST_PROFILE_IMAGE = "ARTIST_PROFILE_IMAGE";
    public static final String ARTIST_COVER_IMAGE = "ARTIST_COVER_IMAGE";
    private static final String PROFILE_IMAGE = "PROFILE_IMAGE";
    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final long MAX_PORTFOLIO_BYTES = 50L * 1024 * 1024;
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_PNG_DIMENSION = 4096;

    private final MemberAccess memberAccess;
    private final StoredFileRepository files;
    private final FileStorage storage;

    public ProfileFileService(MemberAccess memberAccess, StoredFileRepository files, FileStorage storage) {
        this.memberAccess = memberAccess;
        this.files = files;
        this.storage = storage;
    }

    @Transactional
    public FileUploadResponse upload(Long memberId, String purpose, MultipartFile file) {
        boolean portfolio = ARTIST_PORTFOLIO.equals(purpose);
        switch (purpose) {
            case PROFILE_IMAGE -> memberAccess.findFan(memberId);
            case "REVIEW_IMAGE" -> memberAccess.findUser(memberId);
            case ARTIST_PROFILE_IMAGE, ARTIST_COVER_IMAGE, "PROJECT_IMAGE", "POST_IMAGE" -> memberAccess.findArtist(memberId);
            case ARTIST_PORTFOLIO -> memberAccess.findUser(memberId);
            default -> throw new InvalidInputException(
                    "purpose: PROFILE_IMAGE, ARTIST_PROFILE_IMAGE, ARTIST_COVER_IMAGE, PROJECT_IMAGE, POST_IMAGE, REVIEW_IMAGE, ARTIST_PORTFOLIO 중 선택해 주세요.");
        }
        if (file.isEmpty()) {
            throw new InvalidInputException("file: 파일을 첨부해 주세요.");
        }
        if (file.getSize() > (portfolio ? MAX_PORTFOLIO_BYTES : MAX_BYTES)) {
            throw new CustomException(FileErrorCode.FILE_TOO_LARGE);
        }
        boolean pdf = portfolio && hasPdfHeader(file);
        MediaType contentType = pdf ? MediaType.APPLICATION_PDF : detectImageType(file);
        String suffix = pdf ? ".pdf" : MediaType.IMAGE_PNG.equals(contentType) ? ".png" : ".jpg";
        String originalName = originalName(file, suffix);
        String key = UUID.randomUUID() + suffix;
        store(file, key, contentType, pdf);
        StoredFile saved = files.save(new StoredFile(memberId, purpose, originalName, key,
                contentType.toString(), file.getSize()));
        return new FileUploadResponse(saved.getId(), originalName, saved.getContentType(), saved.getSizeBytes(),
                portfolio ? null : publicUrl(key));
    }

    @Transactional(readOnly = true)
    public FileContent read(String key) {
        StoredFile file = files.findByStorageKey(key)
                .filter(stored -> !ARTIST_PORTFOLIO.equals(stored.getPurpose()))
                .orElseThrow(() -> new CustomException(FileErrorCode.FILE_NOT_FOUND));
        return fileContent(file);
    }

    @Transactional(readOnly = true)
    public List<StoredFile> ownedPortfolioFiles(Long memberId, List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var byId = files.findAllById(ids).stream()
                .filter(file -> file.getUploaderId().equals(memberId) && ARTIST_PORTFOLIO.equals(file.getPurpose()))
                .filter(file -> storage.exists(file.getStorageKey()))
                .collect(Collectors.toMap(StoredFile::getId, Function.identity()));
        if (byId.size() != ids.size()) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return ids.stream().map(byId::get).toList();
    }

    public FileContent readPortfolio(StoredFile file) {
        if (!ARTIST_PORTFOLIO.equals(file.getPurpose())) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return fileContent(file);
    }

    public int portfolioPageCount(StoredFile file) {
        if (!MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            return 1;
        }
        try {
            return withPortfolioPdf(file, PDDocument::getNumberOfPages);
        } catch (java.nio.file.NoSuchFileException missing) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    public FileContent readPortfolioPage(StoredFile file, int page) {
        if (page == 1 && !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            return readPortfolio(file);
        }
        try {
            byte[] bytes = withPortfolioPdf(file, document -> {
                if (page < 1 || page > document.getNumberOfPages()) {
                    throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
                }
                var bounds = document.getPage(page - 1).getCropBox();
                float dimension = Math.max(bounds.getWidth(), bounds.getHeight());
                if (!Float.isFinite(dimension) || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
                    throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
                }
                var renderer = new PDFRenderer(document);
                renderer.setSubsamplingAllowed(true);
                var image = renderer.renderImage(page - 1, Math.min(1, 1200f / dimension));
                try (var output = new ByteArrayOutputStream()) {
                    ImageIO.write(image, "png", output);
                    return output.toByteArray();
                }
            });
            return new FileContent(new ByteArrayResource(bytes), MediaType.IMAGE_PNG, bytes.length);
        } catch (java.nio.file.NoSuchFileException missing) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    private <T> T withPortfolioPdf(StoredFile file, PdfAction<T> action) throws IOException {
        if (!ARTIST_PORTFOLIO.equals(file.getPurpose()) || !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return storage.withLocalFile(file.getStorageKey(), path -> {
            try (var document = Loader.loadPDF(path.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
                return action.apply(document);
            }
        });
    }

    @FunctionalInterface
    private interface PdfAction<T> {
        T apply(PDDocument document) throws IOException;
    }

    private FileContent fileContent(StoredFile file) {
        Resource resource = storage.open(file.getStorageKey())
                .orElseThrow(() -> new CustomException(FileErrorCode.FILE_NOT_FOUND));
        return new FileContent(resource, MediaType.parseMediaType(file.getContentType()), file.getSizeBytes());
    }

    @Transactional(readOnly = true)
    public Optional<String> findOwnedImageKey(Long memberId, Long fileId) {
        return files.findByIdAndUploaderIdAndPurpose(fileId, memberId, PROFILE_IMAGE)
                .filter(file -> storage.exists(file.getStorageKey()))
                .map(StoredFile::getStorageKey);
    }

    @Transactional(readOnly = true)
    public String findOwnedArtistImageUrl(Long memberId, Long fileId, String purpose) {
        return files.findByIdAndUploaderIdAndPurpose(fileId, memberId, purpose)
                .filter(file -> storage.exists(file.getStorageKey()))
                .map(file -> publicUrl(file.getStorageKey()))
                .orElseThrow(() -> new CustomException(FileErrorCode.FILE_NOT_FOUND));
    }

    /**
     * 임시 파일로 받아 검증한 뒤 저장소에 올린다. DB 트랜잭션이 롤백되면 올린 원본을 지운다.
     * 저장소 종류(로컬/S3)와 관계없이 같은 순서다.
     */
    private void store(MultipartFile file, String key, MediaType contentType, boolean pdf) {
        Path temp = null;
        try {
            temp = Files.createTempFile("jogakbo-upload-", ".tmp");
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if (pdf) {
                validatePdf(temp);
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        deleteIncompleteUpload(key);
                    }
                }
            });
            storage.put(key, temp, contentType.toString());
        } catch (IOException exception) {
            throw new UncheckedIOException("업로드 파일을 저장할 수 없습니다.", exception);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException cleanup) {
                    log.warn("업로드 임시 파일을 지우지 못했습니다.", cleanup);
                }
            }
        }
    }

    private void deleteIncompleteUpload(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException exception) {
            log.warn("롤백된 업로드 파일을 정리할 수 없습니다.", exception);
        }
    }

    private static MediaType detectImageType(MultipartFile file) {
        try (InputStream input = file.getInputStream(); var image = new MemoryCacheImageInputStream(input)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) {
                throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
            }
            ImageReader reader = readers.next();
            try {
                MediaType type = switch (reader.getFormatName()) {
                    case "JPEG", "jpeg" -> MediaType.IMAGE_JPEG;
                    case "PNG", "png" -> MediaType.IMAGE_PNG;
                    default -> throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
                };
                reader.setInput(image, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (MediaType.IMAGE_PNG.equals(type)) {
                    validatePng(reader, width, height);
                }
                return type;
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    private static boolean hasPdfHeader(MultipartFile file) {
        try (InputStream input = file.getInputStream()) {
            return Arrays.equals(input.readNBytes(PDF_HEADER.length), PDF_HEADER);
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    private static void validatePdf(Path path) {
        try (var pdf = Loader.loadPDF(path.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
            if (pdf.isEncrypted() || pdf.getNumberOfPages() == 0) {
                throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
            }
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    private static void validatePng(ImageReader reader, int width, int height) throws IOException {
        if (width > MAX_PNG_DIMENSION || height > MAX_PNG_DIMENSION) {
            throw new CustomException(FileErrorCode.FILE_TOO_LARGE);
        }

        // The JDK PNG reader decodes every scanline, but only one row is needed in its output raster.
        var readParam = reader.getDefaultReadParam();
        readParam.setSourceSubsampling(1, height, 0, 0);
        reader.read(0, readParam);
    }

    private static String originalName(MultipartFile file, String suffix) {
        String clientName = file.getOriginalFilename();
        String name = clientName == null ? null : StringUtils.getFilename(clientName.replace('\\', '/'));
        if (name != null && name.length() > 255) {
            throw new InvalidInputException("file: 파일 이름은 255자 이하여야 합니다.");
        }
        return StringUtils.hasText(name) ? name : "profile-image" + suffix;
    }

    /**
     * 공개 이미지 URL을 올린 사람의 파일 ID로 되돌린다. 등록 화면이 사진을 fileId로 다시 보낼 수 있게 한다.
     * 이 서버의 파일 주소가 아니거나(외부 이미지) 올린 사람·용도가 다르면 그 URL은 결과에 없다.
     */
    @Transactional(readOnly = true)
    public Map<String, Long> findOwnedImageFileIds(Long uploaderId, List<String> urls, String purpose) {
        Map<String, String> keyByUrl = new LinkedHashMap<>();
        for (String url : urls == null ? List.<String>of() : urls) {
            storageKeyOf(url).ifPresent(key -> keyByUrl.put(url, key));
        }
        if (keyByUrl.isEmpty()) return Map.of();
        Map<String, Long> idByKey = files.findByStorageKeyInAndUploaderIdAndPurpose(keyByUrl.values(), uploaderId, purpose)
                .stream().collect(Collectors.toMap(StoredFile::getStorageKey, StoredFile::getId, (first, second) -> first));
        Map<String, Long> result = new LinkedHashMap<>();
        keyByUrl.forEach((url, key) -> { if (idByKey.containsKey(key)) result.put(url, idByKey.get(key)); });
        return result;
    }

    private static Optional<String> storageKeyOf(String url) {
        if (url == null) return Optional.empty();
        try {
            String path = java.net.URI.create(url).getPath();
            String prefix = "/api/v1/files/";
            int start = path == null ? -1 : path.indexOf(prefix);
            if (start < 0) return Optional.empty();
            String key = path.substring(start + prefix.length());
            return key.isEmpty() || key.contains("/") ? Optional.empty() : Optional.of(key);
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    public Optional<String> findImageUrl(String key) {
        return storage.exists(key) ? Optional.of(publicUrl(key)) : Optional.empty();
    }

    private static String publicUrl(String key) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/files/{storageKey}").buildAndExpand(key).toUriString();
    }

    public record FileContent(Resource resource, MediaType contentType, long size) {}
}
