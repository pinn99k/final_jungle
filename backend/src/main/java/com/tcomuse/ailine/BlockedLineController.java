package com.tcomuse.ailine;

import com.tcomuse.ailine.BlockedLineStore.BlockedLine;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BlockedLineController {

    private final BlockedLineService service;

    BlockedLineController(BlockedLineService service) {
        this.service = service;
    }

    @GetMapping("/api/broadcasts/{id}/blocked-lines")
    ApiResponse<List<BlockedLine>> blocked(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.find(id, me));
    }
}
