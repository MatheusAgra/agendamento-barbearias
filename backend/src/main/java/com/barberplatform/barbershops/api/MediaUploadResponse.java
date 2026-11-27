package com.barberplatform.barbershops.api;

public record MediaUploadResponse(String assetId, String url, String contentType, int sizeBytes) {
}
