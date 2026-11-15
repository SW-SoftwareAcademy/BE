package com.jogakbo.domain.file.dto.response;

public record FileUploadResponse(Long fileId, String fileName, String contentType, long size, String url) {}
