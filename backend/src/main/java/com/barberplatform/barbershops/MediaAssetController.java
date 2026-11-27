package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.MediaUploadResponse;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.shared.api.ApiException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.UUID;

@RestController
public class MediaAssetController {

    private final MediaAssetService mediaAssetService;

    public MediaAssetController(MediaAssetService mediaAssetService) {
        this.mediaAssetService = mediaAssetService;
    }

    @PostMapping(path = "/api/barbershop/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaUploadResponse uploadLogo(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam("file") MultipartFile file
    ) {
        return mediaAssetService.uploadLogo(principal, file);
    }

    @DeleteMapping("/api/barbershop/logo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteLogo(@AuthenticationPrincipal AccountPrincipal principal) {
        mediaAssetService.deleteLogo(principal);
    }

    @PostMapping(path = "/api/barbershop/barbers/{barberId}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaUploadResponse uploadAvatar(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("barberId") UUID barberId,
            @RequestParam("file") MultipartFile file
    ) {
        return mediaAssetService.uploadAvatar(principal, barberId, file);
    }

    @DeleteMapping("/api/barbershop/barbers/{barberId}/avatar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAvatar(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("barberId") UUID barberId
    ) {
        mediaAssetService.deleteAvatar(principal, barberId);
    }

    @GetMapping("/api/public/media/{assetId}")
    public ResponseEntity<byte[]> getMedia(@PathVariable("assetId") String assetId) {
        UUID id;
        try {
            id = UUID.fromString(assetId);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.notFound().build();
        }

        return mediaAssetService.find(id)
                .map(asset -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(asset.contentType()))
                        .header("X-Content-Type-Options", "nosniff")
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                        .body(asset.data()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    static class MediaUploadExceptionHandler {
        @ExceptionHandler(MaxUploadSizeExceededException.class)
        public ProblemDetail handleOversizedUpload() {
            ApiException exception = MediaAssetService.invalidImage();
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(exception.status(), exception.getMessage());
            problem.setProperty("code", exception.code());
            return problem;
        }
    }
}
