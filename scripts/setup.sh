#!/bin/sh
# 저장소를 처음 받은 뒤 한 번 실행: sh scripts/setup.sh
git config core.hooksPath .githooks
git config commit.template .gitmessage
chmod +x .githooks/* scripts/*.sh 2>/dev/null || true
echo "완료: 커밋·브랜치·문서 검사 훅과 커밋 템플릿이 켜졌습니다."
