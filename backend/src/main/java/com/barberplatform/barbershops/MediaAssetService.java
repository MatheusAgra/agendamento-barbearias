package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.MediaUploadResponse;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

@Service
public class MediaAssetService {

    private static final int MAX_IMAGE_BYTES = 2_097_152;
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    private static final byte[] RIFF_SIGNATURE = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_SIGNATURE = {'W', 'E', 'B', 'P'};

    private final JdbcTemplate jdbcTemplate;
    private final BarbershopAccessResolver accessResolver;

    public MediaAssetService(JdbcTemplate jdbcTemplate, BarbershopAccessResolver accessResolver) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessResolver = accessResolver;
    }

    @Transactional
    public MediaUploadResponse uploadLogo(AccountPrincipal principal, MultipartFile file) {
        UUID shopId = accessResolver.resolveForManagementWrite(principal).barbershopId();
        UUID oldAsset = findLogo(shopId);
        MediaUploadResponse uploaded = store(shopId, "BARBERSHOP_LOGO", file);
        updateLogo(shopId, UUID.fromString(uploaded.assetId()), oldAsset);
        return uploaded;
    }

    @Transactional
    public void deleteLogo(AccountPrincipal principal) {
        UUID shopId = accessResolver.resolveForManagementWrite(principal).barbershopId();
        updateLogo(shopId, null, findLogo(shopId));
    }

    @Transactional
    public MediaUploadResponse uploadAvatar(AccountPrincipal principal, UUID barberId, MultipartFile file) {
        UUID shopId = accessResolver.resolveForManagementWrite(principal).barbershopId();
        UUID oldAsset = findAvatar(shopId, barberId);
        MediaUploadResponse uploaded = store(shopId, "BARBER_AVATAR", file);
        updateAvatar(shopId, barberId, UUID.fromString(uploaded.assetId()), oldAsset);
        return uploaded;
    }

    @Transactional
    public void deleteAvatar(AccountPrincipal principal, UUID barberId) {
        UUID shopId = accessResolver.resolveForManagementWrite(principal).barbershopId();
        updateAvatar(shopId, barberId, null, findAvatar(shopId, barberId));
    }

    Optional<StoredMedia> find(UUID assetId) {
        return jdbcTemplate.query("""
                SELECT content_type, data
                FROM media_assets
                WHERE id = ?
                """, (rs, rowNum) -> new StoredMedia(rs.getString("content_type"), rs.getBytes("data")), assetId)
                .stream().findFirst();
    }

    private UUID findLogo(UUID shopId) {
        return jdbcTemplate.queryForObject("""
                SELECT logo_asset_id FROM barbershops WHERE id = ?
                """, UUID.class, shopId);
    }

    private UUID findAvatar(UUID shopId, UUID barberId) {
        var rows = jdbcTemplate.queryForList("""
                SELECT avatar_asset_id
                FROM barbershop_barbers
                WHERE id = ? AND barbershop_id = ?
                FOR UPDATE
                """, UUID.class, barberId, shopId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "BARBER_NOT_FOUND", "Barbeiro não encontrado.");
        }
        return rows.getFirst();
    }

    private void updateLogo(UUID shopId, UUID newAsset, UUID oldAsset) {
        jdbcTemplate.update("UPDATE barbershops SET logo_asset_id = ? WHERE id = ?", newAsset, shopId);
        deleteAsset(shopId, oldAsset);
    }

    private void updateAvatar(UUID shopId, UUID barberId, UUID newAsset, UUID oldAsset) {
        jdbcTemplate.update("""
                UPDATE barbershop_barbers SET avatar_asset_id = ? WHERE id = ? AND barbershop_id = ?
                """, newAsset, barberId, shopId);
        deleteAsset(shopId, oldAsset);
    }

    private MediaUploadResponse store(UUID shopId, String purpose, MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_IMAGE_BYTES) {
            throw invalidImage();
        }
        byte[] data;
        try (var input = file.getInputStream()) {
            data = input.readNBytes(MAX_IMAGE_BYTES + 1);
        } catch (IOException exception) {
            throw invalidImage();
        }
        if (data.length > MAX_IMAGE_BYTES) {
            throw invalidImage();
        }

        String contentType = detectContentType(data);
        UUID assetId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO media_assets (id, barbershop_id, purpose, content_type, size_bytes, data)
                VALUES (?, ?, ?, ?, ?, ?)
                """, assetId, shopId, purpose, contentType, data.length, data);
        return new MediaUploadResponse(assetId.toString(), "/api/public/media/" + assetId, contentType, data.length);
    }

    private void deleteAsset(UUID shopId, UUID assetId) {
        if (assetId != null) {
            jdbcTemplate.update("DELETE FROM media_assets WHERE id = ? AND barbershop_id = ?", assetId, shopId);
        }
    }

    private static String detectContentType(byte[] data) {
        if (matches(data, 0, JPEG_SIGNATURE)) {
            return "image/jpeg";
        }
        if (matches(data, 0, PNG_SIGNATURE)) {
            return "image/png";
        }
        if (matches(data, 0, RIFF_SIGNATURE) && matches(data, 8, WEBP_SIGNATURE)) {
            return "image/webp";
        }
        throw invalidImage();
    }

    private static boolean matches(byte[] data, int offset, byte[] signature) {
        if (data.length < offset + signature.length) {
            return false;
        }
        for (int index = 0; index < signature.length; index++) {
            if (data[offset + index] != signature[index]) {
                return false;
            }
        }
        return true;
    }

    static ApiException invalidImage() {
        return new ApiException(
                HttpStatus.BAD_REQUEST, "INVALID_IMAGE_FILE", "Envie uma imagem JPEG, PNG ou WebP de até 2 MB."
        );
    }

    record StoredMedia(String contentType, byte[] data) {
    }
}
