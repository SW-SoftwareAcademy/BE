package com.jogakbo.domain.file.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * AWS S3 저장소. 버킷은 비공개로 두고 백엔드가 /api/v1/files/{storageKey}로 내려준다(포트폴리오 권한 검사 유지).
 * 자격 증명은 app.files.s3.access-key-id/secret-access-key가 있으면 그것을, 없으면 AWS 기본 자격 증명 체인
 * (AWS_ACCESS_KEY_ID·AWS_SECRET_ACCESS_KEY 환경변수, 인스턴스 역할 등)을 쓴다. 키 값은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.files.storage", havingValue = "s3")
public class S3FileStorage implements FileStorage, AutoCloseable {
    private static final Pattern PREFIX = Pattern.compile("[A-Za-z0-9._/-]{0,200}");
    private final S3Client s3;
    private final String bucket;
    private final String prefix;

    public S3FileStorage(@Value("${app.files.s3.bucket:}") String bucket,
                         @Value("${app.files.s3.region:ap-northeast-2}") String region,
                         @Value("${app.files.s3.prefix:uploads/}") String prefix,
                         @Value("${app.files.s3.endpoint:}") String endpoint,
                         @Value("${app.files.s3.path-style:false}") boolean pathStyle,
                         @Value("${app.files.s3.access-key-id:}") String accessKeyId,
                         @Value("${app.files.s3.secret-access-key:}") String secretAccessKey) {
        if (bucket.isBlank()) throw new IllegalStateException("app.files.storage=s3에는 FILE_S3_BUCKET이 필요합니다.");
        if (!PREFIX.matcher(prefix).matches() || prefix.startsWith("/")) {
            throw new IllegalStateException("FILE_S3_PREFIX는 영문·숫자·._/- 200자 이하이며 /로 시작하지 않아야 합니다.");
        }
        this.bucket = bucket;
        this.prefix = prefix.isEmpty() || prefix.endsWith("/") ? prefix : prefix + "/";
        AwsCredentialsProvider credentials = accessKeyId.isBlank() || secretAccessKey.isBlank()
                ? DefaultCredentialsProvider.builder().build()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKeyId, secretAccessKey));
        var builder = S3Client.builder().region(Region.of(region)).credentialsProvider(credentials)
                .forcePathStyle(pathStyle)
                // 체크섬 트레일러(aws-chunked) 없이 일반 본문으로 올려 S3 호환 저장소와도 맞춘다.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
        if (!endpoint.isBlank()) builder.endpointOverride(URI.create(endpoint));
        this.s3 = builder.build();
        log.info("파일 저장소: S3 bucket={} prefix={}", bucket, this.prefix);
    }

    @Override
    public void put(String key, Path source, String contentType) throws IOException {
        long size = Files.size(source);
        String objectKey = objectKey(key);
        try {
            s3.putObject(request -> request.bucket(bucket).key(objectKey).contentType(contentType).contentLength(size),
                    RequestBody.fromFile(source));
        } catch (S3Exception exception) {
            throw new IOException("S3 업로드 실패: " + exception.statusCode(), exception);
        }
    }

    @Override
    public boolean exists(String key) {
        objectKey(key);
        return true;
    }

    @Override
    public Optional<Resource> open(String key) {
        try {
            var stream = s3.getObject(request -> request.bucket(bucket).key(objectKey(key)));
            return Optional.of(new InputStreamResource(stream));
        } catch (NoSuchKeyException missing) {
            return Optional.empty();
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) return Optional.empty();
            throw exception;
        }
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(objectKey(key)));
    }

    @Override
    public <T> T withLocalFile(String key, LocalFileAction<T> action) throws IOException {
        Path temp = Files.createTempFile("jogakbo-s3-", ".tmp");
        try {
            Files.delete(temp);
            try {
                s3.getObject(request -> request.bucket(bucket).key(objectKey(key)), temp);
            } catch (NoSuchKeyException missing) {
                throw new java.nio.file.NoSuchFileException(key);
            } catch (S3Exception exception) {
                if (exception.statusCode() == 404) throw new java.nio.file.NoSuchFileException(key);
                throw new IOException("S3 다운로드 실패: " + exception.statusCode(), exception);
            }
            return action.apply(temp);
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanup) {
                log.warn("S3 임시 파일을 지우지 못했습니다.", cleanup);
            }
        }
    }

    @Override
    public String type() {
        return "s3";
    }

    @Override
    public void close() {
        s3.close();
    }

    private String objectKey(String key) {
        if (key == null || key.isBlank() || key.contains("/") || key.contains("\\") || key.contains("..")) {
            throw new IllegalStateException("저장 파일 키가 올바르지 않습니다.");
        }
        return prefix + key;
    }
}
