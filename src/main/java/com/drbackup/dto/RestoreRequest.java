package com.drbackup.dto;

import com.drbackup.enums.RestoreType;
import lombok.*;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestoreRequest {

    @Builder.Default
    private RestoreType restoreType = RestoreType.FULL;

    private String targetDir;

    private List<String> tables; // required for restoreType = PARTIAL

    @Builder.Default
    private String restoredBy = "system";
}
