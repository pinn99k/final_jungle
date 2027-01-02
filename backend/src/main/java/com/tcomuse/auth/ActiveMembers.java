package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 회원의 것을 새로 적을 때 탈퇴와 겹치지 않게 한다(docs/adr.md #435). */
@Component
public class ActiveMembers {

    /** 탈퇴한 회원의 글에 닉네임 대신 보이는 이름. 아무도 닉네임으로 쓸 수 없다. */
    public static final String WITHDRAWN_NAME = "탈퇴한 회원";

    private final JdbcClient jdbc;

    ActiveMembers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 탈퇴하지 않았는지 보고, 트랜잭션이 끝날 때까지 탈퇴하지 못하게 한다. 탈퇴가 먼저 시작됐으면 끝날 때까지 기다렸다가 거절한다. 보기만 하고 잠그지 않으면, 탈퇴가
     * 지운 뒤에 적은 것이 남는다. 함께 적는 사람끼리는 막지 않는 잠금이다.
     */
    // 여기서 트랜잭션을 되돌릴 것으로 표시하지 않고 부른 쪽의 규칙을 따른다. 거절해도 커밋하는 채팅은 표시가 있으면 커밋에 실패한다.
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = BusinessException.class)
    public void requireActive(long memberId) {
        jdbc.sql("SELECT id FROM members WHERE id = :id AND withdrawn_at IS NULL FOR SHARE")
                .param("id", memberId)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    /**
     * {@link #requireActive}와 같되, 같은 회원이 함께 적지 못하게 한 줄로 세운다. 주문이 거는 것과 같은 잠금이다. 배송지처럼 개수나 하나뿐인 것을
     * 세고 나서 적는 일에 쓴다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockActive(long memberId) {
        jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE id = :id AND withdrawn_at IS NULL
                        FOR NO KEY UPDATE
                        """)
                .param("id", memberId)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    /** 빈칸이나 기호를 끼워 {@link #WITHDRAWN_NAME}과 같아 보이게 만든 것도 같은 이름으로 본다. */
    static boolean looksWithdrawn(String nickname) {
        return nickname.replaceAll("[ _.\\-]", "").equals(WITHDRAWN_NAME.replace(" ", ""));
    }
}
