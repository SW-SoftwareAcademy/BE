package com.jogakbo.domain.file.service;

import com.jogakbo.domain.file.dto.response.FileUploadResponse;
import com.jogakbo.domain.file.entity.StoredFile;
import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.domain.file.repository.StoredFileRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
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
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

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
    private final Path storageDirectory;

    public ProfileFileService(MemberAccess memberAccess, StoredFileRepository files,
                              @Value("${app.files.storage-directory}") String storageDirectory) {
        this.memberAccess = memberAccess;
        this.files = files;
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    @Transactional
    public FileUploadResponse upload(Long memberId, String purpose, MultipartFile file) {
        boolean portfolio = ARTIST_PORTFOLIO.equals(purpose);
        switch (purpose) {
            case PROFILE_IMAGE -> memberAccess.findFan(memberId);
            case ARTIST_PROFILE_IMAGE, ARTIST_COVER_IMAGE, "PROJECT_IMAGE", "POST_IMAGE" -> memberAccess.findArtist(memberId);
            case ARTIST_PORTFOLIO -> memberAccess.findUser(memberId);
            default -> throw new InvalidInputException(
                    "purpose: PROFILE_IMAGE, ARTIST_PROFILE_IMAGE, ARTIST_COVER_IMAGE, PROJECT_IMAGE, POST_IMAGE, ARTIST_PORTFOLIO 중 선택해 주세요.");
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
        Path path = storedPath(key);
        writeFile(file, path);
        if (pdf) {
            validatePdf(path);
        }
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
                .filter(file -> Files.isRegularFile(storedPath(file.getStorageKey())))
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
        try (var document = openPortfolioPdf(file)) {
            return document.getNumberOfPages();
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    public FileContent readPortfolioPage(StoredFile file, int page) {
        if (page == 1 && !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            return readPortfolio(file);
        }
        try (var document = openPortfolioPdf(file); var output = new ByteArrayOutputStream()) {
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
            ImageIO.write(image, "png", output);
            byte[] bytes = output.toByteArray();
            return new FileContent(new ByteArrayResource(bytes), MediaType.IMAGE_PNG, bytes.length);
        } catch (IOException exception) {
            throw new CustomException(FileErrorCode.UNSUPPORTED_TYPE);
        }
    }

    private PDDocument openPortfolioPdf(StoredFile file) throws IOException {
        if (!ARTIST_PORTFOLIO.equals(file.getPurpose()) || !MediaType.APPLICATION_PDF_VALUE.equals(file.getContentType())) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return Loader.loadPDF(storedPath(file.getStorageKey()).toFile(), IOUtils.createTempFileOnlyStreamCache());
    }

    private FileContent fileContent(StoredFile file) {
        Path path = storedPath(file.getStorageKey());
        if (!Files.isRegularFile(path)) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return new FileContent(new FileSystemResource(path), MediaType.parseMediaType(file.getContentType()),
                file.getSizeBytes());
    }

    @Transactional(readOnly = true)
    public Optional<String> findOwnedImageKey(Long memberId, Long fileId) {
        return files.findByIdAndUploaderIdAndPurpose(fileId, memberId, PROFILE_IMAGE)
                .filter(file -> Files.isRegularFile(storedPath(file.getStorageKey())))
                .map(StoredFile::getStorageKey);
    }

    @Transactional(readOnly = true)
    public String findOwnedArtistImageUrl(Long memberId, Long fileId, String purpose) {
        return files.findByIdAndUploaderIdAndPurpose(fileId, memberId, purpose)
                .filter(file -> Files.isRegularFile(storedPath(file.getStorageKey())))
                .map(file -> publicUrl(file.getStorageKey()))
                .orElseThrow(() -> new CustomException(FileErrorCode.FILE_NOT_FOUND));
    }

    private void writeFile(MultipartFile file, Path path) {
        try {
            Files.createDirectories(storageDirectory);
            try (InputStream input = file.getInputStream(); OutputStream output = Files.newOutputStream(path, CREATE_NEW, WRITE)) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) {
                            deleteIncompleteUpload(path);
                        }
                    }
                });
                input.transferTo(output);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("프로필 파일을 저장할 수 없습니다.", exception);
        }
    }

    private void deleteIncompleteUpload(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            log.warn("롤백된 업로드 파일을 정리할 수 없습니다.", exception);
        }
    }

    private Path storedPath(String key) {
        Path path = storageDirectory.resolve(key).normalize();
        if (!storageDirectory.equals(path.getParent())) {
            throw new IllegalStateException("저장 파일 경로가 올바르지 않습니다.");
        }
        return path;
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

    public Optional<String> findImageUrl(String key) {
        return Files.isRegularFile(storedPath(key)) ? Optional.of(publicUrl(key)) : Optional.empty();
    }

    private static String publicUrl(String key) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/files/{storageKey}").buildAndExpand(key).toUriString();
    }

    public record FileContent(Resource resource, MediaType contentType, long size) {}
}
