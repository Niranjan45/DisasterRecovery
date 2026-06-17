package com.drbackup;

import com.drbackup.dto.BackupRequest;
import com.drbackup.dto.BackupResponse;
import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import com.drbackup.service.BackupService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("BackupController Integration Tests")
class BackupControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean  private BackupService backupService;

    private BackupResponse buildSampleResponse(UUID id, BackupType type, BackupStatus status) {
        return BackupResponse.builder()
                .id(id)
                .type(type)
                .category(BackupCategory.DATABASE)
                .status(status)
                .location("s3://dr-backup-primary/backups/full/test.enc")
                .sizeBytes(1024 * 1024L)
                .checksum("sha256checksum")
                .compressed(true)
                .encrypted(true)
                .durationMs(4500L)
                .timestamp(LocalDateTime.now())
                .retentionExpiresAt(LocalDateTime.now().plusDays(30))
                .build();
    }

    // ── POST /backup/start ─────────────────────────────────────

    @Test
    @DisplayName("POST /backup/start - full backup returns 202 Accepted")
    void startFullBackup_Returns202() throws Exception {
        BackupRequest request = BackupRequest.builder()
                .type(BackupType.FULL)
                .category(BackupCategory.DATABASE)
                .build();

        UUID id = UUID.randomUUID();
        when(backupService.runFullBackup())
                .thenReturn(CompletableFuture.completedFuture(
                        buildSampleResponse(id, BackupType.FULL, BackupStatus.COMPLETED)));

        mockMvc.perform(post("/backup/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("FULL backup started asynchronously"));
    }

    @Test
    @DisplayName("POST /backup/start - FILE backup without sourceDir returns 400")
    void startFileBackup_MissingSourceDir_Returns400() throws Exception {
        BackupRequest request = BackupRequest.builder()
                .type(BackupType.FULL)
                .category(BackupCategory.FILES)
                .build();

        mockMvc.perform(post("/backup/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("sourceDir is required for FILE backups"));
    }

    @Test
    @DisplayName("POST /backup/start - missing type returns 400")
    void startBackup_MissingType_Returns400() throws Exception {
        mockMvc.perform(post("/backup/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ── GET /backup/status/{id} ────────────────────────────────

    @Test
    @DisplayName("GET /backup/status/{id} - returns backup when found")
    void getStatus_Found_Returns200() throws Exception {
        UUID id = UUID.randomUUID();
        BackupResponse response = buildSampleResponse(id, BackupType.FULL, BackupStatus.COMPLETED);
        when(backupService.getBackupStatus(id)).thenReturn(response);

        mockMvc.perform(get("/backup/status/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.type").value("FULL"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.compressed").value(true))
                .andExpect(jsonPath("$.data.encrypted").value(true));
    }

    @Test
    @DisplayName("GET /backup/status/{id} - not found returns 404")
    void getStatus_NotFound_Returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(backupService.getBackupStatus(id))
                .thenThrow(new com.drbackup.exception.ResourceNotFoundException("Backup not found: " + id));

        mockMvc.perform(get("/backup/status/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    // ── GET /backup/list ───────────────────────────────────────

    @Test
    @DisplayName("GET /backup/list - returns paginated results")
    void listBackups_Returns200() throws Exception {
        UUID id = UUID.randomUUID();
        BackupResponse sample = buildSampleResponse(id, BackupType.FULL, BackupStatus.COMPLETED);
        Page<BackupResponse> page = new PageImpl<>(List.of(sample));
        when(backupService.listBackups(any())).thenReturn(page);

        mockMvc.perform(get("/backup/list")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    // ── POST /backup/retention/enforce ────────────────────────

    @Test
    @DisplayName("POST /backup/retention/enforce - returns count of deleted backups")
    void enforceRetention_Returns200() throws Exception {
        when(backupService.enforceRetentionPolicy()).thenReturn(3);

        mockMvc.perform(post("/backup/retention/enforce"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("3 expired backups deleted"));
    }

    // ── DELETE /backup/{id} ────────────────────────────────────

    @Test
    @DisplayName("DELETE /backup/{id} - deletes backup and returns 200")
    void deleteBackup_Returns200() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/backup/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Backup deleted"));
    }
}
