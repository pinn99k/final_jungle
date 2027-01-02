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

    /** 새로 적을 수 있는 회원의 조건. 탈퇴했거나, 임시 계정의 시간이 지났으면(#485) 지우는 일이 늦어도 적지 못한다. 회원 표를 읽는 SQL에 그대로 붙인다. */
    public static final String CAN_WRITE =
            "withdrawn_at IS NULL AND (expires_at IS NULL OR expires_at > now())";

    private final JdbcClient jdbc;

    ActiveMembers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 새로 적을 수 있는지({@link #CAN_WRITE}) 보고, 트랜잭션이 끝날 때까지 탈퇴하지 못하게 한다. 탈퇴가 먼저 시작됐으면 끝날 때까지 기다렸다가 거절한다.
     * 보기만 하고 잠그지 않으면, 탈퇴가 지운 뒤에 적은 것이 남는다. 함께 적는 사람끼리는 막지 않는 잠금이다.
     */
    // 여기서 트랜잭션을 되돌릴 것으로 표시하지 않고 부른 쪽의 규칙을 따른다. 거절해도 커밋하는 채팅은 표시가 있으면 커밋에 실패한다.
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = BusinessException.class)
    public void requireActive(long memberId) {
        require("SELECT id FROM members WHERE id = :id AND " + CAN_WRITE + " FOR SHARE", memberId);
    }

    /**
     * {@link #requireActive}와 같되 임시 계정의 시간이 지나도 된다. 돈을 돌려받는 길(주문 취소)은 막지 않는다. 탈퇴가 살핀 뒤에 새 환불이 생기지
     * 않게 하는 잠금은 같다.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = BusinessException.class)
    public void requireNotWithdrawn(long memberId) {
        require(
                "SELECT id FROM members WHERE id = :id AND withdrawn_at IS NULL FOR SHARE",
                memberId);
    }

    /** 잠그지 않고 본다. 저장하는 SQL이 같은 조건을 함께 보는 곳(좋아요)에서, 조용히 넘기지 않고 까닭을 답하려고 쓴다. */
    public void requireNotExpired(long memberId) {
        if (isExpired(memberId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    /** 시간이 지난 임시 계정인가. 회원 표와 DB의 시각으로 본다. */
    boolean isExpired(long memberId) {
        return jdbc.sql(
                        "SELECT EXISTS (SELECT 1 FROM members WHERE id = :id AND expires_at <= now())")
                .param("id", memberId)
                .query(Boolean.class)
                .single();
    }

    private void require(String sql, long memberId) {
        jdbc.sql(sql)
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
        require(
                "SELECT id FROM members WHERE id = :id AND " + CAN_WRITE + " FOR NO KEY UPDATE",
                memberId);
    }

    /** 빈칸이나 기호를 끼워 {@link #WITHDRAWN_NAME}과 같아 보이게 만든 것도 같은 이름으로 본다. */
    static boolean looksWithdrawn(String nickname) {
        return nickname.replaceAll("[ _.\\-]", "").equals(WITHDRAWN_NAME.replace(" ", ""));
    }
}
