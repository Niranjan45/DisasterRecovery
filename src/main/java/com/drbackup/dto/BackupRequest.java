package com.drbackup.dto;

import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupType;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BackupRequest {

    @NotNull(message = "Backup type is required")
    private BackupType type;

    @Builder.Default
    private BackupCategory category = BackupCategory.DATABASE;

    private String sourceDir; // required when category = FILES
}
