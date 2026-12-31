package com.tcomuse.ailine;

import com.tcomuse.ailine.BlockedLineStore.BlockedLine;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 막은 기록을 읽는다. 기업은 자기 방송의 것만, 운영자는 모두 본다. */
@Service
@Transactional(readOnly = true)
class BlockedLineService {

    private final BroadcastRepository broadcasts;
    private final BlockedLineStore blocked;

    BlockedLineService(BroadcastRepository broadcasts, BlockedLineStore blocked) {
        this.broadcasts = broadcasts;
        this.blocked = blocked;
    }

    List<BlockedLine> find(long broadcastId, CurrentMember me) {
        boolean allowed =
                switch (me.role()) {
                    case COMPANY ->
                            broadcasts.findByIdAndCompanyId(broadcastId, me.id()).isPresent();
                    case ADMIN -> broadcasts.existsById(broadcastId);
                    case SHOWHOST, BUYER -> throw new BusinessException(ErrorCode.FORBIDDEN);
                };
        if (!allowed) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
        }
        return blocked.findAll(broadcastId);
    }
}
